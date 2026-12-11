package angel.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public final class Domain {
    public static final ZoneId LIMA = ZoneId.of("America/Lima");
    public static final ZoneOffset UTC = ZoneOffset.UTC;
    public static final Map<String, Set<String>> PERMISSIONS = Map.of(
            "ADMIN", Set.of("programacion", "usuarios", "reportes"),
            "PROGRAMACION", Set.of("programacion"), "AGENTE", Set.of("agencia"),
            "CAJA", Set.of("caja"), "REPORTES", Set.of("reportes"));
    public static final Map<String, String> RESERVATION_LABELS = Map.of(
            "TEMPORAL", "Temporal", "CONFIRMADA", "Confirmada", "CANCELADA", "Cancelada", "VENCIDA", "Vencida");
    public static final Map<String, String> PAYMENT_LABELS = Map.of(
            "PENDIENTE", "Pendiente", "APROBADO", "Aprobado", "RECHAZADO", "Rechazado", "EN_CONCILIACION", "En conciliación");
    private static final SecureRandom RANDOM = new SecureRandom();

    public static final class Problem extends RuntimeException {
        private final int status;

        public Problem(String message) {
            this(422, message);
        }

        public Problem(int status, String message) {
            super(message);
            this.status = status;
        }

        public int status() {
            return status;
        }
    }

    public record Passenger(String document, String names, String surnames, String phone, String email) {}
    public record Period(LocalDateTime start, LocalDateTime end) {}

    public static Map<String, Object> data(Object... fields) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < fields.length; i += 2) {
            result.put((String) fields[i], fields[i + 1]);
        }
        return result;
    }

    public static String field(Map<String, ?> data, String key, String label, int limit) {
        return field(data, key, label, limit, true);
    }

    public static String field(Map<String, ?> data, String key, String label, int limit, boolean required) {
        Object raw = data.containsKey(key) ? data.get(key) : "";
        if (!(raw instanceof String value)) {
            throw new Problem(label + " no tiene el formato esperado.");
        }
        value = value.strip();
        if (value.codePointCount(0, value.length()) > limit || value.chars().anyMatch(c -> c < 32)) {
            throw new Problem(label + " admite hasta " + limit + " caracteres válidos.");
        }
        if (required && value.isEmpty()) {
            throw new Problem("Completa el campo " + label.toLowerCase(Locale.ROOT) + ".");
        }
        return value;
    }

    public static String choice(Map<String, ?> data, String key, String label, String... choices) {
        String value = field(data, key, label, 40);
        if (!Arrays.asList(choices).contains(value)) {
            throw new Problem("Selecciona una opción válida para " + label.toLowerCase(Locale.ROOT) + ".");
        }
        return value;
    }

    public static int positiveId(Map<String, ?> data, String key, String label) {
        return positiveId(data, key, label, Integer.MAX_VALUE);
    }

    public static int positiveId(Map<String, ?> data, String key, String label, int maximum) {
        try {
            int number = Integer.parseInt(Objects.toString(data.get(key), "").strip());
            if (number >= 1 && number <= maximum) {
                return number;
            }
        } catch (NumberFormatException ignored) {
        }
        throw new Problem("Selecciona un valor válido para " + label.toLowerCase(Locale.ROOT) + ".");
    }

    public static BigDecimal money(Object value) {
        try {
            BigDecimal amount = new BigDecimal(Objects.toString(value).strip());
            if (amount.signum() > 0 && amount.compareTo(new BigDecimal("99999999.99")) <= 0) {
                return amount.setScale(2, RoundingMode.UNNECESSARY);
            }
        } catch (IllegalArgumentException | ArithmeticException ignored) {
        }
        throw new Problem("El importe debe ser positivo y tener hasta dos decimales.");
    }

    public static LocalDate today() {
        return LocalDate.now(LIMA);
    }

    static LocalDate localDate(Object value, String label) {
        try {
            String text = Objects.toString(value, "");
            LocalDate parsed = text.matches("[0-9]{8}")
                    ? LocalDate.parse(text, DateTimeFormatter.BASIC_ISO_DATE) : LocalDate.parse(text);
            if (parsed.getYear() >= 2000 && !parsed.isAfter(LocalDate.of(2099, 12, 30))) {
                return parsed;
            }
        } catch (DateTimeException ignored) {
        }
        throw new Problem("Ingresa un valor válido para " + label + ".");
    }

    public static LocalDateTime utc(LocalDateTime peru) {
        return peru.atZone(LIMA).withZoneSameInstant(UTC).toLocalDateTime();
    }

    public static Period period(Object start, Object end) {
        LocalDate first = localDate(start, "la fecha desde");
        LocalDate last = localDate(end, "la fecha hasta");
        if (last.isBefore(first) || last.isAfter(first.plusDays(366))) {
            throw new Problem("El periodo debe ser cronológico y no superar 367 días.");
        }
        return new Period(utc(first.atStartOfDay()), utc(last.plusDays(1).atStartOfDay()));
    }

    public static LocalDateTime departure(Object value) {
        try {
            LocalDateTime parsed = LocalDateTime.parse(Objects.toString(value, "").replace(' ', 'T'));
            localDate(parsed.toLocalDate(), "la fecha");
            return utc(parsed);
        } catch (DateTimeException ignored) {
            throw new Problem("Ingresa una fecha y hora de salida válidas.");
        }
    }

    public static LocalDateTime offsetTime(Object value, String error) {
        try {
            return OffsetDateTime.parse(Objects.toString(value, "").replace(' ', 'T'))
                    .withOffsetSameInstant(UTC).toLocalDateTime();
        } catch (DateTimeException ignored) {
            throw new Problem(error);
        }
    }

    public static String isoUtc(LocalDateTime date) {
        return date == null ? null : DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(date) + "Z";
    }

    public static String document(Map<String, ?> data) {
        String value = field(data, "documento", "Documento", 20).toUpperCase(Locale.ROOT);
        if (!value.matches("[A-Z0-9-]{5,20}")) {
            throw new Problem("El documento debe contener de 5 a 20 letras, dígitos o guiones.");
        }
        return value;
    }

    public static Passenger passenger(Map<String, ?> data) {
        String names = field(data, "nombres", "Nombres", 80);
        String surnames = field(data, "apellidos", "Apellidos", 80);
        String phone = field(data, "telefono", "Teléfono", 20);
        String email = field(data, "correo", "Correo electrónico", 120, false);
        if (!phone.matches("\\+?[0-9 ()-]{7,20}") || phone.chars().filter(Character::isDigit).count() < 7) {
            throw new Problem("Ingresa un teléfono válido con al menos siete dígitos.");
        }
        if (!email.isEmpty() && !email.matches("(?U)[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new Problem("Ingresa un correo electrónico válido.");
        }
        return new Passenger(document(data), names, surnames, phone, email);
    }

    public static String reservationCode(Object raw) {
        String code = field(data("codigo", raw), "codigo", "Código de reserva", 24).toUpperCase(Locale.ROOT);
        if (!code.matches("RES-[A-F0-9]{20}")) {
            throw new Problem(404, "Código de reserva o datos de verificación incorrectos.");
        }
        return code;
    }

    static byte[] random(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    public static String newCode(String prefix) {
        return prefix + "-" + HexFormat.of().withUpperCase().formatHex(random(10));
    }

    public static String token(int length) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random(length));
    }

    public static String operationId(Object value) {
        String text = Objects.toString(value, "").replace("urn:", "").replace("uuid:", "")
                .replace("{", "").replace("}", "").replace("-", "");
        if (!text.matches("[A-Fa-f0-9]{32}")) {
            throw new Problem("El identificador de operación no es válido.");
        }
        return (text.substring(0, 8) + "-" + text.substring(8, 12) + "-" + text.substring(12, 16)
                + "-" + text.substring(16, 20) + "-" + text.substring(20)).toLowerCase(Locale.ROOT);
    }

    public static boolean equalSecret(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
