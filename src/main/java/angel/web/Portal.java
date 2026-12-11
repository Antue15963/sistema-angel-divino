package angel.web;

import angel.config.Config;
import angel.data.Database;
import angel.data.Sql;
import angel.export.Exports;
import angel.service.Accounts;
import angel.service.Payments;
import angel.service.Reservations;
import angel.service.Trips;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.util.*;
import java.util.logging.Level;
import java.util.logging.Logger;

import static angel.data.Database.*;
import static angel.domain.Domain.*;

public final class Portal {
    private static final Logger LOG = Logger.getLogger(Portal.class.getName());
    private static final String CODE = "/([^/]+)";
    private static final String TRIP = "/([0-9]+)";
    private static final String VERIFY = "/reservas/consulta";
    private static final String WEBHOOK = "/api/v1/pagos/resultados";
    private static final List<String> RESERVATION_FIELDS = List.of("codigo", "estado", "canal", "vence_en", "tarifa_pactada",
            "origen", "destino", "fecha_salida", "asiento", "pago", "pasaje", "vigente");

    final Config config;
    final Database db;
    final Http.Router router = new Http.Router();
    final Trips trips;
    final Reservations reservations;
    final Accounts accounts;
    private final Payments payments;
    private final Gateway gateway;
    private final Accounts.AttemptLimit loginLimit = new Accounts.AttemptLimit(12, 600);
    private final Accounts.AttemptLimit proofLimit = new Accounts.AttemptLimit(30, 600);

    public Portal(Config config, Database db) {
        config.validatePortal();
        this.config = config;
        this.db = db;
        trips = new Trips(db);
        reservations = new Reservations(db);
        accounts = new Accounts(db);
        payments = new Payments(db);
        gateway = config.payments() ? new Gateway(config) : null;
        router.add("GET", "/salud", this::health);
        router.add("GET", "/", this::home);
        router.add("GET", "/api/v1/rutas", r -> r.json(200, data("rutas", db.read(c -> rows(c, Sql.Trips.PUBLIC_ROUTES)))));
        routes("GET", this::search, "/viajes", "/api/v1/viajes");
        routes("GET", this::seats, "/viajes" + TRIP + "/asientos", "/api/v1/viajes" + TRIP + "/asientos");
        router.add("GET", "/viajes" + TRIP + "/reserva", this::booking);
        routes("POST", this::book, "/reservas", "/api/v1/reservas");
        router.add("GET", VERIFY, r -> r.html(200, views(r).lookup(null, null)));
        routes("POST", this::verify, VERIFY, "/api/v1/reservas/verificacion");
        routes("GET", this::detail, "/reservas" + CODE, "/api/v1/reservas" + CODE, "/personal/reservas" + CODE);
        routes("POST", this::cancel, "/reservas" + CODE + "/cancelacion", "/api/v1/reservas" + CODE + "/cancelacion",
                "/personal/reservas" + CODE + "/cancelacion");
        routes("POST", this::startPayment, "/reservas" + CODE + "/pago", "/api/v1/reservas" + CODE + "/pago-web");
        routes("POST", this::refreshPayment, "/reservas" + CODE + "/actualizar-pago", "/api/v1/reservas" + CODE + "/actualizar-pago");
        routes("POST", this::cash, "/personal/reservas" + CODE + "/efectivo", "/api/v1/reservas" + CODE + "/efectivo");
        router.add("POST", WEBHOOK, this::paymentResult);
        routes("POST", this::issue, "/reservas" + CODE + "/pasaje", "/api/v1/reservas" + CODE + "/pasaje",
                "/personal/reservas" + CODE + "/pasaje");
        routes("GET", r -> ticket(r, false), "/reservas" + CODE + "/pasaje", "/personal/reservas" + CODE + "/pasaje");
        routes("GET", r -> ticket(r, true), "/reservas" + CODE + "/pasaje\\.pdf", "/personal/reservas" + CODE + "/pasaje\\.pdf",
                "/api/v1/reservas" + CODE + "/pasaje\\.pdf");
        router.add("GET", "/api/v1/sesion", this::sessionInfo);
        router.add("GET", "/personal/acceso", this::loginPage);
        routes("POST", this::login, "/personal/acceso", "/api/v1/sesion");
        router.add("POST", "/personal/salir", this::logout);
        router.add("DELETE", "/api/v1/sesion", this::logout);
        new Management(this);
    }

