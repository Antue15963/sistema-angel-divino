package angel.browser;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.AriaRole;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

import static angel.domain.Domain.*;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class BrowserFlowTest {
    private final String base = System.getenv("ANGEL_BROWSER_URL");
    private final String password = System.getenv().getOrDefault("ANGEL_BROWSER_PASSWORD", "AngelDemo-2026!");
    private final Path artifacts = Path.of(System.getenv().getOrDefault("ANGEL_BROWSER_ARTIFACTS", "target/browser"));
    private final String date = today().plusDays(1).toString();

    private record Booking(String code, String document) {}
    private record Route(String origin, String destination, String plate) {}

    @Test
    void preservesPassengerAndStaffWorkflowsInChrome() throws IOException {
        assumeTrue(base != null && !base.isBlank(), "Configura ANGEL_BROWSER_URL para probar el portal de demostración.");
        Files.createDirectories(artifacts);
        String chrome = System.getenv("ANGEL_BROWSER_PATH");
        Playwright.CreateOptions playwrightOptions = new Playwright.CreateOptions();
        BrowserType.LaunchOptions launch = new BrowserType.LaunchOptions();
        if (chrome != null && !chrome.isBlank()) {
            playwrightOptions.setEnv(Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1"));
            launch.setExecutablePath(Path.of(chrome));
        }
        try (Playwright playwright = Playwright.create(playwrightOptions);
             Browser browser = playwright.chromium().launch(launch)) {
            List<String> errors = new CopyOnWriteArrayList<>();
            for (int width : List.of(390, 768, 1440)) {
                try (BrowserContext viewport = browser.newContext(new Browser.NewContextOptions().setViewportSize(width, 1000))) {
                    Page page = page(viewport, errors);
                    page.navigate(base);
                    assertThat(role(page, AriaRole.HEADING, "Tu próximo viaje empieza aquí.")).isVisible();
                    assertEquals(true, page.evaluate("document.documentElement.scrollWidth <= window.innerWidth"));
                    screenshot(page, "portal-" + width + ".png");
                }
            }
            try (BrowserContext visitor = browser.newContext(new Browser.NewContextOptions().setViewportSize(1440, 1024));
                 BrowserContext internal = browser.newContext();
                 BrowserContext outsider = browser.newContext(); BrowserContext editor = browser.newContext()) {
                Page web = page(visitor, errors);
                Booking sale = book(web, null, false);
                role(web, AriaRole.BUTTON, "Continuar al pago").click();
                assertThat(role(web, AriaRole.HEADING, "Pasarela de demostración")).isVisible();
                role(web, AriaRole.BUTTON, "Aprobar pago de prueba").click();
                role(web, AriaRole.LINK, "Volver a mi reserva").click();
                assertThat(web.getByText("Confirmada", new Page.GetByTextOptions().setExact(true))).isVisible();
                role(web, AriaRole.BUTTON, "Emitir pasaje").click();
                assertThat(role(web, AriaRole.HEADING, "Tu pasaje digital")).isVisible();
                checkPdf(download(web, "Descargar PDF", "pasaje.pdf"));
                screenshot(web, "pasaje.png");

                Page lookup = page(outsider, errors);
                lookup.navigate(base + "/reservas/consulta");
                lookup.locator("[name=codigo]").fill(sale.code());
                lookup.locator("[name=documento]").fill(sale.document());
                role(lookup, AriaRole.BUTTON, "Buscar reserva").click();
                assertThat(role(lookup, AriaRole.LINK, "Ver pasaje")).isVisible();

                book(web, null, false);
                role(web, AriaRole.BUTTON, "Continuar al pago").click();
                role(web, AriaRole.BUTTON, "Rechazar pago de prueba").click();
                role(web, AriaRole.LINK, "Volver a mi reserva").click();
                assertThat(web.getByText("Cancelada", new Page.GetByTextOptions().setExact(true))).isVisible();

                Page staff = page(editor, errors);
                Route route = program(staff);
                Page reporter = page(internal, errors);
                login(reporter, "reportes.demo", "");
                reporter.locator("[name=id_ruta]").selectOption(new com.microsoft.playwright.options.SelectOption()
                        .setLabel(route.origin() + " a " + route.destination()));
                role(reporter, AriaRole.BUTTON, "Ver reporte").click();
                Locator saleRow = reporter.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(route.origin()));
                assertThat(saleRow.getByText("0/9", new Locator.GetByTextOptions().setExact(true))).isVisible();

                Page agent = reporter.waitForPopup(() -> role(reporter, AriaRole.LINK, "Abrir agente").click());
                observe(agent, errors);
                loginHere(agent, "agente.demo");
                Page cashier = reporter.waitForPopup(() -> role(reporter, AriaRole.LINK, "Abrir caja").click());
                observe(cashier, errors);
                loginHere(cashier, "caja.demo");
                assertThat(role(cashier, AriaRole.HEADING, "Caja de agencia")).isVisible();

                Booking agency = book(agent, route, true);
                Locator listed = cashier.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(agency.code()));
                assertThat(listed).isVisible(new com.microsoft.playwright.assertions.LocatorAssertions.IsVisibleOptions().setTimeout(12000));
                listed.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Abrir")).click();
                cashier.locator("[name=referencia]").fill("QA-" + token(12));
                cashier.onceDialog(Dialog::accept);
                role(cashier, AriaRole.BUTTON, "Registrar cobro").click();
                assertThat(cashier.getByText("Confirmada", new Page.GetByTextOptions().setExact(true))).isVisible();
                assertThat(agent.getByText("Confirmada", new Page.GetByTextOptions().setExact(true))).isVisible();
                role(agent, AriaRole.BUTTON, "Emitir pasaje").click();
                assertThat(role(agent, AriaRole.HEADING, "Tu pasaje digital")).isVisible();
                assertThat(saleRow.getByText("1/9", new Locator.GetByTextOptions().setExact(true))).isVisible();
                assertThat(saleRow.getByText("S/ 68.50", new Locator.GetByTextOptions().setExact(true))).isVisible();
                checkPdf(download(reporter, "Exportar PDF", "reporte.pdf"));
                try (var workbook = WorkbookFactory.create(download(reporter, "Exportar Excel", "reporte.xlsx").toFile())) {
                    var row = workbook.getSheet("Salidas").getRow(1);
                    assertEquals(route.origin() + " – " + route.destination(), row.getCell(1).getStringCellValue());
                    assertEquals(9, row.getCell(3).getNumericCellValue());
                    assertEquals(1, row.getCell(6).getNumericCellValue());
                    assertEquals(68.5, row.getCell(7).getNumericCellValue());
                }
                screenshot(reporter, "reportes.png");
                role(cashier, AriaRole.BUTTON, "Cerrar sesión").click();
                assertThat(role(cashier, AriaRole.HEADING, "Acceso del personal")).isVisible();
                users(browser, errors);

                int lateTimeout = Integer.parseInt(System.getenv().getOrDefault("ANGEL_BROWSER_LATE_TIMEOUT_MS", "0"));
                if (lateTimeout > 0) {
                    book(web, null, false);
                    role(web, AriaRole.BUTTON, "Continuar al pago").click();
                    role(web, AriaRole.BUTTON, "Aprobar después del vencimiento").click();
                    assertThat(web.getByText("La aprobación se enviará después de vencer la reserva.")).isVisible();
                    role(web, AriaRole.LINK, "Volver a mi reserva").click();
                    assertThat(web.getByText("En conciliación", new Page.GetByTextOptions().setExact(true)))
                            .isVisible(new com.microsoft.playwright.assertions.LocatorAssertions.IsVisibleOptions().setTimeout(lateTimeout));
                    assertThat(web.getByText("Vencida", new Page.GetByTextOptions().setExact(true))).isVisible();
                    screenshot(web, "pago-tardio.png");
                }
            }
            assertTrue(errors.isEmpty(), errors.toString());
        }
    }

    private Route program(Page page) {
        String unique = UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        Route route = new Route("Lima Java " + unique, "Caraz Java " + unique, "JV-" + unique);
        login(page, "programacion.demo", "");
        role(page, AriaRole.LINK, "Catálogos").click();
        Locator routes = page.locator("#rutas");
        routes.locator("[name=origen]").fill(route.origin());
        routes.locator("[name=destino]").fill("Huaraz Java " + unique);
        routes.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Guardar ruta")).click();
        edit(routes, route.origin());
        routes.locator("[name=destino]").fill(route.destination());
        routes.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Guardar ruta")).click();

        Locator vehicles = page.locator("#vehiculos");
        vehicles.locator("[name=placa]").fill(route.plate());
        vehicles.locator("[name=capacidad]").fill("7");
        vehicles.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Guardar vehículo")).click();
        edit(vehicles, route.plate());
        vehicles.locator("[name=capacidad]").fill("9");
        vehicles.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Guardar vehículo")).click();

        role(page, AriaRole.LINK, "Programación").click();
        role(page, AriaRole.LINK, "Nuevo viaje").click();
        Locator form = page.locator("#editar");
        form.locator("[name=id_ruta]").selectOption(new com.microsoft.playwright.options.SelectOption()
                .setLabel(route.origin() + " a " + route.destination()));
        form.locator("[name=id_vehiculo]").selectOption(new com.microsoft.playwright.options.SelectOption()
                .setLabel(route.plate() + " · 9 asientos"));
        form.locator("[name=fecha_salida]").fill(date + "T11:30");
        form.locator("[name=tarifa]").fill("65.00");
        role(page, AriaRole.BUTTON, "Guardar viaje").click();
        filter(page, route.plate(), "Filtrar");
        Locator row = page.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(route.plate()));
        assertThat(row).containsText("S/ 65.00");
        row.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Modificar")).click();
        form.locator("[name=tarifa]").fill("68.50");
        role(page, AriaRole.BUTTON, "Guardar viaje").click();
        filter(page, route.plate(), "Filtrar");
        assertThat(row).containsText("S/ 68.50");
        screenshot(page, "programacion.png");
        return route;
    }

    private void users(Browser browser, List<String> errors) {
        try (BrowserContext adminContext = browser.newContext(); BrowserContext userContext = browser.newContext()) {
            Page admin = page(adminContext, errors);
            Page user = page(userContext, errors);
            String name = "browser." + UUID.randomUUID().toString().substring(0, 8);
            login(admin, "admin.demo", "");
            role(admin, AriaRole.LINK, "Usuarios").click();
            role(admin, AriaRole.LINK, "Nueva cuenta").click();
            Locator editor = admin.locator("#editar");
            editor.locator("[name=usuario]").fill(name);
            editor.locator("[name=clave]").fill(password);
            editor.locator("[name=id_rol]").selectOption(new com.microsoft.playwright.options.SelectOption().setLabel("Responsable de ventas"));
            role(admin, AriaRole.BUTTON, "Guardar cuenta").click();
            filter(admin, name, "Buscar");
            login(user, name, "");
            Locator row = admin.getByRole(AriaRole.ROW).filter(new Locator.FilterOptions().setHasText(name));
            row.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Editar cuenta")).click();
            editor.locator("[name=estado]").selectOption("BLOQUEADO");
            role(admin, AriaRole.BUTTON, "Guardar cuenta").click();
            assertThat(admin.getByText("Actualizó usuario " + name)).isVisible();
            user.reload();
            assertThat(role(user, AriaRole.HEADING, "Acceso del personal")).isVisible();
        }
    }

    private Booking book(Page page, Route route, boolean atAgency) {
        if (atAgency) {
            role(page, AriaRole.LINK, "Nueva reserva").first().click();
        } else {
            page.navigate(base);
        }
        page.locator("select[name=origen]").selectOption(route == null ? "Lima" : route.origin());
        page.locator("select[name=destino]").selectOption(route == null ? "Huaraz" : route.destination());
        page.locator("input[name=fecha]").fill(date);
        role(page, AriaRole.BUTTON, "Buscar viajes").click();
        role(page, AriaRole.LINK, "Ver asientos").first().click();
        if (route != null) {
            assertThat(page.locator(".seat")).hasCount(9);
        }
        page.locator(".seat:not(.occupied) span").first().click();
        assertThat(page.locator("input[name=asiento]:checked")).hasCount(1);
        assertThat(page.locator("[data-seat-label]")).not().hasText("Sin seleccionar");
        role(page, AriaRole.BUTTON, "Continuar reserva").click();
        assertThat(role(page, AriaRole.HEADING, "Datos del pasajero")).isVisible();
        String doc = "B" + UUID.randomUUID().toString().replace("-", "").substring(0, 13).toUpperCase(Locale.ROOT);
        Map.of("nombres", "Raquel", "apellidos", "Álvarez Prado", "documento", doc,
                "telefono", "999000367", "correo", "prueba@example.test")
                .forEach((name, value) -> page.locator("[name=" + name + "]").fill(value));
        role(page, AriaRole.BUTTON, "Registrar reserva").click();
        assertThat(page).hasURL(Pattern.compile("/reservas/RES-[A-F0-9]{20}$"));
        String path = URI.create(page.url()).getPath();
        return new Booking(path.substring(path.lastIndexOf('/') + 1), doc);
    }

    private void login(Page page, String user, String workspace) {
        page.navigate(base + workspace + "/personal/acceso");
        loginHere(page, user);
    }

    private void loginHere(Page page, String user) {
        page.locator("[name=usuario]").fill(user);
        page.locator("[name=clave]").fill(password);
        role(page, AriaRole.BUTTON, "Ingresar").click();
        assertThat(role(page, AriaRole.BUTTON, "Cerrar sesión")).isVisible();
    }

    private static void edit(Locator list, String match) {
        list.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText(match))
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Editar")).click();
    }

    private static void filter(Page page, String text, String button) {
        page.locator("input[name=q]").fill(text);
        role(page, AriaRole.BUTTON, button).click();
    }

    private static Locator role(Page page, AriaRole role, String name) {
        return page.getByRole(role, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    private static Page page(BrowserContext context, List<String> errors) {
        Page page = context.newPage();
        observe(page, errors);
        return page;
    }

    private static void observe(Page page, List<String> errors) {
        page.setDefaultTimeout(12000);
        page.onPageError(errors::add);
        page.onConsoleMessage(message -> {
            if (message.type().equals("error")) {
                errors.add(message.text());
            }
        });
    }

    private Path download(Page page, String label, String filename) {
        Path path = artifacts.resolve(filename);
        Download download = page.waitForDownload(() -> role(page, AriaRole.LINK, label).click());
        download.saveAs(path);
        return path;
    }

    private static void checkPdf(Path path) throws IOException {
        try (var file = Files.newInputStream(path)) {
            assertArrayEquals(new byte[]{'%', 'P', 'D', 'F', '-'}, file.readNBytes(5));
        }
    }

    private void screenshot(Page page, String filename) {
        page.screenshot(new Page.ScreenshotOptions().setPath(artifacts.resolve(filename)).setFullPage(true));
    }
}
