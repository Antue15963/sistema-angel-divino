package angel.operations;

import angel.config.Config;
import angel.data.Database;
import angel.data.Sql;
import angel.service.Accounts;
import angel.service.Payments;
import angel.service.Reservations;
import angel.service.Trips;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static angel.data.Database.*;
import static angel.domain.Domain.*;

public final class DemoData {
    private record User(String name, String role) {}
    private record Route(String origin, String destination) {}
    private record Sample(String state, String names, String surnames, String channel) {}
    private record Seed(Map<String, Integer> users, Row trip) {}

    private static final List<User> USERS = List.of(
            new User("admin.demo", "ADMIN"), new User("programacion.demo", "PROGRAMACION"),
            new User("agente.demo", "AGENTE"), new User("caja.demo", "CAJA"), new User("reportes.demo", "REPORTES"));
    private static final List<Route> ROUTES = List.of(new Route("Lima", "Huaraz"), new Route("Lima", "Huancayo"),
            new Route("Lima", "Ayacucho"), new Route("Huaraz", "Lima"));
    private static final List<Sample> SAMPLES = List.of(new Sample("CONFIRMADA", "Lucía", "Rojas Vega", "AGENCIA"),
            new Sample("CANCELADA", "Miguel", "Quispe Torres", "WEB"),
            new Sample("VENCIDA", "Andrea", "Palacios Soto", "WEB"),
            new Sample("TEMPORAL", "Mateo", "Díaz Ramos", "AGENCIA"));

    public static void load(Database db, Config config, String password) {
        if (config.production()) {
            throw new Problem("La carga de demostración requiere un entorno no productivo.");
        }
        String hash = Accounts.password(password);
        LocalDate date = today();
        Seed seed = db.perform(c -> {
            // Serialize catalog seeding when multiple local launchers are used.
            lockTransaction(c, "AngelDivinoDemoSeed");
            Map<String, Integer> roleIds = new HashMap<>();
            rows(c, Sql.Accounts.ROLES).forEach(row -> roleIds.put(row.text("nombre"), row.number("id_rol")));
            Map<String, Integer> users = new HashMap<>();
            for (User user : USERS) {
                Row present = one(c, Sql.Accounts.USER_BY_NAME, user.name());
                if (present == null) {
                    present = one(c, Sql.Accounts.INSERT_USER, user.name(), roleIds.get(user.role()), "ACTIVO", hash);
                }
                users.put(user.role(), present.number("id_usuario"));
            }
            for (int index = 0; index < ROUTES.size(); index++) {
                Route route = ROUTES.get(index);
                Row existing = one(c, "SELECT id_ruta FROM dbo.Ruta WHERE origen=? AND destino=?", route.origin(), route.destination());
                if (existing == null) {
                    existing = one(c, Sql.Trips.INSERT_ROUTE, route.origin(), route.destination(), "ACTIVA");
                }
                String plate = "DEM-" + (101 + index);
                Row vehicle = one(c, "SELECT id_vehiculo FROM dbo.Vehiculo WHERE placa=?", plate);
                int unit = vehicle == null ? Trips.writeVehicle(c, null, plate, 32, "ACTIVO") : vehicle.number("id_vehiculo");
                for (int offset = 1; offset <= 5; offset++) {
                    for (int hour : List.of(8, 14)) {
                        LocalDateTime departure = utc(date.plusDays(offset).atTime(hour, 30));
                        if (one(c, "SELECT id_viaje FROM dbo.Viaje WHERE id_vehiculo=? AND fecha_salida=?", unit, departure) == null) {
                            Trips.insertTrip(c, existing.number("id_ruta"), unit, departure,
                                    BigDecimal.valueOf(59L + index * 10 + hour - 8), "PROGRAMADO");
                        }
                    }
                }
            }
            Row trip = one(c, """
                    SELECT v.id_viaje,v.id_vehiculo FROM dbo.Viaje v JOIN dbo.Vehiculo u ON u.id_vehiculo=v.id_vehiculo
                    WHERE u.placa='DEM-101' AND v.fecha_salida=?
                    """, utc(date.plusDays(1).atTime(8, 30)));
            return new Seed(users, trip);
        });
        Reservations reservations = new Reservations(db);
        Payments payments = new Payments(db);
        int trip = seed.trip().number("id_viaje");
        int vehicle = seed.trip().number("id_vehiculo");
        for (int index = 0; index < SAMPLES.size(); index++) {
            Sample sample = SAMPLES.get(index);
            String doc = "DEMO900" + (index + 1);
            Row existing = db.perform(c -> {
                Row row = one(c, """
                        SELECT TOP(1) x.codigo,x.id_reserva,x.estado,
                            CASE WHEN x.vence_en<=SYSUTCDATETIME() THEN 1 ELSE 0 END AS caducada
                        FROM dbo.Reserva x JOIN dbo.Pasajero p ON p.id_pasajero=x.id_pasajero
                        WHERE p.documento=? AND x.id_viaje=?
                        ORDER BY x.id_reserva DESC
                        """, doc, trip);
                if (row != null && row.is("estado", "TEMPORAL") && row.yes("caducada")) {
                    Reservations.expire(c, row.id("id_reserva"));
                    row.put("estado", "VENCIDA");
                }
                return row;
            });
            if (existing != null && (!sample.state().equals("TEMPORAL") || !existing.is("estado", "VENCIDA"))) {
                print(existing.text("estado"), existing.text("codigo"), doc);
                continue;
            }
            List<Row> available = db.read(c -> rows(c, Sql.Trips.SEATS, trip, vehicle)).stream()
                    .filter(seat -> !seat.yes("ocupado")).toList();
            if (available.isEmpty()) {
                System.err.println("Sin asientos libres para el ejemplo " + doc + ".");
                continue;
            }
            int preferred = index + 1;
            Row seat = available.stream().filter(s -> s.number("numero") == preferred).findFirst().orElse(available.getFirst());
            Integer agent = seed.users().get("AGENTE");
            Row record = reservations.book(data("id_viaje", trip, "id_asiento", seat.number("id_asiento"),
                            "documento", doc, "nombres", sample.names(), "apellidos", sample.surnames(), "telefono", "999000100",
                            "correo", "pasajero" + preferred + "@example.test"),
                    config.reservationMinutes(), sample.channel(), sample.channel().equals("AGENCIA") ? agent : null);
            String code = record.text("codigo");
            switch (sample.state()) {
                case "CONFIRMADA" -> {
                    payments.cash(code, data("operacion", UUID.randomUUID().toString(), "referencia", "DEMO-CAJA-" + date,
                            "monto", record.get("tarifa_pactada")), seed.users().get("CAJA"));
                    reservations.issue(code, agent);
                }
                case "CANCELADA" -> reservations.cancel(code, null);
                case "VENCIDA" -> db.perform(c -> {
                    execute(c, """
                            UPDATE dbo.Reserva SET vence_en=DATEADD(minute,-1,SYSUTCDATETIME()),estado='VENCIDA'
                            WHERE codigo=?
                            """, code);
                    return null;
                });
                default -> {}
            }
            print(sample.state(), code, doc);
        }
        System.out.println("Cuentas de demostración: " + String.join(", ", USERS.stream().map(User::name).toList()));
    }

    private static void print(String state, String code, String doc) {
        System.out.printf("%-12s %s  documento %s%n", state, code, doc);
    }
}
