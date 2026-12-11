package angel.web;

import angel.data.Database;
import angel.data.Sql;
import angel.export.Exports;
import angel.service.Reports;
import angel.service.Reservations;
import angel.service.Trips;

import java.io.IOException;
import java.time.LocalDate;
import java.util.*;

import static angel.data.Database.*;
import static angel.domain.Domain.*;

final class Management {
    private final Portal portal;
    private final Database db;
    private final Reports reports;

    Management(Portal portal) {
        this.portal = portal;
        db = portal.db;
        reports = new Reports(db);
        portal.router.add("GET", "/personal", this::home);
        portal.routes("GET", this::schedule, "/personal/programacion", "/api/v1/programacion/viajes");
        mutations(this::saveTrip, "/personal/programacion/viajes", "/api/v1/programacion/viajes");
        portal.routes("GET", this::catalogs, "/personal/catalogos", "/api/v1/programacion/catalogos");
        mutations(this::saveRoute, "/personal/catalogos/rutas", "/api/v1/programacion/rutas");
        mutations(this::saveVehicle, "/personal/catalogos/vehiculos", "/api/v1/programacion/vehiculos");
        portal.routes("GET", this::reservations, "/personal/reservas", "/api/v1/personal/reservas");
        portal.routes("GET", this::users, "/personal/usuarios", "/api/v1/personal/usuarios");
        mutations(this::saveUser, "/personal/usuarios", "/api/v1/personal/usuarios");
        portal.routes("GET", this::report, "/personal/reportes", "/api/v1/personal/reportes");
        portal.routes("GET", this::export, "/personal/reportes/([^/]+)", "/api/v1/personal/reportes/([^/]+)");
    }

    private void mutations(Http.Handler handler, String html, String api) {
        portal.routes("POST", handler, html + "(?:/([0-9]+))?", api);
        portal.router.add("PATCH", api + "/([0-9]+)", handler);
    }

    private void home(Http.Request r) throws IOException {
        if (portal.guarded(r)) {
            String path = r.can("reportes") ? "/personal/reportes"
                    : r.can("programacion") ? "/personal/programacion" : "/personal/reservas";
            r.redirect(r.prefix + path, 302);
        }
    }

    private void schedule(Http.Request r) throws IOException {
        if (!portal.guarded(r, "programacion")) {
            return;
        }
        String query = field(r.query, "q", "Búsqueda", 80, false);
        String status = field(r.query, "estado", "Estado", 15, false);
        if (!Set.of("", "PROGRAMADO", "CANCELADO", "REALIZADO").contains(status)) {
            throw new Problem("Selecciona un estado válido.");
        }
        int page = page(r);
        var view = db.read(c -> {
            Trips.Catalog catalog = Trips.catalog(c);
            List<Row> records = rows(c, Sql.Trips.SCHEDULED, query, query, status, status, (page - 1) * 20);
            Integer edit = optionalId(r.query("editar"));
            Row editing = edit == null || r.api ? null : one(c, Sql.Trips.TRIP_BY_ID, edit);
            return new Schedule(catalog, records, editing);
        });
        List<Row> trips = view.records();
        boolean next = trips.size() > 20;
        if (r.api) {
            r.json(200, data("viajes", first20(trips), "siguiente", next,
                    "rutas", view.catalog().routes(), "vehiculos", view.catalog().vehicles()));
        } else {
            r.html(200, views(r).schedule(first20(trips), next, page, query, status, view.editing(),
                    r.query("nuevo").equals("1"), view.catalog().routes(), view.catalog().vehicles()));
        }
    }

    private record Schedule(Trips.Catalog catalog, List<Row> records, Row editing) {}

    private void saveTrip(Http.Request r) throws IOException {
        r.require("programacion");
        Integer id = mutationId(r);
        int saved = portal.trips.saveTrip(r.actor(), r.payload(), id);
        saved(r, id, "id_viaje", saved, "Salida guardada.", "/personal/programacion");
    }

    private void catalogs(Http.Request r) throws IOException {
        if (!portal.guarded(r, "programacion")) {
            return;
        }
        Trips.Catalog catalog = db.read(Trips::catalog);
        if (r.api) {
            r.json(200, data("rutas", catalog.routes(), "vehiculos", catalog.vehicles()));
        } else {
            Row route = find(catalog.routes(), "id_ruta", optionalId(r.query("ruta")));
            Row vehicle = find(catalog.vehicles(), "id_vehiculo", optionalId(r.query("unidad")));
            r.html(200, views(r).catalogs(route, vehicle, catalog.routes(), catalog.vehicles()));
        }
    }

    private void saveRoute(Http.Request r) throws IOException {
        r.require("programacion");
        Integer id = mutationId(r);
        int saved = portal.trips.saveRoute(r.actor(), r.payload(), id);
        saved(r, id, "id_ruta", saved, "Ruta guardada.", "/personal/catalogos");
    }

    private void saveVehicle(Http.Request r) throws IOException {
        r.require("programacion");
        Integer id = mutationId(r);
        int saved = portal.trips.saveVehicle(r.actor(), r.payload(), id);
        saved(r, id, "id_vehiculo", saved, "Vehículo y asientos guardados.", "/personal/catalogos");
    }

