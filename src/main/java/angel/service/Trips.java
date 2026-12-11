package angel.service;

import angel.data.Database;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.*;

import static angel.data.Database.*;
import static angel.domain.Domain.*;
import static angel.data.Sql.Trips.*;

public final class Trips {
    public record SeatMap(Row trip, List<Row> seats) {}
    public record Catalog(List<Row> routes, List<Row> vehicles) {}

    private final Database db;

    public Trips(Database db) {
        this.db = db;
    }

    public List<Row> search(Map<String, ?> data) {
        String origin = field(data, "origen", "Origen", 80);
        String destination = field(data, "destino", "Destino", 80);
        different(origin, destination);
        Period dates = period(data.get("fecha"), data.get("fecha"));
        return db.read(c -> rows(c, SEARCH, origin, destination, dates.start(), dates.end()));
    }

    public SeatMap mapFor(int id) {
        return db.read(c -> {
            Row trip = publicTrip(c, id, false);
            if (trip == null) {
                throw new Problem(404, "Esta salida ya no está disponible.");
            }
            return new SeatMap(trip, rows(c, SEATS, id, trip.number("id_vehiculo")));
        });
    }

    static Row publicTrip(Connection c, int id, boolean lock) throws SQLException {
        return one(c, PUBLIC_TRIP.formatted(lock ? "WITH(UPDLOCK,HOLDLOCK)" : ""), id);
    }

    public static Catalog catalog(Connection c) throws SQLException {
        return new Catalog(rows(c, ROUTES), rows(c, VEHICLES));
    }

    public int saveTrip(int actor, Map<String, ?> data, Integer id) {
        int route = positiveId(data, "id_ruta", "Ruta");
        int vehicle = positiveId(data, "id_vehiculo", "Vehículo");
        LocalDateTime departure = departure(data.get("fecha_salida"));
        BigDecimal fare = money(data.get("tarifa"));
        String status = choice(data, "estado", "Estado", "PROGRAMADO", "CANCELADO", "REALIZADO");
        try {
            return db.perform(c -> {
                Row previous = id == null ? null : one(c, TRIP_BY_ID, id);
                if (id != null && previous == null) {
                    throw new Problem(404, "La salida solicitada no existe.");
                }
                LocalDateTime now = one(c, "SELECT SYSUTCDATETIME() AS fecha").time("fecha");
                if (status.equals("PROGRAMADO") && !departure.isAfter(now)
                        || status.equals("REALIZADO") && departure.isAfter(now)) {
                    throw new Problem("La fecha de salida es incompatible con el estado elegido.");
                }
                Row routeRow = one(c, "SELECT estado FROM dbo.Ruta WITH(UPDLOCK,HOLDLOCK) WHERE id_ruta=?", route);
                Row vehicleRow = one(c, "SELECT estado FROM dbo.Vehiculo WITH(UPDLOCK,HOLDLOCK) WHERE id_vehiculo=?", vehicle);
                if (routeRow == null || vehicleRow == null) {
                    throw new Problem("Selecciona una ruta y un vehículo registrados.");
                }
                if (status.equals("PROGRAMADO") && (!routeRow.is("estado", "ACTIVA") || !vehicleRow.is("estado", "ACTIVO"))) {
                    throw new Problem("La ruta y el vehículo deben estar activos.");
                }
                if (previous != null && one(c, HAS_HISTORY, id) != null) {
                    if (route != previous.number("id_ruta") || vehicle != previous.number("id_vehiculo")
                            || !departure.equals(previous.time("fecha_salida"))) {
                        throw new Problem(409, "Las reservas registradas requieren conservar la ruta, la salida y el vehículo.");
                    }
                    if (status.equals("CANCELADO") && one(c, HAS_ACTIVE_RESERVATIONS, id) != null) {
                        throw new Problem(409, "Esta salida tiene reservas vigentes y requiere atención del personal.");
                    }
                }
                int saved;
                if (id == null) {
                    saved = insertTrip(c, route, vehicle, departure, fare, status);
                } else {
                    execute(c, UPDATE_TRIP, route, vehicle, departure, fare, status, id);
                    saved = id;
                }
                Accounts.log(c, actor, (id == null ? "Registró" : "Actualizó") + " viaje " + saved);
                return saved;
            });
        } catch (Failure error) {
            throw conflict(error, "El vehículo ya tiene una salida asignada en esa fecha y hora.");
        }
    }