    public HttpServer server() throws IOException {
        return Http.server(config.bindHost(), config.port(), this::handle);
    }

    void routes(String method, Http.Handler handler, String... paths) {
        for (String path : paths) {
            router.add(method, path, handler);
        }
    }

    private PortalPages views(Http.Request request) {
        return new PortalPages(request, config.demo());
    }

    boolean guarded(Http.Request r, String... permissions) throws IOException {
        if (r.user == null && !r.api && (r.method.equals("GET") || r.method.equals("HEAD"))) {
            r.redirect(views(r).url("access.login", "siguiente", r.path), 302);
            return false;
        }
        r.require(permissions);
        return true;
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            Http.Request request;
            try {
                request = new Http.Request(exchange, config.demo(), 32 * 1024);
            } catch (Problem error) {
                exchange.sendResponseHeaders(error.status(), -1);
                return;
            }
            boolean secure = request.secure(config.trustProxy());
            request.header("X-Content-Type-Options", "nosniff");
            request.header("X-Frame-Options", "DENY");
            request.header("Referrer-Policy", "same-origin");
            String formSources = gateway == null ? "'self'" : "'self' " + config.providerUrl();
            request.header("Content-Security-Policy", "default-src 'self'; img-src 'self' data:; style-src 'self'; "
                    + "script-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action " + formSources);
            if (secure) {
                request.header("Strict-Transport-Security", "max-age=31536000");
            }
            try {
                if (Http.staticFile(request)) {
                    return;
                }
                request.header("Cache-Control", "no-store");
                if (!request.path.equals("/salud") && !request.path.equals(WEBHOOK)) {
                    protect(request, secure);
                }
                if (!router.serve(request)) {
                    throw new Problem(404, "La página solicitada no está disponible.");
                }
            } catch (Problem error) {
                problem(request, error.status(), error.getMessage());
            } catch (Failure error) {
                LOG.log(Level.WARNING, "Error de persistencia", error);
                problem(request, 503, "El servicio de datos no está disponible. Intenta nuevamente.");
            } catch (RuntimeException error) {
                LOG.log(Level.SEVERE, "No se pudo procesar la solicitud", error);
                problem(request, 500, "No se pudo completar la operación. Intenta nuevamente.");
            }
        }
    }

    private void protect(Http.Request request, boolean secure) throws IOException {
        if (config.production() && !secure) {
            throw new Problem(400, "Esta aplicación requiere una conexión HTTPS.");
        }
        request.session = new Session(request, config);
        if (!request.safe()) {
            request.body();
            String token = request.header("X-CSRF-Token");
            if (token.isEmpty()) {
                token = Objects.toString(request.form().get("_csrf"), "");
            }
            if (!request.session.accepts(token)) {
                throw new Problem(403, "La sesión del formulario venció. Vuelve a abrir la página e inténtalo nuevamente.");
            }
        }
        String token = request.session.personal();
        if (token != null) {
            Row found = accounts.sessionUser(token);
            if (found != null && (request.role == null || found.is("rol", request.role))) {
                request.user = found;
            } else {
                request.session.clear();
            }
        }
    }

    private void problem(Http.Request r, int status, String message) throws IOException {
        if (!r.sent) {
            if (r.api || r.path.equals("/salud")) {
                r.json(status, data("error", message));
            } else {
                r.html(status, views(r).error("Revisa la operación", message));
            }
        }
    }

    private void health(Http.Request r) throws IOException {
        try {
            db.read(c -> one(c, "SELECT TOP(1) id_rol FROM dbo.Rol"));
            r.json(200, data("estado", "operativo"));
        } catch (Failure error) {
            r.json(503, data("estado", "no disponible"));
        }
    }

    private void sessionInfo(Http.Request r) throws IOException {
        r.json(200, data("csrf", r.session.csrf(), "usuario", r.user == null ? null : r.user.text("usuario"),
                "rol", r.user == null ? null : r.user.text("rol")));
    }

    private void loginPage(Http.Request r) throws IOException {
        if (r.user != null) {
            r.redirect(r.prefix + "/personal", 302);
        } else {
            r.html(200, views(r).login(r.query("siguiente"), null, null));
        }
    }

    private void login(Http.Request r) throws IOException {
        Map<String, Object> input = r.payload();
        String address = r.client(config.trustProxy());
        loginLimit.check(address);
        Row user;
        try {
            user = accounts.authenticate(input);
            if (r.role != null && !user.is("rol", r.role)) {
                throw new Problem(403, "Esta pestaña requiere una cuenta del perfil indicado.");
            }
        } catch (Problem error) {
            if (r.api) {
                throw error;
            }
            r.html(error.status(), views(r).login(Objects.toString(input.get("siguiente"), ""), input.get("usuario"), error.getMessage()));
            return;
        }
        loginLimit.clear(address);
        String token = token(32);
        accounts.openSession(user, token);
        r.session.login(token);
        r.user = user;
        if (r.api) {
            sessionInfo(r);
        } else {
            String target = Objects.toString(input.get("siguiente"), "");
            r.redirect(r.prefix + safeNext(target), 303);
        }
    }

    private static String safeNext(String target) {
        if (target.startsWith("/personal/") && !target.contains("\\") && !target.contains("%")
                && target.chars().noneMatch(c -> c <= 32 || c == 127)) {
            try {
                if (java.net.URI.create(target).normalize().getPath().startsWith("/personal/")) {
                    return target;
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        return "/personal";
    }

    private void logout(Http.Request r) throws IOException {
        if (r.user != null) {
            accounts.closeSession(r.actor(), r.session.personal());
        }
        r.session.clear();
        if (r.api) {
            r.empty(204);
        } else {
            r.session.flash("success", "Cerraste tu sesión.");
            r.redirect(r.prefix + "/personal/acceso", 303);
        }
    }

    private void home(Http.Request r) throws IOException {
        String html = db.read(c -> views(r).home(rows(c, Sql.Trips.PUBLIC_ROUTES), rows(c, Sql.Trips.DISCOVER), today()));
        r.html(200, html);
    }

    private boolean agency(Http.Request r) {
        boolean agency = r.query("agencia").equals("1");
        if (agency) {
            r.require("agencia");
            r.internal = true;
        }
        return agency;
    }

    private void search(Http.Request r) throws IOException {
        boolean agency = agency(r);
        boolean searched = r.api || List.of("origen", "destino", "fecha").stream().anyMatch(k -> !r.query(k).isEmpty());
        List<Row> routes = r.api ? List.of() : db.read(c -> rows(c, Sql.Trips.PUBLIC_ROUTES));
        List<Row> records = List.of();
        String message = null;
        int status = 200;
        if (searched) {
            try {
                records = trips.search(r.query);
            } catch (Problem error) {
                if (r.api) {
                    throw error;
                }
                status = error.status();
                message = error.getMessage();
            }
        }
        if (r.api) {
            records.forEach(row -> row.put("fecha_salida", isoUtc(row.time("fecha_salida"))));
            r.json(200, data("viajes", records));
        } else {
            r.html(status, views(r).search(routes, records, message, searched, r.query, today(), agency));
        }
    }

    private void seats(Http.Request r) throws IOException {
        boolean agency = agency(r);
        var seatMap = trips.mapFor(r.partId(1));
        if (r.api) {
            seatMap.trip().put("fecha_salida", isoUtc(seatMap.trip().time("fecha_salida")));
            r.json(200, data("viaje", seatMap.trip(), "asientos", seatMap.seats()));
        } else {
            r.html(200, views(r).seats(seatMap.trip(), seatMap.seats(), agency));
        }
    }

    private void booking(Http.Request r) throws IOException {
        boolean agency = agency(r);
        int tripId = r.partId(1);
        int seatId = positiveId(r.query, "asiento", "Asiento");
        var seatMap = trips.mapFor(tripId);
        Row seat = available(seatMap, seatId);
        if (seat == null) {
            r.session.flash("warning", "El asiento seleccionado ya no está disponible. Elige otro.");
            r.redirect(views(r).url("portal.seat_map", "trip_id", tripId, "agencia", agency ? 1 : null), 302);
        } else {
            r.html(200, views(r).booking(seatMap.trip(), seat, agency, Map.of(), null));
        }
    }

    private void book(Http.Request r) throws IOException {
        Map<String, Object> input = r.payload();
        Object channel = input.getOrDefault("canal", "WEB");
        boolean agency = "AGENCIA".equals(channel);
        if (!agency && !"WEB".equals(channel)) {
            throw new Problem("El canal de la reserva es inválido.");
        }
        if (agency) {
            r.require("agencia");
            r.internal = true;
        }
        Row record;
        try {
            record = reservations.book(input, config.reservationMinutes(), channel.toString(), agency ? r.actor() : null);
        } catch (Problem error) {
            if (r.api) {
                throw error;
            }
            int tripId = positiveId(input, "id_viaje", "Viaje");
            var seatMap = trips.mapFor(tripId);
            Row seat = available(seatMap, positiveId(input, "id_asiento", "Asiento"));
            if (seat == null) {
                r.session.flash("warning", error.getMessage());
                r.redirect(views(r).url("portal.seat_map", "trip_id", tripId, "agencia", agency ? 1 : null), 303);
            } else {
                r.html(error.status(), views(r).booking(seatMap.trip(), seat, agency, input, error.getMessage()));
            }
            return;
        }
        if (!agency) {
            r.session.grant(record.text("codigo"));
        }
        if (r.api) {
            r.json(201, reservationJson(record));
        } else {
            r.session.flash("success", "Reserva registrada. Guarda el código para consultarla después.");
            r.redirect(reservationPath(r, record.text("codigo"), agency), 303);
        }
    }

    private static Row available(Trips.SeatMap map, int id) {
        return map.seats().stream().filter(row -> row.number("id_asiento") == id && !row.yes("ocupado")).findFirst().orElse(null);
    }

    private void verify(Http.Request r) throws IOException {
        proofLimit.check(r.client(config.trustProxy()));
        String code;
        try {
            code = reservations.verify(r.payload());
        } catch (Problem error) {
            if (r.api) {
                throw error;
            }
            r.html(error.status(), views(r).lookup(null, error.getMessage()));
            return;
        }
        r.session.grant(code);
        if (r.api) {
            r.json(200, data("codigo", code));
        } else {
            r.redirect(reservationPath(r, code, false), 303);
        }
    }

    private static boolean internal(Http.Request r) {
        return r.path.startsWith("/personal/") || r.api && r.query("personal").equals("1");
    }

    private Row loadReservation(Http.Request r, boolean internal) {
        String code = reservationCode(r.part(1));
        if (internal) {
            r.require("agencia", "caja");
        } else if (!r.session.verified(code)) {
            throw new Problem(403, "Verifica el código de reserva y el documento del titular para continuar.");
        }
        Row record = reservations.detail(code);
        if (internal && r.can("caja") && !record.is("canal", "AGENCIA")) {
            throw new Problem(404, "Caja solo puede consultar las reservas de agencia.");
        }
        return record;
    }

    private void detail(Http.Request r) throws IOException {
        boolean internal = internal(r);
        if (!r.api) {
            if (internal && !guarded(r, "agencia", "caja")) {
                return;
            }
            if (!internal && !r.session.verified(r.part(1).toUpperCase(Locale.ROOT))) {
                r.html(200, views(r).lookup(r.part(1), null));
                return;
            }
        }
        Row record = loadReservation(r, internal);
        if (r.api) {
            r.json(200, reservationJson(record));
        } else {
            r.html(200, views(r).reservation(record, internal, UUID.randomUUID().toString(), gateway != null));
        }
    }

    private void cancel(Http.Request r) throws IOException {
        boolean internal = internal(r);
        if (internal) {
            r.require("agencia");
        }
        Row record = loadReservation(r, internal);
        String code = record.text("codigo");
        Row updated = reservations.cancel(code, internal ? r.actor() : null);
        if (r.api) {
            r.json(200, reservationJson(updated));
        } else {
            r.session.flash("success", "Se canceló la reserva y se liberó el asiento.");
            r.redirect(reservationPath(r, code, internal), 303);
        }
    }

    private void startPayment(Http.Request r) throws IOException {
        Row reservation = loadReservation(r, false);
        if (gateway == null) {
            throw new Problem(503, "El pago en línea no está habilitado en este entorno.");
        }
        Row attempt = payments.beginWeb(reservation.text("codigo"), r.payload().get("operacion"));
        String checkout = attempt.is("estado", "PENDIENTE") ? gateway.start(attempt, reservation) : null;
        if (r.api) {
            Map<String, Object> response = paymentJson(attempt);
            if (checkout != null) {
                response.put("enlace", checkout);
            }
            r.json(200, response);
        } else {
            r.redirect(checkout != null ? checkout : reservationPath(r, reservation.text("codigo"), false), 303);
        }
    }

    private void refreshPayment(Http.Request r) throws IOException {
        Row record = loadReservation(r, false);
        if (gateway != null && record.is("pago", "PENDIENTE") && record.is("canal", "WEB")) {
            Payments.Result event = gateway.query(record.text("operacion"));
            if (!event.operation().equalsIgnoreCase(record.text("operacion"))) {
                throw new Problem(502, "La pasarela devolvió una operación diferente.");
            }
            payments.applyWeb(event);
        }
        if (r.api) {
            r.json(200, reservationJson(reservations.detail(record.text("codigo"))));
        } else {
            r.redirect(reservationPath(r, record.text("codigo"), false), 303);
        }
    }

    private void cash(Http.Request r) throws IOException {
        r.require("caja");
        Row reservation = loadReservation(r, true);
        Row attempt = payments.cash(reservation.text("codigo"), r.payload(), r.actor());
        if (r.api) {
            r.json(200, paymentJson(attempt));
        } else {
            r.session.flash("success", "Efectivo registrado y venta confirmada.");
            r.redirect(reservationPath(r, reservation.text("codigo"), true), 303);
        }
    }

    private void paymentResult(Http.Request r) throws IOException {
        if (gateway == null) {
            throw new Problem(503, "El canal electrónico no está habilitado.");
        }
        var event = Payments.Result.parse(Signed.authenticate(config.paymentSecret(), "resultado", r));
        r.json(200, paymentJson(payments.applyWeb(event)));
    }

    private void issue(Http.Request r) throws IOException {
        boolean internal = internal(r);
        if (internal) {
            r.require("agencia");
        }
        Row record = loadReservation(r, internal);
        String code = record.text("codigo");
        Row issued = reservations.issue(code, internal ? r.actor() : null);
        if (r.api) {
            r.json(200, reservationJson(issued));
        } else {
            r.redirect(reservationPath(r, code, internal) + "/pasaje", 303);
        }
    }

    private void ticket(Http.Request r, boolean download) throws IOException {
        boolean internal = internal(r);
        if (internal && !guarded(r, "agencia")) {
            return;
        }
        Row record = loadReservation(r, internal);
        if (record.get("pasaje") == null || !record.is("estado", "CONFIRMADA") || !record.is("pago", "APROBADO")) {
            throw new Problem(409, "Solicita la emisión cuando el pago esté aprobado.");
        }
        if (download) {
            r.download("application/pdf", record.text("pasaje") + ".pdf", Exports.ticket(record));
        } else {
            r.html(200, views(r).ticket(record, internal));
        }
    }

    private static String reservationPath(Http.Request r, String code, boolean internal) {
        return r.prefix + (internal ? "/personal/reservas/" : "/reservas/") + code;
    }

    private static Map<String, Object> reservationJson(Row record) {
        Map<String, Object> result = new LinkedHashMap<>();
        RESERVATION_FIELDS.forEach(field -> result.put(field, record.get(field)));
        result.put("vence_en", isoUtc(record.time("vence_en")));
        result.put("fecha_salida", isoUtc(record.time("fecha_salida")));
        return data("reserva", result);
    }

    private static Map<String, Object> paymentJson(Row attempt) {
        return data("estado", attempt.text("estado"), "operacion", attempt.text("operacion"));
    }
}
