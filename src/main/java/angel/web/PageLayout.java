package angel.web;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static angel.data.Database.Row;
import static angel.domain.Domain.*;

class PageLayout extends ViewSupport {
    PageLayout(Http.Request request, boolean demoMode) {
        super(request, demoMode);
    }

    final String frame(String title, String content, String endpoint) {
        StringBuilder html = new StringBuilder();
        html.append("""
            <!doctype html>
            <html lang="es-PE">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <meta name="theme-color" content="#0b2b3a">
              <link rel="icon" type="image/png" href="\
            """);
        html.append(escape(url("static", "filename", "img/brand.png")));
        html.append("""
            ">
              <title>\
            """);
        html.append(escape(title));
        html.append("""
            </title>
              <link rel="stylesheet" href="\
            """);
        html.append(escape(url("static", "filename", "styles.css")));
        html.append("""
            ">
              <script src="\
            """);
        html.append(escape(url("static", "filename", "app.js")));
        html.append("""
            " defer></script>
            </head>
            <body class="\
            """);
        if (truth(request.internal)) {
            html.append("internal");
        }
        html.append("""
            ">
              <a class="skip" href="#contenido">Ir al contenido</a>
              <header class="header">
                <div class="shell header-inner">
                  <a class="brand" href="\
            """);
        html.append(escape((truth(request.internal) && truth(request.user) ? url("staff.home") : (truth(demoRole) ? "/" : url("portal.home")))));
        html.append("""
            ">
                    <span class="brand-icon" aria-hidden="true"><i></i></span>
                    <span>Ángel Divino <small>BUS S.A.C.</small></span>
                  </a>
            \s\s\s\s\s\s\
            """);
        if (truth(request.internal) && truth(request.user)) {
            html.append("""
                
                        <nav aria-label="Panel del personal">
                \s\s\s\s\s\s\s\s\s\s\
                """);
            if (can("reportes")) {
                html.append("<a href=\"");
                html.append(escape(url("staff.reports_view")));
                html.append("\">Reportes</a>");
            }
            html.append("""
                
                \s\s\s\s\s\s\s\s\s\s\
                """);
            if (can("programacion")) {
                html.append("<a href=\"");
                html.append(escape(url("staff.schedule")));
                html.append("\">Programación</a><a href=\"");
                html.append(escape(url("staff.catalogs")));
                html.append("\">Catálogos</a>");
            }
            html.append("""
                
                \s\s\s\s\s\s\s\s\s\s\
                """);
            if (can("usuarios")) {
                html.append("<a href=\"");
                html.append(escape(url("staff.users_view")));
                html.append("\">Usuarios</a>");
            }
            html.append("""
                
                \s\s\s\s\s\s\s\s\s\s\
                """);
            if ((can("agencia") || can("caja"))) {
                html.append("<a href=\"");
                html.append(escape(url("staff.reservation_list")));
                html.append("\">");
                html.append(escape((can("caja") ? "Caja" : "Reservas")));
                html.append("</a>");
            }
            html.append("""
                
                \s\s\s\s\s\s\s\s\s\s\
                """);
            if (can("agencia")) {
                html.append("<a href=\"");
                html.append(escape(url("portal.search", "agencia", 1)));
                html.append("\">Nueva reserva</a>");
            }
            html.append("""
                
                        </nav>
                        <form class="header-action" action="\
                """);
            html.append(escape(url("access.logout")));
            html.append("""
                " method="post">
                          <input type="hidden" name="_csrf" value="\
                """);
            html.append(escape(csrfToken()));
            html.append("""
                ">
                          <button class="btn compact ghost" type="submit">Cerrar sesión</button>
                        </form>
                \s\s\s\s\s\s\
                """);
        } else {
            html.append("""
                
                        <nav aria-label="Navegación principal">
                          <a href="\
                """);
            html.append(escape((truth(demoRole) ? "/" : url("portal.home"))));
            html.append("#buscar\" ");
            if (Objects.equals(endpoint, "portal.home")) {
                html.append("aria-current=\"page\"");
            }
            html.append("""
                >Viajes</a>
                          <a href="\
                """);
            html.append(escape((truth(demoRole) ? "/reservas/consulta" : url("portal.lookup"))));
            html.append("\" ");
            if (Objects.equals(endpoint, "portal.lookup")) {
                html.append("aria-current=\"page\"");
            }
            html.append("""
                >Mis reservas</a>
                        </nav>
                        <a class="btn compact ghost header-action" href="\
                """);
            html.append(escape((truth(request.user) ? url("staff.home") : url("access.login"))));
            html.append("""
                ">Acceso personal</a>
                \s\s\s\s\s\s\
                """);
        }
        html.append("""
            
                </div>
              </header>
            \s\s\
            """);
        var notices = notices();
        html.append("""
            
            \s\s\
            """);
        if (truth(notices)) {
            html.append("""
                
                  <div class="shell messages" aria-live="polite">
                \s\s\s\s\
                """);
            for (var entry : notices) {
                Object tone = entry.get(0);
                Object message = entry.get(1);
                html.append("<p class=\"notice ");
                html.append(escape(tone));
                html.append("\">");
                html.append(escape(message));
                html.append("</p>");
            }
            html.append("""
                
                  </div>
                \s\s\
                """);
        }
        html.append("""
            
            \s\s\
            """);
        html.append("""
            
              <main id="contenido" tabindex="-1">\
            """);
        html.append(content);
        html.append("""
            </main>
              <footer class="footer">
                <div class="shell footer-inner">
                  <span>Ángel Divino Bus S.A.C. <span class="muted">· Transporte interprovincial</span></span>
            \s\s\s\s\s\s\
            """);
        if (demoMode && truth(request.user)) {
            html.append("""
                
                        <div class="actions">
                \s\s\s\s\s\s\s\s\s\s\
                """);
            if (!Objects.equals(demoRole, "AGENTE")) {
                html.append("<a href=\"/demo/agente/personal/acceso\" target=\"_blank\" rel=\"noopener\">Abrir agente</a>");
            }
            html.append("""
                
                \s\s\s\s\s\s\s\s\s\s\
                """);
            if (!Objects.equals(demoRole, "CAJA")) {
                html.append("<a href=\"/demo/caja/personal/acceso\" target=\"_blank\" rel=\"noopener\">Abrir caja</a>");
            }
            html.append("""
                
                        </div>
                \s\s\s\s\s\s\
                """);
        }
        html.append("""
            
                  <a href="\
            """);
        html.append(escape((truth(demoRole) ? "/" : url("portal.home"))));
        html.append("""
            ">Portal de viajes</a>
                </div>
              </footer>
            </body>
            </html>\
            """);
        return html.toString();
    }

