package angel.config;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

public record Config(String environment, String secret, String jdbc, String providerJdbc,
              int reservationMinutes, String paymentMode, String paymentSecret,
              URI providerUrl, URI publicUrl, String bindHost, int port, boolean trustProxy,
              int expireSeconds, String demoPassword) {

    public static Config load() throws IOException {
        Map<String, String> settings = new HashMap<>();
        if (Files.isRegularFile(Path.of(".env"))) {
            for (String line : Files.readAllLines(Path.of(".env"))) {
                line = line.strip();
                int equals = line.indexOf('=');
                if (line.startsWith("#") || equals < 1) {
                    continue;
                }
                String key = line.substring(0, equals).strip().replaceFirst("^export\\s+", "");
                String value = line.substring(equals + 1).strip();
                if (value.length() >= 2 && (value.startsWith("\"") && value.endsWith("\"")
                        || value.startsWith("'") && value.endsWith("'"))) {
                    value = value.substring(1, value.length() - 1);
                } else {
                    value = value.replaceFirst("\\s+#.*$", "");
                }
                settings.put(key, value);
            }
        }
        settings.putAll(System.getenv());
        return from(settings);
    }

    public static Config from(Map<String, String> values) {
        String environment = values.getOrDefault("APP_ENV", "development");
        String mode = values.getOrDefault("PAYMENT_MODE", "disabled");
        if (!Set.of("development", "demo", "production").contains(environment)
                || !Set.of("disabled", "demo").contains(mode)) {
            throw new IllegalArgumentException("APP_ENV o PAYMENT_MODE no es válido.");
        }
        String jdbc = connection(values, "SQL_JDBC_URL", "SQL_CONNECTION_STRING");
        String providerJdbc = connection(values, "DEMO_PROVIDER_SQL_JDBC_URL", "DEMO_PROVIDER_SQL_CONNECTION_STRING");
        return new Config(environment, values.getOrDefault("SECRET_KEY", ""), jdbc,
                providerJdbc.isEmpty() ? jdbc : providerJdbc,
                Integer.parseInt(values.getOrDefault("RESERVATION_MINUTES", "10")), mode,
                values.getOrDefault("PAYMENT_WEBHOOK_SECRET", ""),
                address(values.getOrDefault("DEMO_PROVIDER_URL", "http://127.0.0.1:5011")),
                address(values.getOrDefault("APP_PUBLIC_URL", "http://127.0.0.1:5000")),
                values.getOrDefault("BIND_HOST", "127.0.0.1"),
                Integer.parseInt(values.getOrDefault("PORT", "5000")),
                "1".equals(values.get("TRUST_PROXY")),
                Integer.parseInt(values.getOrDefault("EXPIRE_EVERY_SECONDS", "30")),
                values.getOrDefault("DEMO_PASSWORD", ""));
    }

    public boolean demo() {
        return environment.equals("demo");
    }

    public boolean production() {
        return environment.equals("production");
    }

    public boolean payments() {
        return paymentMode.equals("demo");
    }

    public int providerPort() {
        return providerUrl.getPort() < 0 ? 5011 : providerUrl.getPort();
    }

    public void validatePortal() {
        if (secret.length() < 32) {
            throw new IllegalArgumentException("Configura SECRET_KEY con al menos 32 caracteres.");
        }
        if (jdbc.isEmpty()) {
            throw new IllegalArgumentException("Configura SQL_JDBC_URL para conectar con SQL Server.");
        }
        if (reservationMinutes < 1 || reservationMinutes > 180 || expireSeconds < 1) {
            throw new IllegalArgumentException("RESERVATION_MINUTES debe estar entre 1 y 180 y EXPIRE_EVERY_SECONDS debe ser positivo.");
        }
        if (production() && (payments() || !publicUrl.getScheme().equals("https"))) {
            throw new IllegalArgumentException("Producción requiere HTTPS y PAYMENT_MODE=disabled.");
        }
        if (payments()) {
            validateProvider();
        }
    }

    public void validateProvider() {
        if (production() || !payments() || paymentSecret.length() < 32 || providerJdbc.isEmpty()) {
            throw new IllegalArgumentException("Configura la pasarela de demostración con SQL Server y una clave de al menos 32 caracteres.");
        }
        if (!providerUrl.getScheme().equals("http") || !Set.of("127.0.0.1", "localhost").contains(providerUrl.getHost())) {
            throw new IllegalArgumentException("La pasarela universitaria debe ejecutarse en loopback.");
        }
    }

    private static URI address(String value) {
        URI uri = URI.create(value.replaceFirst("/+$", ""));
        if (uri.getHost() == null || !Set.of("http", "https").contains(uri.getScheme())
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("Configura una dirección HTTP o HTTPS válida.");
        }
        return uri;
    }

    private static String connection(Map<String, String> values, String key, String legacy) {
        String explicit = values.getOrDefault(key, "");
        if (!explicit.isBlank()) {
            if (!explicit.startsWith("jdbc:sqlserver://")) {
                throw new IllegalArgumentException(key + " debe ser una URL JDBC de SQL Server.");
            }
            return explicit;
        }
        return jdbcFromOdbc(values.getOrDefault(legacy, ""));
    }

    public static String jdbcFromOdbc(String connection) {
        if (connection.isBlank() || connection.startsWith("jdbc:sqlserver://")) {
            return connection;
        }
        Map<String, String> parts = new HashMap<>();
        var matcher = Pattern.compile("(?:^|;)\\s*([^=;]+)=((?:\\{(?:[^}]|}})*})|[^;]*)").matcher(connection);
        while (matcher.find()) {
            String value = matcher.group(2).strip();
            if (value.startsWith("{") && value.endsWith("}")) {
                value = value.substring(1, value.length() - 1).replace("}}", "}");
            }
            parts.put(matcher.group(1).strip().toLowerCase(Locale.ROOT), value);
        }
        String server = parts.getOrDefault("server", "localhost").replaceFirst("(?i)^(tcp:|lpc:|np:)", "");
        if (server.equals(".") || server.equals("(local)")) {
            server = "localhost";
        } else if (server.startsWith(".\\") || server.startsWith("(local)\\")) {
            server = "localhost" + server.substring(server.indexOf('\\'));
        }
        if (server.isEmpty() || server.chars().anyMatch(ch ->
                !Character.isLetterOrDigit(ch) && "._:,[]\\-".indexOf(ch) < 0)) {
            throw new IllegalArgumentException("El servidor de SQL_CONNECTION_STRING no es válido para JDBC.");
        }
        StringBuilder url = new StringBuilder("jdbc:sqlserver://").append(server.replace(',', ':'));
        property(url, "databaseName", parts.getOrDefault("database", parts.getOrDefault("initial catalog", "")));
        property(url, "encrypt", Boolean.toString(!parts.getOrDefault("encrypt", "yes").matches("(?i)no|false|optional")));
        property(url, "trustServerCertificate", Boolean.toString(yes(parts.get("trustservercertificate"))));
        if (yes(parts.get("trusted_connection")) || yes(parts.get("integrated security"))) {
            property(url, "integratedSecurity", "true");
        } else {
            property(url, "user", parts.getOrDefault("uid", parts.getOrDefault("user", "")));
            property(url, "password", parts.getOrDefault("pwd", parts.getOrDefault("password", "")));
        }
        return url.toString();
    }

    private static boolean yes(String value) {
        return value != null && value.matches("(?i)yes|true|sspi|1");
    }

    private static void property(StringBuilder url, String key, String value) {
        if (!value.isEmpty()) {
            url.append(';').append(key).append("={").append(value.replace("}", "}}")).append('}');
        }
    }
}
