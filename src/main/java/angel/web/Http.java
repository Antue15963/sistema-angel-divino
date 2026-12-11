package angel.web;

import angel.data.Database;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static angel.domain.Domain.*;

final class Http {
    @FunctionalInterface
    interface Handler {
        void run(Request request) throws IOException;
    }

    record Route(String method, Pattern path, Handler handler) {}

    static final class Router {
        private final List<Route> routes = new ArrayList<>();

        void add(String method, String regex, Handler handler) {
            routes.add(new Route(method, Pattern.compile(regex), handler));
        }

        boolean serve(Request request) throws IOException {
            Set<String> allowed = new LinkedHashSet<>();
            for (Route route : routes) {
                Matcher match = route.path().matcher(request.path);
                if (!match.matches()) {
                    continue;
                }
                if (route.method().equals(request.method) || route.method().equals("GET") && request.method.equals("HEAD")) {
                    request.match = match;
                    route.handler().run(request);
                    return true;
                }
                allowed.add(route.method());
                if (route.method().equals("GET")) {
                    allowed.add("HEAD");
                }
            }
            if (!allowed.isEmpty()) {
                allowed.add("OPTIONS");
                request.exchange.getResponseHeaders().set("Allow", String.join(", ", allowed));
                if (request.method.equals("OPTIONS")) {
                    request.empty(204);
                    return true;
                }
                throw new Problem(405, "La operación solicitada no está disponible.");
            }
            return false;
        }
    }

    static final class Request {
        private final HttpExchange exchange;
        private final int limit;
        final String method;
        final String path;
        final String prefix;
        final String role;
        final boolean api;
        final Map<String, Object> query;
        private Matcher match;
        private byte[] body;
        private Map<String, Object> form;
        Session session;
        Database.Row user;
        boolean internal;
        boolean sent;

        Request(HttpExchange exchange, boolean demo, int limit) {
            this.exchange = exchange;
            this.limit = limit;
            method = exchange.getRequestMethod();
            String rawPath = exchange.getRequestURI().getPath();
            if (demo && (rawPath.equals("/demo/agente") || rawPath.startsWith("/demo/agente/"))) {
                prefix = "/demo/agente";
                role = "AGENTE";
            } else if (demo && (rawPath.equals("/demo/caja") || rawPath.startsWith("/demo/caja/"))) {
                prefix = "/demo/caja";
                role = "CAJA";
            } else {
                prefix = "";
                role = null;
            }
            path = rawPath.length() == prefix.length() ? "/" : rawPath.substring(prefix.length());
            api = path.startsWith("/api/");
            internal = path.startsWith("/personal") && !path.equals("/personal/acceso");
            query = parseForm(exchange.getRequestURI().getRawQuery());
        }

        String header(String name) {
            return Objects.toString(exchange.getRequestHeaders().getFirst(name), "");
        }

        List<String> headers(String name) {
            return exchange.getRequestHeaders().getOrDefault(name, List.of());
        }

        boolean safe() {
            return method.equals("GET") || method.equals("HEAD") || method.equals("OPTIONS");
        }

        boolean secure(boolean trustProxy) {
            return trustProxy && forwarded("X-Forwarded-Proto").equalsIgnoreCase("https");
        }

        String client(boolean trustProxy) {
            String forwarded = trustProxy ? forwarded("X-Forwarded-For") : "";
            return forwarded.isEmpty() ? exchange.getRemoteAddress().getAddress().getHostAddress() : forwarded;
        }

        private String forwarded(String header) {
            String value = header(header);
            return value.substring(value.lastIndexOf(',') + 1).strip();
        }

        String part(int index) {
            return match.group(index);
        }

        Integer partId(int index) {
            String raw = part(index);
            if (raw == null) {
                return null;
            }
            try {
                return Integer.parseInt(raw);
            } catch (NumberFormatException error) {
                throw new Problem(404, "La página solicitada no está disponible.");
            }
        }

        String query(String key) {
            return Objects.toString(query.get(key), "");
        }

        String query(String key, String defaultValue) {
            return Objects.toString(query.get(key), defaultValue);
        }

        byte[] body() throws IOException {
            if (body == null) {
                body = exchange.getRequestBody().readNBytes(limit + 1);
                if (body.length > limit) {
                    throw new Problem(413, "La solicitud supera el tamaño permitido.");
                }
            }
            return body;
        }