    final String csrf() {
        StringBuilder html = new StringBuilder();
        html.append("<input type=\"hidden\" name=\"_csrf\" value=\"");
        html.append(escape(csrfToken()));
        html.append("\">");
        return html.toString();
    }

    final String notice(String error) {
        StringBuilder html = new StringBuilder();
        if (truth(error)) {
            html.append("<div class=\"notice error\" role=\"alert\">");
            html.append(escape(error));
            html.append("</div>");
        }
        return html.toString();
    }

    final String badge(Object value, String kind) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            \s\s\
            """);
        var labels = Objects.equals(kind, "reserva") ? RESERVATION_LABELS : PAYMENT_LABELS;
        html.append("""
            
            \s\s\
            """);
        if (truth(value)) {
            html.append("<span class=\"status ");
            html.append(escape(lower(value)));
            html.append("\">");
            html.append(escape(labels.getOrDefault(string(value), capitalize(value))));
            html.append("</span>");
        } else {
            html.append("<span class=\"muted\">Sin iniciar</span>");
        }
        html.append("""
            
            """);
        return html.toString();
    }

    final String empty(String title, String message) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
              <div class="empty"><span class="empty-mark" aria-hidden="true">⌕</span><h2>\
            """);
        html.append(escape(title));
        html.append("</h2><p>");
        html.append(escape(message));
        html.append("""
            </p></div>
            """);
        return html.toString();
    }

    final String paged(int page, boolean nextPage, String endpoint, String q, String estado) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            \s\s\
            """);
        if ((page > 1 || nextPage)) {
            html.append("""
                
                  <nav class="pagination" aria-label="Paginación de resultados">
                \s\s\s\s\
                """);
            if (page > 1) {
                html.append("<a class=\"btn compact ghost\" href=\"");
                html.append(escape(url(endpoint, "pagina", page - 1, "q", q, "estado", estado)));
                html.append("\">Anterior</a>");
            }
            html.append("""
                
                    <span>Página\s\
                """);
            html.append(escape(page));
            html.append("""
                </span>
                \s\s\s\s\
                """);
            if (nextPage) {
                html.append("<a class=\"btn compact ghost\" href=\"");
                html.append(escape(url(endpoint, "pagina", page + 1, "q", q, "estado", estado)));
                html.append("\">Siguiente</a>");
            }
            html.append("""
                
                  </nav>
                \s\s\
                """);
        }
        html.append("""
            
            """);
        return html.toString();
    }

    final String searchBar(List<Row> routes, LocalDate today, Map<String, ?> values, boolean agency) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <form class="search-form" method="get" action="\
            """);
        html.append(escape(url("portal.search")));
        html.append("""
            " data-search>
            \s\s\
            """);
        if (agency) {
            html.append("<input type=\"hidden\" name=\"agencia\" value=\"1\">");
        }
        html.append("""
            
              <label>Origen
                <select name="origen" required>
                  <option value="">Elige origen</option>
            \s\s\s\s\s\s\
            """);
        for (var origin : cities(routes, "origen")) {
            html.append("""
                
                        <option value="\
                """);
            html.append(escape(origin));
            html.append("\" ");
            if (Objects.equals(values.get("origen"), origin)) {
                html.append("selected");
            }
            html.append(">");
            html.append(escape(origin));
            html.append("""
                </option>
                \s\s\s\s\s\s\
                """);
        }
        html.append("""
            
                </select>
              </label>
              <label>Destino
                <select name="destino" required>
                  <option value="">Elige destino</option>
            \s\s\s\s\s\s\
            """);
        for (var destination : cities(routes, "destino")) {
            html.append("""
                
                        <option value="\
                """);
            html.append(escape(destination));
            html.append("\" ");
            if (Objects.equals(values.get("destino"), destination)) {
                html.append("selected");
            }
            html.append(">");
            html.append(escape(destination));
            html.append("""
                </option>
                \s\s\s\s\s\s\
                """);
        }
        html.append("""
            
                </select>
              </label>
              <label>Fecha de salida
                <input name="fecha" type="date" min="\
            """);
        html.append(escape(today.toString()));
        html.append("\" value=\"");
        html.append(escape(property(values, "fecha", today.toString())));
        html.append("""
            " required>
              </label>
              <button class="btn primary" type="submit" data-busy="Buscando…"><span class="search-icon" aria-hidden="true"></span>Buscar viajes</button>
            </form>
            """);
        return html.toString();
    }

    final String tripMeta(Row trip) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="trip-meta">
              <span>\
            """);
        html.append(escape(date(trip.get("fecha_salida"), "dd/MM/uuuu")));
        html.append("""
            </span>
              <span>\
            """);
        html.append(escape(date(trip.get("fecha_salida"), "HH:mm")));
        html.append("""
             h</span>
              <strong>\
            """);
        html.append(escape(pen(trip.get("tarifa"))));
        html.append("""
            </strong>
            </div>
            """);
        return html.toString();
    }
}
