package angel.service;

import angel.data.Database;
import angel.data.Sql;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;

import static angel.data.Database.*;
import static angel.domain.Domain.*;
import static angel.data.Sql.Reservations.*;

public final class Reservations {
    private final Database db;

    public Reservations(Database db) {
        this.db = db;
    }

    public Row book(Map<String, ?> data, int minutes, String channel, Integer actor) {
        int tripId = positiveId(data, "id_viaje", "Viaje");
        int seatId = positiveId(data, "id_asiento", "Asiento");
        Passenger passenger = passenger(data);
        String code = newCode("RES");
        try {
            return db.perform(c -> {
                Row trip = Trips.publicTrip(c, tripId, true);
                if (trip == null) {
                    throw new Problem(404, "La salida elegida ya no está disponible.");
                }
                if (one(c, Sql.Trips.SEAT_FOR_TRIP, seatId, trip.number("id_vehiculo")) == null) {
                    throw new Problem("Ese asiento no pertenece al vehículo de la salida.");
                }
                execute(c, EXPIRE + " AND id_viaje=? AND id_asiento=?", tripId, seatId);
                if (one(c, ACTIVE_SEAT, tripId, seatId) != null) {
                    throw occupied();
                }
                Row old = one(c, PASSENGER_FOR_BOOKING, passenger.document());
                int traveler;
                if (old == null) {
                    traveler = one(c, INSERT_PASSENGER, passenger.document(), passenger.names(), passenger.surnames(),
                            passenger.phone(), passenger.email()).number("id_pasajero");
                } else {
                    if (!passenger.names().equalsIgnoreCase(old.text("nombres"))
                            || !passenger.surnames().equalsIgnoreCase(old.text("apellidos"))) {
                        throw new Problem(409, "Los datos del pasajero no coinciden con el documento registrado.");
                    }
                    traveler = old.number("id_pasajero");
                }
                execute(c, CREATE, traveler, tripId, trip.number("id_vehiculo"), seatId, code, minutes, minutes,
                        trip.get("tarifa"), channel, tripId);
                Row saved = one(c, DETAIL, code);
                if (saved == null) {
                    throw new Problem(409, "La salida elegida ya no está disponible.");
                }
                Accounts.log(c, actor, "Registró reserva " + code);
                return saved;
            });
        } catch (Failure error) {
            if (error.hasCode(2601, 2627) && error.getMessage().contains("UX_Reserva_AsientoVigente")) {
                throw occupied();
            }
            throw error;
        }
    }

    public String verify(Map<String, ?> data) {
        String code = reservationCode(data.containsKey("codigo") ? data.get("codigo") : "");
        String proof = document(data);
        Row record = db.read(c -> one(c, DETAIL, code));
        if (record == null || !equalSecret(record.text("documento"), proof)) {
            throw new Problem(404, "Código de reserva o datos de verificación incorrectos.");
        }
        return code;
    }

    public Row detail(String code) {
        return db.perform(c -> {
            Row record = one(c, DETAIL, code);
            if (record == null) {
                throw new Problem(404, "No se encontró la reserva.");
            }
            if (record.is("estado", "TEMPORAL") && !record.yes("vigente")) {
                expire(c, record.id("id_reserva"));
                return one(c, DETAIL, code);
            }
            return record;
        });
    }

    public Row cancel(String code, Integer actor) {
        return db.perform(c -> {
            Row reservation = locked(c, code);
            if (!reservation.is("estado", "TEMPORAL") || !reservation.yes("vigente")) {
                throw new Problem(409, "Solo se puede cancelar una reserva temporal vigente.");
            }
            if (one(c, Sql.Payments.ACTIVE, reservation.id("id_reserva")) != null) {
                throw new Problem(409, "La reserva tiene un cobro en curso o aplicado.");
            }
            execute(c, UPDATE_STATE, "CANCELADA", reservation.id("id_reserva"));
            Accounts.log(c, actor, "Canceló reserva " + code);
            return one(c, DETAIL, code);
        });
    }

    public Row issue(String code, Integer actor) {
        return db.perform(c -> {
            Row reservation = locked(c, code);
            long id = reservation.id("id_reserva");
            if (!reservation.is("estado", "CONFIRMADA")
                    || one(c, "SELECT id_pago FROM dbo.Pago WHERE id_reserva=? AND estado='APROBADO'", id) == null) {
                throw new Problem(409, "El pasaje estará disponible al confirmar el pago.");
            }
            if (one(c, TICKET, id) == null) {
                one(c, CREATE_TICKET, id, newCode("PAS"));
                Accounts.log(c, actor, "Emitió pasaje de reserva " + code);
            }
            return one(c, DETAIL, code);
        });
    }

    private static Row locked(Connection c, String code) throws SQLException {
        Row reservation = one(c, LOCK, code);
        if (reservation == null) {
            throw new Problem(404, "No se encontró la reserva.");
        }
        return reservation;
    }

    public static void expire(Connection c, long id) throws SQLException {
        execute(c, EXPIRE + " AND id_reserva=?", id);
    }

    public static void expire(Connection c) throws SQLException {
        execute(c, EXPIRE.replace("UPDATE dbo.Reserva", "UPDATE TOP(500) dbo.Reserva"));
    }

    private static Problem occupied() {
        return new Problem(409, "El asiento acaba de ser ocupado. Elige otro en el mapa.");
    }
}