    private void reservations(Http.Request r) throws IOException {
        if (!portal.guarded(r, "agencia", "caja")) {
            return;
        }
        String query = field(r.query, "q", "Búsqueda", 80, false);
        int page = page(r);
        String channel = r.can("caja") ? "AGENCIA" : "";
        List<Row> records = db.perform(c -> {
            Reservations.expire(c);
            return rows(c, Sql.Reservations.LIST_RECENT, channel, channel, query, query, (page - 1) * 20);
        });
        boolean next = records.size() > 20;
        if (r.api) {
            r.json(200, data("reservas", first20(records), "siguiente", next));
        } else {
            r.html(200, views(r).staffReservations(first20(records), next, page, query));
        }
    }

    private void users(Http.Request r) throws IOException {
        if (!portal.guarded(r, "usuarios")) {
            return;
        }
        String query = field(r.query, "q", "Búsqueda", 50, false);
        int page = page(r);
        var result = db.read(c -> {
            List<Row> records = rows(c, Sql.Accounts.USERS, query, query, (page - 1) * 20);
            List<Row> roles = rows(c, Sql.Accounts.ROLES);
            List<Row> activity = r.api ? List.of() : rows(c, Sql.Accounts.ACTIVITY);
            Integer id = optionalId(r.query("editar"));
            Row editing = id == null || r.api ? null : one(c, Sql.Accounts.USER_BY_ID, id);
            return new Users(records, roles, activity, editing);
        });
        boolean next = result.records().size() > 20;
        if (r.api) {
            r.json(200, data("usuarios", first20(result.records()), "roles", result.roles(), "siguiente", next));
        } else {
            r.html(200, views(r).users(first20(result.records()), result.roles(), result.activity(), result.editing(),
                    r.query("nuevo").equals("1"), page, query, next));
        }
    }

    private record Users(List<Row> records, List<Row> roles, List<Row> activity, Row editing) {}

    private void saveUser(Http.Request r) throws IOException {
        r.require("usuarios");
        Integer id = mutationId(r);
        int saved = portal.accounts.save(r.actor(), r.payload(), id);
        saved(r, id, "id_usuario", saved, "Cuenta guardada. El cambio ya figura en la bitácora.", "/personal/usuarios");
    }

    private void report(Http.Request r) throws IOException {
        if (!portal.guarded(r, "reportes")) {
            return;
        }
        LocalDate today = today();
        Map<String, Object> filters = data("desde", r.query("desde", today.minusDays(1).toString()),
                "hasta", r.query("hasta", today.plusDays(7).toString()), "id_ruta", r.query("id_ruta"));
        Reports.Report report;
        try {
            report = reports.load(filters);
        } catch (Problem error) {
            if (r.api) {
                throw error;
            }
            List<Row> routes = db.read(c -> rows(c, Sql.Trips.ROUTES));
            r.html(error.status(), views(r).reports(null, List.of(), List.of(), 0, 1, false, routes, filters, error.getMessage()));
            return;
        }
        List<Row> records = report.records();
        if (r.api) {
            r.json(200, data("salidas", records, "resumen", report.summary(), "filtros", filters, "rutas", report.routes()));
        } else {
            int page = page(r);
            int start = Math.min(records.size(), (page - 1) * 15);
            int end = Math.min(records.size(), start + 15);
            r.html(200, views(r).reports(report.summary(), records.subList(0, Math.min(6, records.size())),
                    records.subList(start, end), records.size(), page, end < records.size(), report.routes(), filters, null));
        }
    }

    private void export(Http.Request r) throws IOException {
        if (!portal.guarded(r, "reportes")) {
            return;
        }
        String format = r.part(1);
        if (!Set.of("pdf", "xlsx").contains(format)) {
            throw new Problem(404, "Formato de exportación desconocido.");
        }
        Reports.Report report = reports.load(r.query);
        Row selected = find(report.routes(), "id_ruta", optionalId(r.query("id_ruta")));
        String period = r.query("desde") + " a " + r.query("hasta") + " · "
                + (selected == null ? "Todas las rutas" : Exports.route(selected));
        if (format.equals("pdf")) {
            r.download("application/pdf", "reporte-angel-divino.pdf", Exports.reportPdf(report.records(), report.summary(), period));
        } else {
            r.download("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "reporte-angel-divino.xlsx",
                    Exports.reportXlsx(report.records(), report.summary(), period));
        }
    }

    private static void saved(Http.Request r, Integer id, String key, int saved, String notice, String path) throws IOException {
        if (r.api) {
            r.json(id == null ? 201 : 200, data(key, saved));
        } else {
            r.session.flash("success", notice);
            r.redirect(r.prefix + path, 303);
        }
    }

    private static Row find(List<Row> rows, String key, Integer id) {
        return id == null ? null : rows.stream().filter(row -> row.number(key) == id).findFirst().orElse(null);
    }

    private static int page(Http.Request r) {
        return r.query("pagina").isEmpty() ? 1 : positiveId(r.query, "pagina", "Página", 10000);
    }

    private static Integer mutationId(Http.Request r) {
        return r.api && r.method.equals("POST") ? null : r.partId(1);
    }

    private static Integer optionalId(String value) {
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static List<Row> first20(List<Row> records) {
        return records.subList(0, Math.min(records.size(), 20));
    }

    private StaffPages views(Http.Request request) {
        return new StaffPages(request, portal.config.demo());
    }
}