    public static int insertTrip(Connection c, int route, int vehicle, LocalDateTime departure, BigDecimal fare, String status)
            throws SQLException {
        return one(c, INSERT_TRIP, route, vehicle, departure, fare, status).number("id_viaje");
    }

    public int saveRoute(int actor, Map<String, ?> data, Integer id) {
        String origin = field(data, "origen", "Origen", 80);
        String destination = field(data, "destino", "Destino", 80);
        String status = choice(data, "estado", "Estado", "ACTIVA", "INACTIVA");
        different(origin, destination);
        try {
            return db.perform(c -> {
                if (id != null) {
                    Row old = one(c, "SELECT origen,destino FROM dbo.Ruta WITH(UPDLOCK,HOLDLOCK) WHERE id_ruta=?", id);
                    if (old == null) {
                        throw new Problem(404, "La ruta no existe.");
                    }
                    if ((!old.is("origen", origin) || !old.is("destino", destination)) && one(c, """
                            SELECT TOP(1) x.id_reserva FROM dbo.Reserva x
                            JOIN dbo.Viaje v ON v.id_viaje=x.id_viaje WHERE v.id_ruta=?
                            """, id) != null) {
                        throw new Problem(409, "Esta ruta tiene historial. Registra otra ruta para un trayecto diferente.");
                    }
                }
                Row saved = id == null ? one(c, INSERT_ROUTE, origin, destination, status)
                        : one(c, UPDATE_ROUTE, origin, destination, status, id);
                int route = saved.number("id_ruta");
                Accounts.log(c, actor, "Guardó ruta " + route);
                return route;
            });
        } catch (Failure error) {
            throw conflict(error, "Ya existe una ruta con ese origen y destino.");
        }
    }

    public int saveVehicle(int actor, Map<String, ?> data, Integer id) {
        String plate = field(data, "placa", "Placa", 12).toUpperCase(Locale.ROOT);
        if (!plate.matches("[A-Z0-9-]{5,12}")) {
            throw new Problem("La placa admite de 5 a 12 letras, números o guiones.");
        }
        int capacity = positiveId(data, "capacidad", "Capacidad", 100);
        String status = choice(data, "estado", "Estado", "ACTIVO", "INACTIVO");
        try {
            return db.perform(c -> {
                if (id != null) {
                    Row old = one(c, "SELECT capacidad FROM dbo.Vehiculo WITH(UPDLOCK,HOLDLOCK) WHERE id_vehiculo=?", id);
                    if (old == null) {
                        throw new Problem(404, "El vehículo no existe.");
                    }
                    if (old.number("capacidad") != capacity
                            && one(c, "SELECT TOP(1) id_viaje FROM dbo.Viaje WHERE id_vehiculo=?", id) != null) {
                        throw new Problem(409, "Esta unidad ya tiene salidas. Conserva su configuración de asientos para mantener el historial.");
                    }
                }
                int saved = writeVehicle(c, id, plate, capacity, status);
                Accounts.log(c, actor, "Guardó vehículo " + plate);
                return saved;
            });
        } catch (Failure error) {
            throw conflict(error, "Ya existe un vehículo con esa placa.");
        }
    }

    public static int writeVehicle(Connection c, Integer id, String plate, int capacity, String status) throws SQLException {
        if (id == null) {
            id = one(c, INSERT_VEHICLE, plate, capacity, status).number("id_vehiculo");
        } else {
            execute(c, UPDATE_VEHICLE, plate, capacity, status, id);
        }
        execute(c, DELETE_SEATS, id, capacity);
        Set<Integer> existing = new HashSet<>();
        for (Row row : rows(c, EXISTING_SEATS, id)) {
            existing.add(row.number("numero"));
        }
        try (var insert = c.prepareStatement(INSERT_SEAT)) {
            insert.setInt(1, id);
            for (int number = 1; number <= capacity; number++) {
                if (!existing.contains(number)) {
                    insert.setInt(2, number);
                    insert.addBatch();
                }
            }
            insert.executeBatch();
        }
        return id;
    }

    private static void different(String origin, String destination) {
        if (origin.equalsIgnoreCase(destination)) {
            throw new Problem("El destino debe ser distinto del origen.");
        }
    }

    static RuntimeException conflict(Failure error, String message) {
        return error.hasCode(2601, 2627) ? new Problem(409, message) : error;
    }
}
