package angel.web;

import angel.config.Config;
import angel.data.Database;
import angel.operations.DemoData;
import angel.service.Trips;

import com.sun.net.httpserver.HttpServer;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

import static angel.data.Database.*;
import static angel.domain.Domain.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SqlFlowTest {
    private static final String SECRET = "angel-pruebas-pasarela-separada-2026";
    private static Database db;
    private static HttpServer portal;
    private static HttpServer providerServer;
    private static Provider provider;
    private static String base;
    private static String providerBase;
    private static final String SUFFIX = token(5).replace('-', 'X').replace('_', 'Z').toUpperCase(Locale.ROOT);
    private static final String PASSWORD = "AngelDemo-2026!";
    private static final String API = "/api/v1";
    private static int routeId;
    private static int vehicleId;
    private static int tripId;
    private static List<Row> seats;
    private static final String ORIGIN = "Origen " + SUFFIX;
    private static final String DESTINATION = "Destino " + SUFFIX;

    @BeforeAll
    static void start() throws IOException {
        String jdbc = Objects.toString(System.getenv("ANGEL_TEST_SQL_JDBC_URL"), "");
        if (jdbc.isEmpty()) {
            jdbc = Config.jdbcFromOdbc(Objects.toString(System.getenv("ANGEL_TEST_CONNECTION_STRING"), ""));
        }
        assumeTrue(!jdbc.isEmpty(), "Configura una base SQL Server de pruebas para las pruebas de integración.");
        int portalPort = freePort();
        int providerPort = freePort();
        base = "http://127.0.0.1:" + portalPort;
        providerBase = "http://127.0.0.1:" + providerPort;
        Config config = Config.from(Map.of("APP_ENV", "demo", "SQL_JDBC_URL", jdbc, "SECRET_KEY", SECRET,
                "PAYMENT_MODE", "demo", "PAYMENT_WEBHOOK_SECRET", SECRET, "APP_PUBLIC_URL", base,
                "PORT", Integer.toString(portalPort), "DEMO_PROVIDER_URL", providerBase));
        db = new Database(jdbc);
        db.migrate();
        db.migrate();
        DemoData.load(db, config, PASSWORD);
        provider = new Provider(config, db);
        providerServer = provider.server();
        portal = new Portal(config, db).server();
        providerServer.start();
        portal.start();
        Client program = client("programacion.demo");
        routeId = id(program.json(201, "POST", API + "/programacion/rutas",
                data("origen", ORIGIN, "destino", DESTINATION, "estado", "ACTIVA")), "id_ruta");
        vehicleId = id(program.json(201, "POST", API + "/programacion/vehiculos",
                data("placa", "J-" + SUFFIX, "capacidad", 12, "estado", "ACTIVO")), "id_vehiculo");
        Map<String, Object> trip = data("id_ruta", routeId, "id_vehiculo", vehicleId,
                "fecha_salida", today().plusDays(1) + "T09:30", "tarifa", "68.50", "estado", "PROGRAMADO");
        tripId = id(program.json(201, "POST", API + "/programacion/viajes", trip), "id_viaje");
        program.json(409, "POST", API + "/programacion/viajes", trip);
        program.json(403, "GET", API + "/personal/usuarios", null);
        seats = new Trips(db).mapFor(tripId).seats();
    }

    @AfterAll
    static void stop() {
        if (portal != null) {
            portal.stop(0);
        }
        if (providerServer != null) {
            providerServer.stop(0);
        }
        if (db != null) {
            db.close();
        }
    }

    @Test
    void portalOwnershipCancellationAndConcurrentSeatHold() throws Exception {
        Client visitor = client(null);
        Map<String, Object> search = visitor.json(200, "GET", API + "/viajes" + Http.params(data(
                "origen", ORIGIN, "destino", DESTINATION, "fecha", today().plusDays(1))), null);
        assertEquals(1, ((List<?>) search.get("viajes")).size());
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Client competitor = client(null);
            Future<Integer> first = executor.submit(() -> visitor.send("POST", API + "/reservas", passenger(0, "WEB", "A")).statusCode());
            Future<Integer> second = executor.submit(() -> competitor.send("POST", API + "/reservas", passenger(0, "WEB", "B")).statusCode());
            assertEquals(Set.of(201, 409), Set.of(first.get(), second.get()));
        }
        String code = book(visitor, 1, "WEB");
        Client outsider = client(null);
        outsider.json(403, "GET", API + "/reservas/" + code, null);
        outsider.json(404, "POST", API + "/reservas/verificacion", data("codigo", code, "documento", "BAD-1234"));
        outsider.json(200, "POST", API + "/reservas/verificacion",
                data("codigo", code, "documento", documentFor(1, "X")));
        assertEquals("CANCELADA", record(outsider.json(200, "POST", API + "/reservas/" + code + "/cancelacion", null)).get("estado"));
        assertNotEquals(code, book(visitor, 1, "WEB"));
    }

    @Test
    void agencyCashAndTicketAreIdempotent() throws Exception {
        Client agent = client("agente.demo");
        Client cashier = client("caja.demo");
        String code = book(agent, 2, "AGENCIA");
        String path = API + "/reservas/" + code;
        var cash = data("monto", "68.50", "referencia", "CAJA-" + SUFFIX, "operacion", UUID.randomUUID().toString());
        agent.json(403, "POST", path + "/efectivo", cash);
        cashier.json(422, "POST", path + "/efectivo", data("monto", "1", "referencia", "MAL-" + SUFFIX,
                "operacion", UUID.randomUUID().toString()));
        Map<String, Object> first = cashier.json(200, "POST", path + "/efectivo", cash);
        assertEquals(first, cashier.json(200, "POST", path + "/efectivo", cash));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Callable<Object> issue = () -> record(agent.json(200, "POST", path + "/pasaje?personal=1", null)).get("pasaje");
            Future<Object> a = executor.submit(issue);
            Future<Object> b = executor.submit(issue);
            assertNotNull(a.get());
            assertEquals(a.get(), b.get());
        }
        assertPdf(agent.send("GET", path + "/pasaje.pdf?personal=1", null));
    }

    @Test
    void providerPersistsDecisionsAndLateApprovalDoesNotTakeAnotherSeat() throws Exception {
        assertEquals(200, new Client(providerBase).send("GET", "/salud", null).statusCode());
        Client visitor = client(null);
        String approved = book(visitor, 3, "WEB");
        String rejected = book(visitor, 4, "WEB");
        String late = book(visitor, 5, "WEB");
        decide(visitor, approved, "APROBADO");
        decide(visitor, rejected, "RECHAZADO");
        assertEquals("CONFIRMADA", state(visitor, approved).get("estado"));
        assertEquals("CANCELADA", state(visitor, rejected).get("estado"));
        Map<String, Object> queued = decide(visitor, late, "TARDIO");
        String operation = queued.get("operacion").toString();
        db.perform(c -> {
            Row stored = one(c, """
                    SELECT estado,DATEDIFF(millisecond,vence_en,notificar_desde) AS demora
                    FROM dbo.DemoOperacionProveedor WHERE operacion=CONVERT(uniqueidentifier,?)
                    """, operation);
            assertEquals("PENDIENTE", stored.text("estado"));
            assertEquals(2000, stored.number("demora"));
            execute(c, "UPDATE dbo.Reserva SET vence_en=DATEADD(second,-3,SYSUTCDATETIME()) WHERE codigo=?", late);
            execute(c, "UPDATE dbo.DemoOperacionProveedor SET notificar_desde=SYSUTCDATETIME() WHERE operacion=CONVERT(uniqueidentifier,?)",
                    operation);
            return null;
        });
        String replacement = book(visitor, 5, "WEB");
        provider.processDeliveries();
        provider.processDeliveries();
        assertEquals("VENCIDA", state(visitor, late).get("estado"));
        assertEquals("EN_CONCILIACION", state(visitor, late).get("pago"));
        assertEquals("TEMPORAL", state(visitor, replacement).get("estado"));
        visitor.json(401, "POST", API + "/pagos/resultados", data("operacion", operation));
    }

    @Test
    void administrationRevokesExistingSessionsAndExportsFilterData() throws Exception {
        Client program = client("programacion.demo");
        program.json(200, "PATCH", API + "/programacion/viajes/" + tripId, data("id_ruta", routeId, "id_vehiculo", vehicleId,
                "fecha_salida", today().plusDays(1) + "T09:30", "tarifa", "68.50", "estado", "PROGRAMADO"));
        Client admin = client("admin.demo");
        String user = "auditor." + SUFFIX.toLowerCase(Locale.ROOT);
        int reportRole = db.read(c -> one(c, "SELECT id_rol FROM dbo.Rol WHERE nombre='REPORTES'")).number("id_rol");
        int id = id(admin.json(201, "POST", API + "/personal/usuarios",
                data("usuario", user, "clave", PASSWORD, "id_rol", reportRole, "estado", "ACTIVO")), "id_usuario");
        Client reporter = client(user);
        String filter = Http.params(data("desde", today().plusDays(1), "hasta", today().plusDays(1), "id_ruta", routeId));
        reporter.json(200, "GET", API + "/personal/reportes" + filter, null);
        assertPdf(reporter.send("GET", API + "/personal/reportes/pdf" + filter, null));
        var excel = reporter.send("GET", API + "/personal/reportes/xlsx" + filter, null);
        assertEquals(200, excel.statusCode());
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(excel.body()))) {
            var row = workbook.getSheet("Salidas").getRow(1);
            assertEquals(ORIGIN + " – " + DESTINATION, row.getCell(1).getStringCellValue());
            assertEquals(12, row.getCell(3).getNumericCellValue());
            assertEquals(1, workbook.getSheet("Salidas").getLastRowNum());
        }
        admin.json(200, "PATCH", API + "/personal/usuarios/" + id,
                data("usuario", user, "id_rol", reportRole, "estado", "BLOQUEADO"));
        reporter.json(401, "GET", API + "/personal/reportes", null);
    }

    @Test
    void servesFiftyConcurrentSessionsAcrossPublicQueries() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Callable<List<Long>>> work = new ArrayList<>();
            CyclicBarrier barrier = new CyclicBarrier(50);
            String query = Http.params(data("origen", ORIGIN, "destino", DESTINATION, "fecha", today().plusDays(1)));
            for (int i = 0; i < 50; i++) {
                work.add(() -> {
                    try (Client visitor = new Client(base)) {
                        visitor.json(200, "GET", API + "/sesion", null);
                        barrier.await(20, TimeUnit.SECONDS);
                        List<Long> times = new ArrayList<>();
                        for (String path : List.of("/rutas", "/viajes" + query, "/viajes/" + tripId + "/asientos")) {
                            long start = System.nanoTime();
                            visitor.json(200, "GET", API + path, null);
                            times.add(System.nanoTime() - start);
                        }
                        return times;
                    }
                });
            }
            List<Long> durations = new ArrayList<>();
            for (Future<List<Long>> response : executor.invokeAll(work)) {
                durations.addAll(response.get());
            }
            durations.sort(Long::compare);
            long p95 = durations.get((int) Math.ceil(durations.size() * .95) - 1);
            System.out.printf(Locale.ROOT, "50 sesiones, %d consultas, p95 %.3f s%n", durations.size(), p95 / 1e9);
            assertTrue(p95 <= Duration.ofSeconds(3).toNanos(), "p95 superior a tres segundos");
        }
    }

    private static Map<String, Object> decide(Client visitor, String code, String decision) throws Exception {
        String path = API + "/reservas/" + code + "/pago-web";
        Map<String, Object> attempt = visitor.json(200, "POST", path, data("operacion", UUID.randomUUID().toString()));
        assertEquals(attempt.get("operacion"), visitor.json(200, "POST", path,
                data("operacion", UUID.randomUUID().toString())).get("operacion"));
        var approval = new Client(providerBase).postForm(URI.create(attempt.get("enlace").toString()), "resultado=" + decision);
        assertEquals(303, approval.statusCode(), new String(approval.body(), StandardCharsets.UTF_8));
        return attempt;
    }

    private static Map<String, Object> state(Client visitor, String code) throws Exception {
        return record(visitor.json(200, "GET", API + "/reservas/" + code, null));
    }

    private static String book(Client client, int index, String channel) throws Exception {
        return record(client.json(201, "POST", API + "/reservas", passenger(index, channel, "X"))).get("codigo").toString();
    }

    private static Map<String, Object> passenger(int index, String channel, String mark) {
        return data("id_viaje", tripId, "id_asiento", seats.get(index).number("id_asiento"),
                "documento", documentFor(index, mark), "nombres", "Lucía", "apellidos", "Rojas",
                "telefono", "999000100", "canal", channel);
    }

    private static String documentFor(int index, String mark) {
        return "J" + SUFFIX + index + mark;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> record(Map<String, Object> json) {
        return (Map<String, Object>) json.get("reserva");
    }

    private static int id(Map<String, Object> json, String field) {
        return ((Number) json.get(field)).intValue();
    }

    private static void assertPdf(HttpResponse<byte[]> response) {
        assertEquals(200, response.statusCode());
        assertEquals("%PDF-", new String(response.body(), 0, 5, StandardCharsets.US_ASCII));
    }

    private static int freePort() throws IOException {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static Client client(String login) {
        var client = new Client(base);
        client.csrf = client.json(200, "GET", API + "/sesion", null).get("csrf").toString();
        if (login != null) {
            client.csrf = client.json(200, "POST", API + "/sesion",
                    data("usuario", login, "clave", PASSWORD)).get("csrf").toString();
        }
        return client;
    }

    private static final class Client implements AutoCloseable {
        final String base;
        final HttpClient http = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .connectTimeout(Duration.ofSeconds(5)).build();
        String csrf;

        Client(String base) {
            this.base = base;
        }

        Map<String, Object> json(int expected, String method, String path, Map<String, Object> data) {
            var response = send(method, path, data);
            assertEquals(expected, response.statusCode(), new String(response.body(), StandardCharsets.UTF_8));
            return Json.object(response.body(), "Respuesta de prueba inválida.");
        }

        HttpResponse<byte[]> send(String method, String path, Map<String, Object> data) {
            var request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(10));
            if (csrf != null) {
                request.header("X-CSRF-Token", csrf);
            }
            var body = data == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(Json.write(data));
            if (data != null) {
                request.header("Content-Type", "application/json");
            }
            return send(request.method(method, body).build());
        }

        HttpResponse<byte[]> postForm(URI url, String body) {
            return send(HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build());
        }

        private HttpResponse<byte[]> send(HttpRequest request) {
            try {
                return http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new AssertionError(error);
            } catch (IOException error) {
                throw new AssertionError(error);
            }
        }

        @Override public void close() {
            http.close();
        }
    }
}
