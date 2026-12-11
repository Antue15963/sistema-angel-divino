package angel.service;

import angel.data.Database;

import org.bouncycastle.crypto.generators.SCrypt;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.Semaphore;

import static angel.data.Database.*;
import static angel.domain.Domain.*;
import static angel.data.Sql.Accounts.*;

public final class Accounts {
    private static final String METHOD = "scrypt:32768:8:1";
    private static final String DUMMY_SALT = "AngelNoAccount00";
    private static final Semaphore HASH_SLOTS = new Semaphore(4);
    private final Database db;

    public Accounts(Database db) {
        this.db = db;
    }

    public static final class AttemptLimit {
        private record Attempts(long until, int count) {}

        private final int maximum;
        private final long interval;
        private final Map<String, Attempts> entries = new LinkedHashMap<>();

        public AttemptLimit(int maximum, long seconds) {
            this.maximum = maximum;
            this.interval = seconds * 1_000_000_000L;
        }

        public synchronized void check(String key) {
            long now = System.nanoTime();
            if (entries.size() >= 20000 && !entries.containsKey(key)) {
                entries.remove(entries.keySet().iterator().next());
            }
            Attempts previous = entries.get(key);
            if (previous == null || now - previous.until() >= 0) {
                previous = new Attempts(now + interval, 0);
            }
            if (previous.count() >= maximum) {
                throw new Problem(429, "Se alcanzó el límite de intentos. Vuelve a intentar más tarde.");
            }
            entries.put(key, new Attempts(previous.until(), previous.count() + 1));
        }

        public synchronized void clear(String key) {
            entries.remove(key);
        }
    }

    public static String username(Map<String, ?> data) {
        String username = field(data, "usuario", "Usuario", 50).toLowerCase(Locale.ROOT);
        if (!username.matches("[a-z0-9][a-z0-9._-]{2,49}")) {
            throw new Problem("La cuenta admite de 3 a 50 letras, números, puntos, guiones o guiones bajos.");
        }
        return username;
    }

    public static String password(Object value) {
        if (!(value instanceof String password) || password.codePointCount(0, password.length()) < 12
                || password.codePointCount(0, password.length()) > 128) {
            throw new Problem("La contraseña debe contener entre 12 y 128 caracteres.");
        }
        String salt = token(12);
        return METHOD + "$" + salt + "$" + hash(password, salt);
    }

    public static boolean passwordMatches(String stored, String candidate) {
        String[] parts = stored == null ? new String[0] : stored.split("\\$", -1);
        boolean supported = parts.length == 3 && METHOD.equals(parts[0]) && !parts[1].isEmpty();
        String computed = hash(candidate, supported ? parts[1] : DUMMY_SALT);
        return supported && equalSecret(parts[2], computed);
    }

    private static String hash(String password, String salt) {
        HASH_SLOTS.acquireUninterruptibly();
        try {
            return HexFormat.of().formatHex(SCrypt.generate(password.getBytes(StandardCharsets.UTF_8),
                    salt.getBytes(StandardCharsets.UTF_8), 32768, 8, 1, 64));
        } finally {
            HASH_SLOTS.release();
        }
    }

    public Row authenticate(Map<String, ?> data) {
        String username = field(data, "usuario", "Usuario", 50).toLowerCase(Locale.ROOT);
        Object supplied = data.get("clave");
        if (!(supplied instanceof String candidate) || candidate.codePointCount(0, candidate.length()) > 128) {
            throw new Problem(401, "Usuario o contraseña incorrectos.");
        }
        Row user = db.read(c -> one(c, USER_BY_NAME, username));
        boolean valid = passwordMatches(user == null ? null : user.text("clave_hash"), candidate);
        if (user == null || !valid || !user.is("estado", "ACTIVO")) {
            throw new Problem(401, "Usuario o contraseña incorrectos.");
        }
        return user;
    }

    public Row sessionUser(String token) {
        return db.read(c -> one(c, SESSION_USER, digest(token)));
    }

    public void openSession(Row user, String token) {
        db.perform(c -> {
            execute(c, PURGE_SESSIONS);
            execute(c, OPEN_SESSION, digest(token), user.number("id_usuario"), 30);
            log(c, user.number("id_usuario"), "Inicio de sesión");
            return null;
        });
    }

    public void closeSession(int user, String token) {
        db.perform(c -> {
            execute(c, CLOSE_SESSION, digest(token));
            log(c, user, "Cierre de sesión");
            return null;
        });
    }

    public int save(int actor, Map<String, ?> data, Integer id) {
        String username = username(data);
        int role = positiveId(data, "id_rol", "Rol");
        String status = choice(data, "estado", "Estado", "ACTIVO", "INACTIVO", "BLOQUEADO");
        Object candidate = data.containsKey("clave") ? data.get("clave") : "";
        String keyed = id == null || !"".equals(candidate) ? password(candidate) : null;
        try {
            return db.perform(c -> {
                Row roleRow = one(c, "SELECT nombre FROM dbo.Rol WHERE id_rol=?", role);
                if (roleRow == null) {
                    throw new Problem("El rol seleccionado no existe.");
                }
                if (id != null && id == actor && (!roleRow.is("nombre", "ADMIN") || !status.equals("ACTIVO"))) {
                    throw new Problem("La cuenta de tu sesión debe conservar el acceso administrativo.");
                }
                Row changed;
                if (id == null) {
                    changed = one(c, INSERT_USER, username, role, status, keyed);
                } else {
                    changed = keyed == null ? one(c, UPDATE_USER.formatted(""), username, role, status, id)
                            : one(c, UPDATE_USER.formatted(",clave_hash=?"), username, role, status, keyed, id);
                    if (changed == null) {
                        throw new Problem(404, "La cuenta no existe.");
                    }
                    execute(c, CLOSE_USER_SESSIONS, id);
                }
                log(c, actor, (id == null ? "Registró" : "Actualizó") + " usuario " + username);
                return changed.number("id_usuario");
            });
        } catch (Failure error) {
            throw Trips.conflict(error, "El nombre de usuario ya está registrado.");
        }
    }

    public static void log(Connection c, Integer actor, String action) throws SQLException {
        if (actor != null) {
            execute(c, LOG, actor, action);
        }
    }

    private static byte[] digest(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
