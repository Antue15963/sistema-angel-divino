package angel.web;

import angel.config.Config;
import angel.data.Database;
import angel.service.Accounts;
import angel.service.Payments;
import angel.service.Reports;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static angel.domain.Domain.*;
import static org.junit.jupiter.api.Assertions.*;

class DomainTest {
    @Test
    void validatesMoneyAndPassenger() {
        assertEquals(new BigDecimal("69.20"), money("69.20"));
        assertEquals(new BigDecimal("69.20"), money("69.200"));
        for (Object invalid : new Object[]{true, 0, "-1", "1.001", "100000000.00", "NaN", ""}) {
            assertThrows(Problem.class, () -> money(invalid));
        }
        var passenger = passenger(data("documento", "doc-123", "nombres", " Lucía ", "apellidos", "Rojas",
                "telefono", "+51 987-654-321", "correo", "lucia@example.test"));
        assertEquals("DOC-123", passenger.document());
        assertEquals("Lucía", passenger.names());
        assertThrows(Problem.class, () -> document(data("documento", "…1234")));
        assertThrows(Problem.class, () -> passenger(data("documento", "doc-123", "nombres", "Lucía", "apellidos", "Rojas",
                "telefono", "------1", "correo", "lucia@example.test")));
    }

    @Test
    void convertsPeruvianCalendarAndValidatesIdentifiers() {
        var period = period("2026-06-03", "2026-06-03");
        assertEquals(LocalDateTime.parse("2026-06-03T05:00"), period.start());
        assertEquals(LocalDateTime.parse("2026-06-04T05:00"), period.end());
        assertThrows(Problem.class, () -> period("2026-06-04", "2026-06-03"));
        assertThrows(Problem.class, () -> departure("2026-06-03T11:11+02:00"));
        assertEquals("2026-06-03T16:11:00Z", isoUtc(departure("2026-06-03T11:11")));
        String code = newCode("RES");
        assertEquals(code, reservationCode(code.toLowerCase(java.util.Locale.ROOT)));
        assertThrows(Problem.class, () -> positiveId(data("id", true), "id", "Asiento"));
        assertThrows(Problem.class, () -> operationId("ab"));
    }

    @Test
    void verifiesPasswordHashesAndSignsUnmodifiedBytes() {
        String hash = Accounts.password("Contraseña-Ángel-2026");
        assertTrue(Accounts.passwordMatches(hash, "Contraseña-Ángel-2026"));
        assertFalse(Accounts.passwordMatches(hash, "otra contraseña"));
        byte[] json = Json.write(data("nombre", "Lucía", "monto", new BigDecimal("68.50")));
        String secret = "clave-de-pruebas-de-sesion-local-larga";
        String token = Signed.token(secret, "prueba", json);
        assertArrayEquals(json, Signed.tokenBody(secret, "prueba", token, 30));
        assertNull(Signed.tokenBody(secret, "otro", token, 30));
        assertNull(Signed.tokenBody(secret, "prueba", token + "00", 30));
    }

    @Test
    void acceptsWindowsOdbcSettingsAndKeepsJdbcCredentialsQuoted() {
        String jdbc = Config.jdbcFromOdbc("Driver={ODBC Driver 18 for SQL Server};Server=lpc:.;Database=Angel;"
                + "Trusted_Connection=yes;Encrypt=yes;TrustServerCertificate=yes");
        assertEquals("jdbc:sqlserver://localhost;databaseName={Angel};encrypt={true};"
                + "trustServerCertificate={true};integratedSecurity={true}", jdbc);
        assertTrue(Config.jdbcFromOdbc("Server=localhost,1433;UID=angel;PWD={a;b}}c}").contains("password={a;b}}c}"));
    }

    @Test
    void calculatesOccupancyAndRequiresAnApprovalAmount() {
        var row = new Database.Row();
        row.putAll(data("ofertados", 140, "reservas", 120, "temporales", 16, "canceladas", 4,
                "vencidas", 4, "confirmadas", 96, "ventas", 96, "ingresos", new BigDecimal("7680.00"), "conciliacion", 0));
        var summary = Reports.summarize(List.of(row));
        assertEquals(80.0, ((Number) summary.get("ocupacion")).doubleValue());
        assertEquals(112, summary.number("ocupados"));
        assertEquals(0.0, ((Number) Reports.summarize(List.of()).get("ocupacion")).doubleValue());
        assertThrows(Problem.class, () -> Payments.Result.parse(data("estado", "APROBADO",
                "operacion", "a2f09fc2-668f-4523-825d-2630412273af", "referencia", "DEMO-1")));
    }

    @Test
    void productionRequiresForwardedHttpsAndSetsSecureCookies() throws Exception {
        Config config = Config.from(Map.of("APP_ENV", "production", "APP_PUBLIC_URL", "https://example.test",
                "SECRET_KEY", "angel-pruebas-de-https-en-produccion", "TRUST_PROXY", "1", "PORT", "0",
                "SQL_JDBC_URL", "jdbc:sqlserver://127.0.0.1:1;databaseName=unused"));
        try (Database database = new Database(config.jdbc()); HttpClient client = HttpClient.newHttpClient()) {
            var server = new Portal(config, database).server();
            server.start();
            try {
                URI session = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1/sesion");
                assertEquals(400, client.send(HttpRequest.newBuilder(session).GET().build(), HttpResponse.BodyHandlers.discarding())
                        .statusCode());
                var forwarded = HttpRequest.newBuilder(session).header("X-Forwarded-Proto", "https").GET().build();
                var response = client.send(forwarded, HttpResponse.BodyHandlers.discarding());
                assertEquals(200, response.statusCode());
                var cookie = response.headers().firstValue("Set-Cookie").orElseThrow();
                assertTrue(cookie.contains("Secure"));
                assertTrue(cookie.contains("HttpOnly"));
                assertTrue(response.headers().firstValue("Strict-Transport-Security").isPresent());
                assertTrue(response.headers().firstValue("Access-Control-Allow-Origin").isEmpty());
            } finally {
                server.stop(0);
            }
        }
    }
}
