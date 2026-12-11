package angel;

import angel.config.Config;
import angel.data.Database;
import angel.data.Sql;
import angel.operations.Backup;
import angel.operations.DemoData;
import angel.service.Accounts;
import angel.service.Reservations;
import angel.web.Portal;
import angel.web.Provider;

import com.sun.net.httpserver.HttpServer;

import java.io.Console;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import static angel.data.Database.*;
import static angel.domain.Domain.*;

public final class Main {
    private static final Logger LOG = Logger.getLogger(Main.class.getName());

    public static void main(String[] args) {
        try {
            run(List.of(args));
        } catch (Problem | IllegalArgumentException error) {
            System.err.println(error.getMessage());
            System.exit(1);
        } catch (Failure error) {
            LOG.log(Level.SEVERE, "Falló la operación de SQL Server.", error);
            System.exit(1);
        } catch (IOException error) {
            LOG.log(Level.SEVERE, "No se pudo iniciar o completar la operación.", error);
            System.exit(1);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }

    private static void run(List<String> args) throws IOException, InterruptedException {
        String command = args.isEmpty() ? "portal" : args.getFirst();
        if (command.equals("ayuda") || command.equals("--help")) {
            System.out.println("""
                    Ángel Divino Bus
                    portal | proveedor | demo [--actualizar-datos]
                    migrate | cargar-demo [--clave CLAVE] | crear-admin --usuario USUARIO
                    vencer-reservas | respaldar ARCHIVO | restaurar-prueba ARCHIVO BASE [--posicion N]
                    generar-clave
                    """);
            return;
        }
        if (command.equals("generar-clave")) {
            System.out.println(token(48));
            return;
        }
        Config config = Config.load();
        if (command.equals("proveedor")) {
            try (Database db = new Database(config.providerJdbc())) {
                serve(config, null, new Provider(config, db), null);
            }
            return;
        }
        if (config.jdbc().isEmpty()) {
            throw new IllegalArgumentException("Configura SQL_JDBC_URL para conectar con SQL Server.");
        }
        try (Database db = new Database(config.jdbc())) {
            switch (command) {
                case "portal" -> serve(config, new Portal(config, db), null, db);
                case "demo" -> demo(args, config, db);
                case "migrate" -> {
                    db.migrate();
                    System.out.println("Migraciones aplicadas.");
                }
                case "cargar-demo" -> DemoData.load(db, config, demoPassword(config, option(args, "--clave", "")));
                case "crear-admin" -> admin(db, option(args, "--usuario", ""), option(args, "--clave", ""));
                case "vencer-reservas" -> {
                    expire(db);
                    System.out.println("Vencimientos procesados.");
                }
                case "respaldar" -> {
                    int position = Backup.create(db, argument(args, 1, "Indica el archivo de respaldo."));
                    System.out.println("Copia creada y verificada por SQL Server. Posición " + position + ".");
                }
                case "restaurar-prueba" -> {
                    String file = argument(args, 1, "Indica el archivo de respaldo.");
                    String name = argument(args, 2, "Indica la base nueva de comprobación.");
                    long trips = Backup.restore(db, file, name, Integer.parseInt(option(args, "--posicion", "1")));
                    System.out.println("Restauración verificada en " + name + ". Viajes recuperados: " + trips + ".");
                }
                default -> throw new IllegalArgumentException("Comando desconocido. Ejecuta java -jar target/angel-divino.jar ayuda.");
            }
        }
    }

    private static void demo(List<String> args, Config config, Database db) throws IOException, InterruptedException {
        config.validatePortal();
        config.validateProvider();
        if (config.port() == config.providerPort()) {
            throw new IllegalArgumentException("El portal y la pasarela requieren puertos distintos.");
        }
        db.migrate();
        if (args.contains("--actualizar-datos")) {
            DemoData.load(db, config, demoPassword(config, ""));
        }
        try (Database providerDb = new Database(config.providerJdbc())) {
            serve(config, new Portal(config, db), new Provider(config, providerDb), db);
        }
    }

    private static void serve(Config config, Portal portal, Provider provider, Database db) throws IOException, InterruptedException {
        HttpServer web = portal == null ? null : portal.server();
        HttpServer payment;
        try {
            payment = provider == null ? null : provider.server();
        } catch (IOException | RuntimeException error) {
            if (web != null) {
                web.stop(0);
            }
            throw error;
        }
        ScheduledExecutorService jobs = Executors.newScheduledThreadPool(2);
        CountDownLatch stop = new CountDownLatch(1);
        Thread shutdown = new Thread(() -> {
            if (payment != null) {
                payment.stop(1);
            }
            if (web != null) {
                web.stop(1);
            }
            jobs.shutdownNow();
            stop.countDown();
        }, "angel-shutdown");
        Runtime.getRuntime().addShutdownHook(shutdown);
        try {
            if (payment != null) {
                payment.start();
                jobs.scheduleWithFixedDelay(() -> background(provider::processDeliveries), 3, 3, TimeUnit.SECONDS);
                System.out.println("Pasarela de prueba activa en " + config.providerUrl());
            }
            if (web != null) {
                web.start();
                jobs.scheduleWithFixedDelay(() -> background(() -> expire(db)), config.expireSeconds(),
                        config.expireSeconds(), TimeUnit.SECONDS);
                System.out.println("Portal " + config.publicUrl() + "/");
                System.out.println("Panel del personal " + config.publicUrl() + "/personal/acceso");
            }
            stop.await();
        } finally {
            if (stop.getCount() != 0) {
                shutdown.run();
            }
        }
    }

    private static void background(Runnable task) {
        try {
            task.run();
        } catch (RuntimeException error) {
            LOG.log(Level.WARNING, "No se pudo completar la tarea programada.", error);
        }
    }

    private static void expire(Database db) {
        db.perform(c -> {
            Reservations.expire(c);
            return null;
        });
    }

    private static void admin(Database db, String name, String password) {
        String username = Accounts.username(data("usuario", name));
        String keyed = Accounts.password(password.isEmpty() ? readPassword("Contraseña administrativa: ") : password);
        db.perform(c -> {
            if (one(c, Sql.Accounts.USER_BY_NAME, username) != null) {
                throw new Problem("La cuenta ya existe.");
            }
            Row role = one(c, "SELECT id_rol FROM dbo.Rol WHERE nombre='ADMIN'");
            if (role == null) {
                throw new Problem("Ejecuta migrate antes de crear la cuenta.");
            }
            int id = one(c, Sql.Accounts.INSERT_USER, username, role.number("id_rol"), "ACTIVO", keyed).number("id_usuario");
            Accounts.log(c, id, "Cuenta administrativa inicial creada");
            return null;
        });
        System.out.println("Cuenta administrativa creada.");
    }

    private static String demoPassword(Config config, String supplied) {
        if (config.production()) {
            throw new Problem("La carga de demostración requiere un entorno no productivo.");
        }
        if (!supplied.isEmpty()) {
            return supplied;
        }
        return config.demoPassword().isEmpty() ? readPassword("Contraseña de las cuentas demo: ") : config.demoPassword();
    }

    private static String readPassword(String prompt) {
        Console console = System.console();
        if (console == null) {
            throw new Problem("Abre una terminal interactiva para ingresar la contraseña.");
        }
        char[] password = console.readPassword("%s", prompt);
        char[] confirmation = console.readPassword("Confirma la contraseña: ");
        try {
            if (password == null || !Arrays.equals(password, confirmation)) {
                throw new Problem("Las contraseñas deben coincidir.");
            }
            return new String(password);
        } finally {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
            if (confirmation != null) {
                Arrays.fill(confirmation, '\0');
            }
        }
    }

    private static String option(List<String> args, String option, String fallback) {
        int index = args.indexOf(option);
        return index < 0 ? fallback : argument(args, index + 1, "Indica un valor para " + option + ".");
    }

    private static String argument(List<String> args, int index, String message) {
        if (index >= args.size() || args.get(index).startsWith("--")) {
            throw new IllegalArgumentException(message);
        }
        return args.get(index);
    }
}
