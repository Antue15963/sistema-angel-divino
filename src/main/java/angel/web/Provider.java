package angel.web;

import angel.config.Config;
import angel.data.Database;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import static angel.data.Database.*;
import static angel.domain.Domain.*;

public final class Provider {
    private static final Logger LOG = Logger.getLogger(Provider.class.getName());
    private static final String READ = """
            SELECT CONVERT(varchar(36),operacion) AS operacion,reserva,monto,vence_en,
                estado,referencia,notificar_desde,fecha_pago,notificado
            FROM dbo.DemoOperacionProveedor %s WHERE operacion=CONVERT(uniqueidentifier,?)
            """;
    private static final String CHECKOUT_PURPOSE = "checkout-pasarela-angel";
    private final Config config;
    private final Database db;
    private final Http.Router router = new Http.Router();

    public Provider(Config config, Database db) {
        config.validateProvider();
        this.config = config;
        this.db = db;
        router.add("GET", "/salud", this::health);
        router.add("POST", "/api/intentos", this::start);
        router.add("POST", "/api/consultas", this::query);
        router.add("GET", "/cobro/([A-Za-z0-9_.-]+)", this::checkout);
        router.add("POST", "/cobro/([A-Za-z0-9_.-]+)", this::checkout);
    }

    public HttpServer server() throws IOException {
        db.perform(c -> {
            execute(c, resource("/sql/demo_provider.sql"));
            return null;
        });
        return Http.server("127.0.0.1", config.providerPort(), this::handle);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            Http.Request request;
            try {
                request = new Http.Request(exchange, false, 16 * 1024);
            } catch (Problem error) {
                exchange.sendResponseHeaders(error.status(), -1);
                return;
            }
            request.header("X-Content-Type-Options", "nosniff");
            request.header("X-Frame-Options", "DENY");
            request.header("Referrer-Policy", "no-referrer");
            request.header("Content-Security-Policy", "default-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
            try {
                if (Http.staticFile(request)) {
                    return;
                }
                request.header("Cache-Control", "no-store");
                if (!router.serve(request)) {
                    throw new Problem(404, "La página solicitada no está disponible.");
                }
            } catch (Problem error) {
                problem(request, error.status(), error.getMessage());
            } catch (Failure error) {
                LOG.log(Level.WARNING, "Error de persistencia de la pasarela", error);
                problem(request, 503, "El servicio de datos no está disponible. Intenta nuevamente.");
            } catch (RuntimeException error) {
                LOG.log(Level.SEVERE, "Error de la pasarela", error);
                problem(request, 500, "No se pudo completar la operación. Intenta nuevamente.");
            }
        }
    }

    private void health(Http.Request request) throws IOException {
        try {
            db.read(c -> one(c, "SELECT TOP(1) operacion FROM dbo.DemoOperacionProveedor"));
            request.json(200, data("estado", "operativo"));
        } catch (Failure error) {
            request.json(503, data("estado", "no disponible"));
        }
    }

    private void start(Http.Request request) throws IOException {
        Map<String, Object> data = Signed.authenticate(config.paymentSecret(), "inicio", request);
        String operation = operationId(data.get("operacion"));
        String code = reservationCode(data.get("reserva"));
        var amount = money(data.get("monto"));
        var expiry = offsetTime(data.get("vence_en"), "El vencimiento no es válido.");
        db.perform(c -> {
            Row record = read(c, operation, true);
            if (record == null) {
                execute(c, """
                        INSERT dbo.DemoOperacionProveedor(operacion,reserva,monto,vence_en,estado,referencia)
                        VALUES (CONVERT(uniqueidentifier,?),?,?,?,'PENDIENTE',?)
                        """, operation, code, amount, expiry, "DEMO-" + operation.toUpperCase(java.util.Locale.ROOT));
            } else if (!record.is("reserva", code) || amount.compareTo(record.money("monto")) != 0) {
                throw new Problem(409, "El identificador ya existe con datos diferentes.");
            }
            return null;
        });
        request.json(200, data("checkout", "/cobro/" + Signed.token(config.paymentSecret(), CHECKOUT_PURPOSE,
                operation.getBytes(StandardCharsets.US_ASCII))));
    }

