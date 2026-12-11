package angel.web;

import angel.config.Config;

import java.util.*;

import static angel.domain.Domain.*;

final class Session {
    private static final int LIFETIME = 1800;
    private final String secret;
    private final String name;
    private final String path;
    private final boolean secure;
    private final Map<String, Object> state;
    private boolean changed;

    Session(Http.Request request, Config config) {
        secret = config.secret();
        name = request.role == null ? "angel_session" : "angel_session_" + request.role.toLowerCase(Locale.ROOT);
        path = request.prefix.isEmpty() ? "/" : request.prefix;
        secure = config.production();
        byte[] body = null;
        for (String header : request.headers("Cookie")) {
            for (String cookie : header.split(";")) {
                String field = cookie.strip();
                if (field.startsWith(name + "=")) {
                    String value = field.substring(name.length() + 1);
                    if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                        value = value.substring(1, value.length() - 1);
                    }
                    body = Signed.tokenBody(secret, name, value, LIFETIME);
                }
            }
        }
        state = body == null ? new LinkedHashMap<>() : Json.object(body, "La sesión no es válida.");
    }

    String csrf() {
        if (!state.containsKey("csrf")) {
            state.put("csrf", token(32));
            changed = true;
        }
        return state.get("csrf").toString();
    }

    boolean accepts(String supplied) {
        Object expected = state.get("csrf");
        return expected instanceof String value && equalSecret(value, supplied);
    }

    String personal() {
        return (String) state.get("personal");
    }

    void login(String token) {
        clear();
        state.put("personal", token);
    }

    void clear() {
        state.clear();
        changed = true;
    }

    boolean verified(String code) {
        return grants().contains(code);
    }

    void grant(String code) {
        List<Object> grants = new ArrayList<>(grants());
        grants.remove(code);
        grants.add(code);
        state.put("reservas", grants.subList(Math.max(0, grants.size() - 8), grants.size()));
        changed = true;
    }

    private List<?> grants() {
        return state.get("reservas") instanceof List<?> values ? values : List.of();
    }

    void flash(String tone, String message) {
        state.put("notice", List.of(tone, message));
        changed = true;
    }

    List<?> takeNotice() {
        if (state.remove("notice") instanceof List<?> notice) {
            changed = true;
            return notice;
        }
        return List.of();
    }

    void save(Http.Request request) {
        if (!changed && state.isEmpty()) {
            return;
        }
        String flags = "; Path=" + path + "; HttpOnly; SameSite=Lax" + (secure ? "; Secure" : "");
        if (state.isEmpty()) {
            request.header("Set-Cookie", name + "=; Max-Age=0" + flags);
        } else {
            request.header("Set-Cookie", name + "=" + Signed.token(secret, name, Json.write(state))
                    + "; Max-Age=" + LIFETIME + flags);
        }
    }
}