        Map<String, Object> form() throws IOException {
            if (form == null) {
                form = contentType().equals("application/x-www-form-urlencoded")
                        ? parseForm(new String(body(), StandardCharsets.UTF_8)) : Map.of();
            }
            return form;
        }

        Map<String, Object> payload() throws IOException {
            String type = contentType();
            return type.equals("application/json") || type.endsWith("+json")
                    ? Json.object(body(), "Envía un objeto JSON válido.") : form();
        }

        private String contentType() {
            return header("Content-Type").split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
        }

        boolean can(String permission) {
            return user != null && PERMISSIONS.getOrDefault(user.text("rol"), Set.of()).contains(permission);
        }

        void require(String... permissions) {
            if (user == null) {
                throw new Problem(401, "Inicia sesión para continuar.");
            }
            if (permissions.length != 0 && Arrays.stream(permissions).noneMatch(this::can)) {
                throw new Problem(403, "Tu perfil no tiene acceso a esta función.");
            }
        }

        Integer actor() {
            return user == null ? null : user.number("id_usuario");
        }

        void header(String name, String value) {
            exchange.getResponseHeaders().add(name, value);
        }

        void json(int status, Object data) throws IOException {
            send(status, "application/json; charset=utf-8", Json.write(data));
        }

        void html(int status, String html) throws IOException {
            send(status, "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8));
        }

        void redirect(String url, int status) throws IOException {
            header("Location", URI.create(url).toASCIIString());
            empty(status);
        }

        void download(String type, String filename, byte[] content) throws IOException {
            header("Content-Disposition", "attachment; filename=\"" + filename + "\"");
            send(200, type, content);
        }

        void empty(int status) throws IOException {
            send(status, null, null);
        }

        void send(int status, String type, byte[] data) throws IOException {
            if (session != null) {
                session.save(this);
            }
            if (type != null) {
                header("Content-Type", type);
            }
            boolean head = method.equals("HEAD");
            if (head && data != null) {
                header("Content-Length", Integer.toString(data.length));
            }
            sent = true;
            exchange.sendResponseHeaders(status, data == null || head ? -1 : data.length);
            if (data != null && !head) {
                exchange.getResponseBody().write(data);
            }
        }
    }

    static HttpServer server(String host, int port, com.sun.net.httpserver.HttpHandler handler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(host, port), 128);
        server.createContext("/", handler);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        return server;
    }

    static Map<String, Object> parseForm(String encoded) {
        Map<String, Object> form = new LinkedHashMap<>();
        if (encoded == null || encoded.isEmpty()) {
            return form;
        }
        try {
            for (String parameter : encoded.split("&")) {
                int split = parameter.indexOf('=');
                String key = split < 0 ? parameter : parameter.substring(0, split);
                String value = split < 0 ? "" : parameter.substring(split + 1);
                form.putIfAbsent(URLDecoder.decode(key, StandardCharsets.UTF_8), URLDecoder.decode(value, StandardCharsets.UTF_8));
            }
        } catch (IllegalArgumentException error) {
            throw new Problem(400, "La solicitud no es válida.");
        }
        return form;
    }

    static String params(Map<String, ?> fields) {
        StringJoiner items = new StringJoiner("&");
        fields.forEach((key, value) -> {
            if (value != null) {
                items.add(encode(key) + "=" + encode(value.toString()));
            }
        });
        return items.length() == 0 ? "" : "?" + items;
    }

    static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    static boolean staticFile(Request request) throws IOException {
        if (!request.safe()) {
            return false;
        }
        String type = switch (request.path) {
            case "/static/styles.css" -> "text/css; charset=utf-8";
            case "/static/app.js" -> "text/javascript; charset=utf-8";
            case "/static/img/brand.png" -> "image/png";
            case "/static/img/bus-andes.webp" -> "image/webp";
            default -> null;
        };
        if (type == null) {
            return false;
        }
        try (InputStream file = Http.class.getResourceAsStream(request.path)) {
            if (file == null) {
                return false;
            }
            request.header("Cache-Control", "public, max-age=3600");
            request.send(200, type, file.readAllBytes());
            return true;
        }
    }
}