    private void query(Http.Request request) throws IOException {
        String operation = operationId(Signed.authenticate(config.paymentSecret(), "consulta", request).get("operacion"));
        Row record = db.read(c -> read(c, operation, false));
        request.json(200, event(record));
    }

    private void checkout(Http.Request request) throws IOException {
        String token = request.part(1);
        byte[] body = Signed.tokenBody(config.paymentSecret(), CHECKOUT_PURPOSE, token, 7200);
        if (body == null) {
            throw new Problem(404, "El enlace de cobro ya no está disponible.");
        }
        String operation = operationId(new String(body, StandardCharsets.US_ASCII));
        boolean post = request.method.equals("POST");
        Map<String, Object> form = post ? request.form() : Map.of();
        Row record = db.perform(c -> {
            Row found = read(c, operation, post);
            if (found == null) {
                throw new Problem(404, "El intento de demostración no existe.");
            }
            if (post && found.is("estado", "PENDIENTE") && found.get("notificar_desde") == null) {
                String decision = choice(form, "resultado", "Resultado", "APROBADO", "RECHAZADO", "TARDIO");
                if (decision.equals("TARDIO")) {
                    execute(c, """
                            UPDATE dbo.DemoOperacionProveedor SET notificar_desde=DATEADD(second,2,vence_en)
                            WHERE operacion=CONVERT(uniqueidentifier,?)
                            """, operation);
                } else {
                    execute(c, """
                            UPDATE dbo.DemoOperacionProveedor
                            SET estado=?,fecha_pago=CASE WHEN ?='APROBADO' THEN SYSUTCDATETIME() END
                            WHERE operacion=CONVERT(uniqueidentifier,?)
                            """, decision, decision, operation);
                }
                return read(c, operation, false);
            }
            return found;
        });
        if (post) {
            if (!record.is("estado", "PENDIENTE")) {
                tryDeliver(record);
            }
            request.redirect("/cobro/" + token, 303);
        } else {
            request.html(200, new CheckoutPage(request).render(record,
                    config.publicUrl() + "/reservas/" + record.text("reserva"), null));
        }
    }

    public void processDeliveries() {
        var due = db.perform(c -> {
            execute(c, """
                    UPDATE dbo.DemoOperacionProveedor SET estado='APROBADO',fecha_pago=SYSUTCDATETIME()
                    WHERE estado='PENDIENTE' AND notificar_desde<=SYSUTCDATETIME();
                    """);
            return rows(c, """
                    SELECT TOP(30) CONVERT(varchar(36),operacion) AS operacion,estado,monto,referencia,fecha_pago
                    FROM dbo.DemoOperacionProveedor WHERE notificado=0 AND estado IN ('APROBADO','RECHAZADO')
                    ORDER BY notificar_desde,operacion
                    """);
        });
        due.forEach(this::tryDeliver);
    }

    private void tryDeliver(Row record) {
        try {
            Gateway.exchange(config.publicUrl(), "/api/v1/pagos/resultados", "resultado", config.paymentSecret(), event(record));
            db.perform(c -> {
                execute(c, "UPDATE dbo.DemoOperacionProveedor SET notificado=1 WHERE operacion=CONVERT(uniqueidentifier,?)",
                        record.text("operacion"));
                return null;
            });
        } catch (Problem error) {
            LOG.warning("Entrega de demostración pendiente para " + record.text("operacion"));
        }
    }

    private static Row read(Connection c, String operation, boolean lock) throws SQLException {
        Row row = one(c, READ.formatted(lock ? "WITH(UPDLOCK,HOLDLOCK)" : ""), operation);
        if (row == null && !lock) {
            throw new Problem(404, "El intento de demostración no existe.");
        }
        return row;
    }

    private static Map<String, Object> event(Row record) {
        return data("operacion", record.text("operacion"), "estado", record.text("estado"),
                "referencia", record.text("referencia"), "monto", record.money("monto").toPlainString(),
                "fecha_pago", isoUtc(record.time("fecha_pago")));
    }

    private static void problem(Http.Request request, int status, String message) throws IOException {
        if (!request.sent) {
            if (request.api) {
                request.json(status, data("error", message));
            } else {
                request.html(status, new CheckoutPage(request).render(null, null, message));
            }
        }
    }
}
