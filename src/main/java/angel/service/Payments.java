package angel.service;

import angel.data.Database;
import angel.data.Sql;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Map;

import static angel.data.Database.*;
import static angel.domain.Domain.*;
import static angel.data.Sql.Payments.*;

public final class Payments {
    public record Result(String operation, String state, String reference, BigDecimal amount, LocalDateTime paidAt) {
        public static Result parse(Map<String, ?> data) {
            String operation = operationId(data.get("operacion"));
            String state = choice(data, "estado", "Estado del proveedor", "PENDIENTE", "APROBADO", "RECHAZADO");
            String reference = field(data, "referencia", "Referencia", 80);
            BigDecimal amount = data.get("monto") == null ? null : money(data.get("monto"));
            if (state.equals("APROBADO") && amount == null) {
                throw new Problem("La aprobación requiere el importe informado.");
            }
            Object timestamp = data.get("fecha_pago");
            LocalDateTime paid = timestamp == null || "".equals(timestamp) ? null
                    : offsetTime(timestamp, "La fecha de cobro debe incluir zona horaria.");
            return new Result(operation, state, reference, amount, paid);
        }
    }

    private final Database db;

    public Payments(Database db) {
        this.db = db;
    }

    public Row beginWeb(String code, Object proposed) {
        String operation = operationId(proposed);
        return retryUnique(c -> {
            Row reservation = reservation(c, code, "WEB");
            Row prior = one(c, BY_OPERATION, operation);
            if (prior != null) {
                same(prior, reservation, "WEB");
                if (prior.is("estado", "PENDIENTE")) {
                    eligible(reservation);
                }
                return prior;
            }
            eligible(reservation);
            long id = reservation.id("id_reserva");
            Row attempt = one(c, ACTIVE, id);
            if (attempt != null) {
                return attempt;
            }
            if (one(c, NEEDS_RECONCILIATION, id) != null) {
                throw new Problem(409, "El cobro anterior está pendiente de revisión administrativa.");
            }
            execute(c, OPEN_ATTEMPT, id, operation, "WEB", reservation.get("tarifa_pactada"), "ELECTRONICO");
            return one(c, BY_OPERATION, operation);
        });
    }

    public Row cash(String code, Map<String, ?> data, int actor) {
        String operation = operationId(data.get("operacion"));
        String reference = field(data, "referencia", "Referencia de caja", 80);
        BigDecimal amount = money(data.get("monto"));
        return retryUnique(c -> {
            Row reservation = reservation(c, code, "AGENCIA");
            if (amount.compareTo(reservation.money("tarifa_pactada")) != 0) {
                throw new Problem("El efectivo debe coincidir con la tarifa pactada.");
            }
            Row prior = one(c, BY_OPERATION, operation);
            if (prior == null) {
                prior = one(c, BY_REFERENCE, "AGENCIA", reference);
            }
            if (prior != null) {
                same(prior, reservation, "AGENCIA");
                return prior;
            }
            eligible(reservation);
            long id = reservation.id("id_reserva");
            if (one(c, ACTIVE, id) != null) {
                throw new Problem(409, "La reserva ya tiene un intento de cobro activo.");
            }
            execute(c, OPEN_ATTEMPT, id, operation, "AGENCIA", reservation.get("tarifa_pactada"), "EFECTIVO");
            long paymentId = one(c, BY_OPERATION, operation).id("id_pago");
            LocalDateTime now = one(c, "SELECT SYSUTCDATETIME() AS fecha").time("fecha");
            store(c, paymentId, "APROBADO", reference, amount, now);
            execute(c, Sql.Reservations.UPDATE_STATE, "CONFIRMADA", id);
            Accounts.log(c, actor, "Registró efectivo para " + code);
            return one(c, BY_OPERATION, operation);
        });
    }

    public Row applyWeb(Result event) {
        Row known = db.read(c -> one(c, BY_OPERATION, event.operation()));
        if (known == null || !known.is("canal", "WEB")) {
            throw new Problem(404, "No se encontró el intento electrónico.");
        }
        return retryUnique(c -> {
            Row reservation = reservation(c, known.text("codigo"), "WEB");
            Row attempt = one(c, BY_OPERATION, event.operation());
            long paymentId = attempt.id("id_pago");
            Row duplicate = one(c, BY_REFERENCE, "WEB", event.reference());
            if (duplicate != null && duplicate.id("id_pago") != paymentId) {
                throw new Problem(409, "La referencia pertenece a otro intento electrónico.");
            }
            if (attempt.get("referencia") != null && !attempt.is("referencia", event.reference())) {
                throw new Problem(409, "La referencia del intento electrónico no coincide.");
            }
            if (!attempt.is("estado", "PENDIENTE")) {
                return attempt;
            }
            long id = reservation.id("id_reserva");
            boolean alive = reservation.is("estado", "TEMPORAL") && reservation.yes("vigente");
            if (reservation.is("estado", "TEMPORAL") && !alive) {
                Reservations.expire(c, id);
            }
            String state = event.state();
            if (state.equals("APROBADO")) {
                if (alive && event.amount().compareTo(reservation.money("tarifa_pactada")) == 0) {
                    execute(c, Sql.Reservations.UPDATE_STATE, "CONFIRMADA", id);
                } else {
                    state = "EN_CONCILIACION";
                }
            } else if (state.equals("RECHAZADO") && alive) {
                execute(c, Sql.Reservations.UPDATE_STATE, "CANCELADA", id);
            }
            store(c, paymentId, state, event.reference(), event.amount(), event.paidAt());
            return one(c, BY_OPERATION, event.operation());
        });
    }

    private Row retryUnique(Work<Row> operation) {
        try {
            return db.perform(operation);
        } catch (Failure error) {
            if (error.hasCode(2601, 2627)) {
                return db.perform(operation);
            }
            throw error;
        }
    }

    private static void store(Connection c, long id, String state, String reference, BigDecimal amount, LocalDateTime paid)
            throws SQLException {
        execute(c, STORE_RESULT.formatted("""
                estado=?,referencia=?,fecha_registro=SYSUTCDATETIME(),
                monto_resultado=COALESCE(CAST(? AS decimal(10,2)),monto_resultado),
                fecha_pago=COALESCE(CAST(? AS datetime2),fecha_pago)
                """), state, reference, amount, paid, id);
    }

    private static Row reservation(Connection c, String code, String channel) throws SQLException {
        Row reservation = one(c, Sql.Reservations.LOCK, code);
        if (reservation == null || !reservation.is("canal", channel)) {
            throw new Problem(404, "No se encontró una reserva para este canal.");
        }
        return reservation;
    }

    private static void eligible(Row reservation) {
        if (!reservation.is("estado", "TEMPORAL") || !reservation.yes("vigente")) {
            throw new Problem(409, "La reserva ya no está vigente para iniciar otro cobro.");
        }
    }

    private static void same(Row attempt, Row reservation, String channel) {
        if (attempt.id("id_reserva") != reservation.id("id_reserva") || !attempt.is("canal", channel)) {
            throw new Problem(409, "La operación está asociada con otra reserva.");
        }
    }
}
