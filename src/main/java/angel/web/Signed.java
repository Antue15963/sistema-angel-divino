package angel.web;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

import static angel.domain.Domain.*;

final class Signed {
    static String sign(String secret, String purpose, String epoch, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((purpose + "." + epoch + ".").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException(error);
        }
    }

    static boolean current(String timestamp, int age) {
        return timestamp.matches("[0-9]{1,12}")
                && Math.abs(Instant.now().getEpochSecond() - Long.parseLong(timestamp)) <= age;
    }

    static Map<String, Object> authenticate(String secret, String purpose, Http.Request request) throws java.io.IOException {
        String timestamp = request.header("X-Angel-Time");
        String supplied = request.header("X-Angel-Signature");
        if (secret.length() < 32 || !timestamp.matches("[0-9]{1,12}")) {
            throw new Problem(401, "Resultado electrónico sin autenticación válida.");
        }
        if (!current(timestamp, 300)) {
            throw new Problem(401, "La firma del proveedor venció.");
        }
        byte[] body = request.body();
        if (!equalSecret(sign(secret, purpose, timestamp, body), supplied)) {
            throw new Problem(401, "Resultado electrónico sin autenticación válida.");
        }
        return Json.object(body, "El proveedor debe enviar un objeto JSON válido.");
    }

    static String token(String secret, String purpose, byte[] body) {
        String epoch = Long.toString(Instant.now().getEpochSecond());
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(body);
        return epoch + "." + encoded + "." + sign(secret, purpose, epoch, encoded.getBytes(StandardCharsets.US_ASCII));
    }

    static byte[] tokenBody(String secret, String purpose, String token, int maxAge) {
        if (token.length() > 3800) {
            return null;
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3 || !current(parts[0], maxAge)
                || !equalSecret(sign(secret, purpose, parts[0], parts[1].getBytes(StandardCharsets.US_ASCII)), parts[2])) {
            return null;
        }
        try {
            return Base64.getUrlDecoder().decode(parts[1]);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
