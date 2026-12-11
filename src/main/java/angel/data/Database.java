package angel.data;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

public final class Database implements AutoCloseable {
    @FunctionalInterface
    public interface Work<T> {
        T run(Connection connection) throws SQLException;
    }

    public static final class Failure extends RuntimeException {
        Failure(SQLException cause) {
            super(cause);
        }

        public boolean hasCode(int... numbers) {
            for (SQLException error = (SQLException) getCause(); error != null; error = error.getNextException()) {
                for (int number : numbers) {
                    if (error.getErrorCode() == number) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    public static final class Row extends LinkedHashMap<String, Object> {
        public String text(String key) {
            return Objects.toString(get(key), null);
        }

        public int number(String key) {
            return ((Number) get(key)).intValue();
        }

        public long id(String key) {
            return ((Number) get(key)).longValue();
        }

        public boolean yes(String key) {
            Object value = get(key);
            return Boolean.TRUE.equals(value) || value instanceof Number n && n.intValue() != 0;
        }

        public boolean is(String key, String expected) {
            return expected.equals(get(key));
        }

        public LocalDateTime time(String key) {
            return (LocalDateTime) get(key);
        }

        public java.math.BigDecimal money(String key) {
            return (java.math.BigDecimal) get(key);
        }
    }

    private static final String SESSION_OPTIONS = """
            SET NOCOUNT ON;
            SET XACT_ABORT ON;
            SET ANSI_NULLS ON;
            SET ANSI_PADDING ON;
            SET ANSI_WARNINGS ON;
            SET ARITHABORT ON;
            SET CONCAT_NULL_YIELDS_NULL ON;
            SET QUOTED_IDENTIFIER ON;
            SET NUMERIC_ROUNDABORT OFF;
            """;
    private static final List<String> MIGRATIONS = List.of("001_schema.sql", "002_roles.sql", "003_staff_sessions.sql");
    private final HikariDataSource pool;

    public Database(String jdbc) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(jdbc);
        config.addDataSourceProperty("loginTimeout", "5");
        config.setInitializationFailTimeout(-1);
        config.setConnectionTimeout(6000);
        config.setMinimumIdle(0);
        config.setMaximumPoolSize(12);
        config.setConnectionInitSql(SESSION_OPTIONS);
        pool = new HikariDataSource(config);
    }

    public <T> T read(Work<T> operation) {
        try (Connection connection = pool.getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = operation.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException error) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    error.addSuppressed(rollbackError);
                }
                throw error;
            }
        } catch (SQLException error) {
            throw new Failure(error);
        }
    }

    public <T> T perform(Work<T> operation) {
        for (int attempt = 1; ; attempt++) {
            try {
                return read(operation);
            } catch (Failure error) {
                if (attempt == 3 || !error.hasCode(1205)) {
                    throw error;
                }
                try {
                    Thread.sleep(40L * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw error;
                }
            }
        }
    }

    public <T> T autoCommit(Work<T> operation) {
        try (Connection connection = pool.getConnection()) {
            return operation.run(connection);
        } catch (SQLException error) {
            throw new Failure(error);
        }
    }

    public void migrate() {
        perform(connection -> {
            lockTransaction(connection, "AngelDivinoSchema");
            execute(connection, """
                    IF OBJECT_ID(N'dbo.Migracion','U') IS NULL
                        CREATE TABLE dbo.Migracion(
                            archivo nvarchar(128) PRIMARY KEY,
                            aplicado datetime2 NOT NULL DEFAULT SYSUTCDATETIME()
                        );
                    """);
            for (String script : MIGRATIONS) {
                if (one(connection, "SELECT archivo FROM dbo.Migracion WHERE archivo=?", script) == null) {
                    execute(connection, resource("/sql/" + script));
                    execute(connection, "INSERT dbo.Migracion(archivo) VALUES (?)", script);
                }
            }
            return null;
        });
    }

    public static void lockTransaction(Connection c, String resource) throws SQLException {
        // SQL Server starts the JDBC implicit transaction when a table is accessed.
        one(c, "SELECT TOP(1) object_id FROM sys.objects");
        execute(c, """
                DECLARE @result int, @resource nvarchar(255)=?;
                EXEC @result=sp_getapplock @Resource=@resource, @LockMode='Exclusive',
                    @LockOwner='Transaction', @LockTimeout=5000;
                IF @result<0 THROW 50010, 'No se pudo obtener el bloqueo de la operación.', 1;
                """, resource);
    }

    public static String resource(String path) {
        try (InputStream stream = Database.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("No se encontró el recurso " + path);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new IllegalStateException("No se pudo leer " + path, error);
        }
    }

    public static List<Row> rows(Connection connection, String query, Object... args) throws SQLException {
        return query(connection, query, false, args);
    }

    public static Row one(Connection connection, String query, Object... args) throws SQLException {
        List<Row> rows = query(connection, query, true, args);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private static List<Row> query(Connection connection, String query, boolean first, Object... args) throws SQLException {
        try (PreparedStatement statement = prepare(connection, query, 15, args)) {
            boolean resultAvailable = statement.execute();
            while (!resultAvailable && statement.getUpdateCount() != -1) {
                resultAvailable = statement.getMoreResults();
            }
            List<Row> rows = new ArrayList<>();
            if (!resultAvailable) {
                return rows;
            }
            try (ResultSet results = statement.getResultSet()) {
                ResultSetMetaData meta = results.getMetaData();
                while (results.next()) {
                    Row row = new Row();
                    for (int i = 1; i <= meta.getColumnCount(); i++) {
                        Object value;
                        if (meta.getColumnType(i) == Types.TIMESTAMP) {
                            Timestamp timestamp = results.getTimestamp(i, Calendar.getInstance(TimeZone.getTimeZone("UTC")));
                            value = timestamp == null ? null : LocalDateTime.ofInstant(timestamp.toInstant(), ZoneOffset.UTC);
                        } else {
                            value = results.getObject(i);
                        }
                        row.put(meta.getColumnLabel(i), value);
                    }
                    rows.add(row);
                    if (first) {
                        break;
                    }
                }
            }
            return rows;
        }
    }

    public static void execute(Connection connection, String sql, Object... args) throws SQLException {
        executeTimed(connection, 15, sql, args);
    }

    public static void executeTimed(Connection connection, int seconds, String sql, Object... args) throws SQLException {
        try (PreparedStatement statement = prepare(connection, sql, seconds, args)) {
            boolean result = statement.execute();
            while (result || statement.getUpdateCount() != -1) {
                result = statement.getMoreResults(Statement.CLOSE_CURRENT_RESULT);
            }
        }
    }

    private static PreparedStatement prepare(Connection connection, String sql, int seconds, Object... args) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            statement.setQueryTimeout(seconds);
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        } catch (SQLException | RuntimeException error) {
            statement.close();
            throw error;
        }
    }

    @Override
    public void close() {
        pool.close();
    }
}
