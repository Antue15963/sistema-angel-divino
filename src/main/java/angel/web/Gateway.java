package angel.web;

import angel.config.Config;
import angel.service.Payments;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

import static angel.data.Database.Row;
import static angel.domain.Domain.*;

final class Gateway {
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
            .version(HttpClient.Version.HTTP_1_1).build();
    private final Config config;

    Gateway(Config config) {
        this.config = config;
    }

    String start(Row attempt, Row reservation) {
        Map<String, Object> result = exchange(config.providerUrl(), "/api/intentos", "inicio", config.paymentSecret(),
                data("operacion", attempt.text("operacion"), "reserva", reservation.text("codigo"),
                        "monto", attempt.money("monto").toPlainString(), "vence_en", isoUtc(reservation.time("vence_en"))));
        String path = Objects.toString(result.get("checkout"), "");
        if (!path.matches("/cobro/[A-Za-z0-9_.-]+")) {
            throw new Problem(502, "La pasarela no devolvió una página de pago válida.");
        }
        return config.providerUrl() + path;
    }

    Payments.Result query(String operation) {
        return Payments.Result.parse(exchange(config.providerUrl(), "/api/consultas", "consulta", config.paymentSecret(),
                data("operacion", operation)));
    }

    static Map<String, Object> exchange(URI base, String path, String purpose, String secret, Map<String, Object> data) {
        byte[] body = Json.write(data);
        String epoch = Long.toString(Instant.now().getEpochSecond());
        HttpRequest request = HttpRequest.newBuilder(URI.create(base.toString() + path)).timeout(Duration.ofSeconds(4))
                .header("Content-Type", "application/json")
                .header("X-Angel-Time", epoch)
                .header("X-Angel-Signature", Signed.sign(secret, purpose, epoch, body))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        try {
            var response = CLIENT.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (var stream = response.body()) {
                if (response.statusCode() != 200) {
                    throw unavailable();
                }
                byte[] result = stream.readNBytes(16385);
                if (result.length > 16384) {
                    throw new Problem(502, "La respuesta de la pasarela es inválida.");
                }
                try {
                    return Json.object(result, "La respuesta de la pasarela es inválida.");
                } catch (Problem error) {
                    throw new Problem(502, error.getMessage());
                }
            }
        } catch (IOException error) {
            throw unavailable();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw unavailable();
        }
    }

    private static Problem unavailable() {
        return new Problem(503, "No se pudo comunicar con la pasarela. Reintenta con la misma operación.");
    }
}
