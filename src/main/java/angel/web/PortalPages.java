package angel.web;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static angel.data.Database.Row;

final class PortalPages extends PageLayout {
    PortalPages(Http.Request request, boolean demoMode) {
        super(request, demoMode);
    }

    String home(List<Row> routes, List<Row> recommended, LocalDate today) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <section class="hero">
              <div class="hero-photo"></div>
              <div class="shell hero-inner">
                <div class="hero-copy">
                  <div class="hero-label"><span></span> Viajes interprovinciales en Perú</div>
                  <h1>Tu próximo viaje<br>empieza aquí.</h1>
                  <p>Consulta horarios y tarifas, elige tu asiento y reserva tu pasaje en línea.</p>
                  <a class="hero-link" href="\
            """);
        html.append(escape(url("portal.lookup")));
        html.append("""
            ">Consultar una reserva</a>
                </div>
              </div>
            </section>
            <div class="shell home-content">
              <section class="card search-card" id="buscar" aria-label="Buscar viajes">
            \s\s\s\s\
            """);
        html.append(searchBar(routes, today, Map.of(), false));
        html.append("""
            
              </section>
              <section class="routes" id="rutas" aria-labelledby="rutas-title">
                <div class="section-head">
                  <div><h2 id="rutas-title">Próximas rutas</h2><p>Encuentra salidas programadas y consulta los asientos disponibles.</p></div>
                  <a href="\
            """);
        html.append(escape(url("portal.search")));
        html.append("""
            " class="text-link">Buscar por fecha</a>
                </div>
            \s\s\s\s\
            """);
        if (truth(recommended)) {
            html.append("""
                
                      <div class="route-grid">
                \s\s\s\s\s\s\s\s\
                """);
            for (var route : recommended) {
                html.append("""
                    
                            <a class="card route-card" href="\
                    """);
                html.append(escape(url("portal.search", "origen", route.get("origen"), "destino", route.get("destino"), "fecha", date(route.get("proxima"), "uuuu-MM-dd"))));
                html.append("""
                    ">
                              <span class="route-icon" aria-hidden="true"><i></i></span>
                              <small>\
                    """);
                html.append(escape(route.get("origen")));
                html.append("""
                    </small>
                              <strong>\
                    """);
                html.append(escape(route.get("destino")));
                html.append("""
                    </strong>
                              <span>Desde <b>\
                    """);
                html.append(escape(pen(route.get("tarifa"))));
                html.append("""
                    </b></span>
                            </a>
                    \s\s\s\s\s\s\s\s\
                    """);
            }
            html.append("""
                
                      </div>
                \s\s\s\s\
                """);
        } else {
            html.append("""
                
                \s\s\s\s\s\s\
                """);
            html.append(empty("Sin próximas salidas", "Consulta las opciones de búsqueda cuando se habiliten nuevas salidas."));
            html.append("""
                
                \s\s\s\s\
                """);
        }
        html.append("""
            
              </section>
            </div>
            """);
        return frame("Ángel Divino Bus | Reserva tu próximo viaje", html.toString(), "portal.home");
    }

    String login(String nextUrl, Object username, String error) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page centered">
              <div class="page-head"><div><h1>Acceso del personal</h1><p>Ingresa con la cuenta que te asignó la administración.</p></div></div>
            \s\s\
            """);
        if (truth(demoRole)) {
            html.append("<p class=\"notice\">Demostración · ");
            html.append(escape((Objects.equals(demoRole, "AGENTE") ? "Agente de ventas" : "Caja")));
            html.append("</p>");
        }
        html.append("""
            
            \s\s\
            """);
        html.append(notice(error));
        html.append("""
            
              <form class="card pad stack-form" method="post" action="\
            """);
        html.append(escape(url("access.login")));
        html.append("""
            ">
            \s\s\s\s\
            """);
        html.append(csrf());
        html.append("""
            
                <input type="hidden" name="siguiente" value="\
            """);
        html.append(escape(Objects.toString(nextUrl, "")));
        html.append("""
            ">
                <label>Usuario<input name="usuario" autocomplete="username" maxlength="50" value="\
            """);
        html.append(escape(Objects.toString(username, "")));
        html.append("""
            " required></label>
                <label>Contraseña<input type="password" name="clave" autocomplete="current-password" maxlength="128" required></label>
                <button type="submit" class="btn primary" data-busy="Ingresando…">Ingresar</button>
              </form>
            \s\s\
            """);
        if (demoMode && !truth(demoRole)) {
            html.append("""
                
                    <p class="muted space-top">Para probar una venta entre agente y caja, abre ambos accesos en pestañas separadas.</p>
                    <div class="actions space-top">
                      <a class="btn ghost" href="/demo/agente/personal/acceso" target="_blank" rel="noopener">Abrir agente</a>
                      <a class="btn ghost" href="/demo/caja/personal/acceso" target="_blank" rel="noopener">Abrir caja</a>
                    </div>
                \s\s\
                """);
        }
        html.append("""
            
            </div>
            """);
        return frame("Acceso del personal | Ángel Divino Bus", html.toString(), "");
    }

    String lookup(String code, String error) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page centered">
              <div class="page-head"><div><h1>Mis reservas</h1><p>Consulta el estado del asiento, el pago y el pasaje.</p></div></div>
            \s\s\
            """);
        html.append(notice(error));
        html.append("""
            
              <form class="card pad stack-form" method="post" action="\
            """);
        html.append(escape(url("portal.verify")));
        html.append("""
            ">
            \s\s\s\s\
            """);
        html.append(csrf());
        html.append("""
            
                <label>Código de reserva<input name="codigo" placeholder="RES-…" value="\
            """);
        html.append(escape(Objects.toString(code, "")));
        html.append("""
            " autocomplete="off" maxlength="24" required></label>
                <label>Documento del titular<input name="documento" autocomplete="off" minlength="5" maxlength="20" required></label>
                <button class="btn primary" type="submit" data-busy="Verificando…">Buscar reserva</button>
              </form>
            </div>
            """);
        return frame("Mis reservas | Ángel Divino Bus", html.toString(), "portal.lookup");
    }

    String search(List<Row> routes, List<Row> records, String error, boolean searched, Map<String, ?> values, LocalDate today, boolean agency) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page">
              <div class="page-head">
                <div><h1>\
            """);
        html.append(escape((agency ? "Nueva reserva en agencia" : "Encuentra tu próximo viaje")));
        html.append("""
            </h1><p>Busca una salida por trayecto y fecha.</p></div>
              </div>
              <section class="card search-card">\
            """);
        html.append(searchBar(routes, today, values, agency));
        html.append("""
            </section>
            \s\s\
            """);
        html.append(notice(error));
        html.append("""
            
            \s\s\
            """);
        if (searched && !truth(error)) {
            html.append("""
                
                    <div class="section-head result-heading"><h2>\
                """);
            html.append(escape(values.get("origen")));
            html.append(" <span class=\"muted\">a</span> ");
            html.append(escape(values.get("destino")));
            html.append("""
                </h2>
                    <span class="muted">\
                """);
            html.append(escape(records.size()));
            html.append(" ");
            html.append(escape((records.size() == 1 ? "salida" : "salidas")));
            html.append("""
                </span></div>
                \s\s\s\s\
                """);
            if (truth(records)) {
                html.append("""
                    
                        <div class="stack">
                    \s\s\s\s\s\s\
                    """);
                for (var trip : records) {
                    html.append("""
                        
                              <article class="card result-card">
                                <div class="time-chip"><strong>\
                        """);
                    html.append(escape(date(trip.get("fecha_salida"), "HH:mm")));
                    html.append("""
                        </strong><small>Salida</small></div>
                                <div class="result-main"><h3>\
                        """);
                    html.append(escape(trip.get("origen")));
                    html.append(" a ");
                    html.append(escape(trip.get("destino")));
                    html.append("</h3><p>");
                    html.append(escape(date(trip.get("fecha_salida"), "dd/MM/uuuu")));
                    html.append(" · ");
                    html.append(escape(trip.get("libres")));
                    html.append(" de ");
                    html.append(escape(trip.get("capacidad")));
                    html.append("""
                         asientos disponibles</p></div>
                                <div class="fare"><small>Por pasajero</small><strong>\
                        """);
                    html.append(escape(pen(trip.get("tarifa"))));
                    html.append("""
                        </strong></div>
                        \s\s\s\s\s\s\s\s\
                        """);
                    if (truth(trip.get("libres"))) {
                        html.append("""
                            
                                      <a class="btn primary" href="\
                            """);
                        html.append(escape(url("portal.seat_map", "trip_id", trip.get("id_viaje"), "agencia", (agency ? 1 : null))));
                        html.append("""
                            ">Ver asientos</a>
                            \s\s\s\s\s\s\s\s\
                            """);
                    } else {
                        html.append("<span class=\"status cancelada\">Viaje completo</span>");
                    }
                    html.append("""
                        
                              </article>
                        \s\s\s\s\s\s\
                        """);
                }
                html.append("""
                    
                        </div>
                    \s\s\s\s\
                    """);
            } else {
                html.append(empty("No encontramos salidas", "Prueba otra fecha o cambia el origen y el destino."));
            }
            html.append("""
                
                \s\s\
                """);
        }
        html.append("""
            
            </div>
            """);
        return frame("Consultar viajes | Ángel Divino Bus", html.toString(), "");
    }

    String seats(Row trip, List<Row> seats, boolean agency) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page narrow">
              <a class="back" href="\
            """);
        html.append(escape(url("portal.search", "origen", trip.get("origen"), "destino", trip.get("destino"), "fecha", date(trip.get("fecha_salida"), "uuuu-MM-dd"), "agencia", (agency ? 1 : null))));
        html.append("""
            ">Volver a los viajes</a>
              <div class="page-head"><div><h1>Selecciona tu asiento</h1><p>\
            """);
        html.append(escape(trip.get("origen")));
        html.append(" a ");
        html.append(escape(trip.get("destino")));
        html.append("</p></div>");
        html.append(tripMeta(trip));
        html.append("""
            </div>
              <form method="get" action="\
            """);
        html.append(escape(url("portal.new_booking", "trip_id", trip.get("id_viaje"))));
        html.append("""
            " class="split" data-seat-form>
            \s\s\s\s\
            """);
        if (agency) {
            html.append("<input type=\"hidden\" name=\"agencia\" value=\"1\">");
        }
        html.append("""
            
                <div class="card pad">
                  <div class="section-head"><h2>Mapa del bus</h2><span class="muted">\
            """);
        html.append(escape(seats.size()));
        html.append("""
             asientos</span></div>
                  <div class="seat-legend"><span><i></i> Libre</span><span><i class="occupied"></i> Ocupado</span><span><i class="selected"></i> Elegido</span></div>
                  <fieldset class="bus-map">
                    <legend class="sr-only">Mapa de asientos</legend>
                    <div class="bus-front">Frente del bus <span aria-hidden="true">◉</span></div>
                    <div class="seat-grid">
            \s\s\s\s\s\s\s\s\
            """);
        int seatIndex = 0;
        for (var seat : seats) {
            html.append("""
                
                \s\s\s\s\s\s\s\s\s\s\
                """);
            if (seatIndex % 4 == 2) {
                html.append("<span class=\"aisle\" aria-hidden=\"true\"></span>");
            }
            html.append("""
                
                          <label class="seat\s\
                """);
            if (truth(seat.get("ocupado"))) {
                html.append("occupied");
            }
            html.append("""
                ">
                            <input name="asiento" type="radio" value="\
                """);
            html.append(escape(seat.get("id_asiento")));
            html.append("\" aria-label=\"Asiento ");
            html.append(escape(seat.get("numero")));
            if (truth(seat.get("ocupado"))) {
                html.append(", ocupado");
            }
            html.append("\" data-number=\"");
            html.append(escape(format("%02d", seat.get("numero"))));
            html.append("\" ");
            if (truth(seat.get("ocupado"))) {
                html.append("disabled");
            } else {
                html.append("required");
            }
            html.append("""
                >
                            <span aria-hidden="true">\
                """);
            html.append(escape(format("%02d", seat.get("numero"))));
            html.append("""
                </span>
                          </label>
                \s\s\s\s\s\s\s\s\
                """);
            seatIndex++;
        }
        html.append("""
            
                    </div>
                  </fieldset>
                </div>
                <aside class="card pad summary">
                  <h2>Tu selección</h2>
                  <dl><div><dt>Trayecto</dt><dd>\
            """);
        html.append(escape(trip.get("origen")));
        html.append(" a ");
        html.append(escape(trip.get("destino")));
        html.append("""
            </dd></div>
                  <div><dt>Asiento</dt><dd data-seat-label aria-live="polite">Sin seleccionar</dd></div>
                  <div><dt>Tarifa por pasajero</dt><dd>\
            """);
        html.append(escape(pen(trip.get("tarifa"))));
        html.append("""
            </dd></div></dl>
                  <p class="hint">El asiento se aparta al registrar la reserva.</p>
            \s\s\s\s\s\s\
            """);
        if (seats.stream().anyMatch(s -> !s.yes("ocupado"))) {
            html.append("""
                
                        <button type="submit" class="btn primary full" data-busy="Verificando…">Continuar reserva</button>
                \s\s\s\s\s\s\
                """);
        } else {
            html.append("""
                
                        <p class="notice warning">Todos los asientos de esta salida están ocupados.</p>
                \s\s\s\s\s\s\
                """);
        }
        html.append("""
            
                </aside>
              </form>
            </div>
            """);
        return frame("Seleccionar asiento | Ángel Divino Bus", html.toString(), "");
    }

    String booking(Row trip, Row seat, boolean agency, Map<String, ?> values, String error) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page narrow">
              <a class="back" href="\
            """);
        html.append(escape(url("portal.seat_map", "trip_id", trip.get("id_viaje"), "agencia", (agency ? 1 : null))));
        html.append("""
            ">Cambiar asiento</a>
              <div class="page-head"><div><h1>Datos del pasajero</h1><p>Completa los datos de la persona que usará el asiento.</p></div></div>
            \s\s\
            """);
        html.append(notice(error));
        html.append("""
            
              <div class="split">
                <form class="card pad stack-form" method="post" action="\
            """);
        html.append(escape(url("portal.book")));
        html.append("""
            ">
            \s\s\s\s\s\s\
            """);
        html.append(csrf());
        html.append("""
            
                  <input type="hidden" name="id_viaje" value="\
            """);
        html.append(escape(trip.get("id_viaje")));
        html.append("""
            ">
                  <input type="hidden" name="id_asiento" value="\
            """);
        html.append(escape(seat.get("id_asiento")));
        html.append("""
            ">
                  <input type="hidden" name="canal" value="\
            """);
        html.append(escape((agency ? "AGENCIA" : "WEB")));
        html.append("""
            ">
                  <div class="fields two">
                    <label>Nombres<input name="nombres" autocomplete="given-name" maxlength="80" value="\
            """);
        html.append(escape(property(values, "nombres", "")));
        html.append("""
            " required></label>
                    <label>Apellidos<input name="apellidos" autocomplete="family-name" maxlength="80" value="\
            """);
        html.append(escape(property(values, "apellidos", "")));
        html.append("""
            " required></label>
                    <label>Documento<input name="documento" autocomplete="off" minlength="5" maxlength="20" value="\
            """);
        html.append(escape(property(values, "documento", "")));
        html.append("""
            " required></label>
                    <label>Teléfono<input name="telefono" type="tel" autocomplete="tel" minlength="7" maxlength="20" value="\
            """);
        html.append(escape(property(values, "telefono", "")));
        html.append("""
            " required></label>
                  </div>
                  <label>Correo electrónico <span class="muted">(opcional)</span><input name="correo" type="email" autocomplete="email" maxlength="120" value="\
            """);
        html.append(escape(property(values, "correo", "")));
        html.append("""
            "></label>
                  <button class="btn primary" type="submit" data-busy="Registrando…">Registrar reserva</button>
                </form>
                <aside class="card pad summary">
                  <h2>Resumen del viaje</h2>
                  <dl><div><dt>Trayecto</dt><dd>\
            """);
        html.append(escape(trip.get("origen")));
        html.append(" a ");
        html.append(escape(trip.get("destino")));
        html.append("""
            </dd></div>
                  <div><dt>Salida</dt><dd>\
            """);
        html.append(escape(date(trip.get("fecha_salida"), "dd/MM/uuuu · HH:mm")));
        html.append("""
            </dd></div>
                  <div><dt>Asiento</dt><dd>\
            """);
        html.append(escape(format("%02d", seat.get("numero"))));
        html.append("""
            </dd></div>
                  <div><dt>Tarifa</dt><dd>\
            """);
        html.append(escape(pen(trip.get("tarifa"))));
        html.append("""
            </dd></div></dl>
                </aside>
              </div>
            </div>
            """);
        return frame("Datos del pasajero | Ángel Divino Bus", html.toString(), "");
    }

    String reservation(Row record, boolean internal, String operation, boolean gateway) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page narrow">
              <a class="back" href="\
            """);
        html.append(escape((internal ? url("staff.reservation_list") : url("portal.lookup"))));
        html.append("\"> ");
        html.append(escape((internal ? "Volver a reservas" : "Consultar otra reserva")));
        html.append("""
            </a>
            \s\s\
            """);
        if (demoMode) {
            html.append("<p class=\"muted\" data-demo-feedback role=\"status\" hidden></p>");
        }
        html.append("""
            
              <div\
            """);
        if (demoMode) {
            html.append(" data-demo-live data-version=\"");
            html.append(escape(json(record.get("estado"), record.get("pago"), record.get("pasaje"), record.get("referencia"), record.get("vigente"))));
            html.append("\"");
        }
        html.append("""
            >
              <div class="page-head"><div><h1>\
            """);
        html.append(escape((internal && can("caja") ? "Cobro de reserva" : "Detalle de reserva")));
        html.append("</h1><p class=\"code\">");
        html.append(escape(record.get("codigo")));
        html.append("</p></div>");
        html.append(badge(record.get("estado"), "reserva"));
        html.append("""
            </div>
              <div class="split">
                <section class="card pad">
                  <h2>\
            """);
        html.append(escape(record.get("origen")));
        html.append(" a ");
        html.append(escape(record.get("destino")));
        html.append("""
            </h2>
                  <dl class="detail-grid">
                    <div><dt>Pasajero</dt><dd>\
            """);
        html.append(escape(record.get("nombres")));
        html.append(" ");
        html.append(escape(record.get("apellidos")));
        html.append("""
            </dd></div>
                    <div><dt>Salida</dt><dd>\
            """);
        html.append(escape(date(record.get("fecha_salida"), "dd/MM/uuuu · HH:mm")));
        html.append("""
            </dd></div>
                    <div><dt>Asiento</dt><dd>\
            """);
        html.append(escape(format("%02d", record.get("asiento"))));
        html.append("""
            </dd></div>
                    <div><dt>Canal</dt><dd>\
            """);
        html.append(escape((Objects.equals(record.get("canal"), "AGENCIA") ? "Agencia" : "Web")));
        html.append("""
            </dd></div>
                    <div><dt>Pago</dt><dd>\
            """);
        html.append(badge(record.get("pago"), "pago"));
        html.append("""
            </dd></div>
            \s\s\s\s\s\s\s\s\
            """);
        if (truth(record.get("referencia"))) {
            html.append("<div><dt>Referencia de pago</dt><dd class=\"code\">");
            html.append(escape(record.get("referencia")));
            html.append("</dd></div>");
        }
        html.append("""
            
                  </dl>
            \s\s\s\s\s\s\
            """);
        if (truth(record.get("vigente"))) {
            html.append("""
                
                        <p class="info">Reserva disponible hasta las <strong>\
                """);
            html.append(escape(date(record.get("vence_en"), "HH:mm:ss")));
            html.append("""
                </strong>, hora de Perú.</p>
                \s\s\s\s\s\s\
                """);
        }
        html.append("""
            
            \s\s\s\s\s\s\
            """);
        if (Objects.equals(record.get("pago"), "EN_CONCILIACION")) {
            html.append("<p class=\"notice warning\">El cobro está pendiente de revisión administrativa. Consulta el estado de tu reserva antes de solicitar el pasaje.</p>");
        }
        html.append("""
            
                </section>
                <aside class="card pad summary stack-form">
                  <h2>\
            """);
        html.append(escape((internal && can("caja") ? "Importe pactado" : "Tu pasaje")));
        html.append("""
            </h2>
                  <strong class="total">\
            """);
        html.append(escape(pen(record.get("tarifa_pactada"))));
        html.append("""
            </strong>
            \s\s\s\s\s\s\
            """);
        if (internal && can("caja") && truth(record.get("vigente")) && !truth(record.get("pago"))) {
            html.append("""
                
                      <form class="stack-form" method="post" action="\
                """);
            html.append(escape(url("portal.pay_cash", "code", record.get("codigo"))));
            html.append("""
                " data-confirm="¿Confirmas que recibiste el efectivo por el importe pactado?">
                \s\s\s\s\s\s\s\s\
                """);
            html.append(csrf());
            html.append("""
                
                        <input type="hidden" name="operacion" value="\
                """);
            html.append(escape(operation));
            html.append("""
                ">
                        <label>Efectivo recibido (S/)<input type="number" name="monto" min="0.01" max="99999999.99" step="0.01" value="\
                """);
            html.append(escape(record.get("tarifa_pactada")));
            html.append("""
                " required></label>
                        <label>Referencia de caja<input name="referencia" maxlength="80" required></label>
                        <button class="btn primary full" type="submit" data-busy="Registrando…">Registrar cobro</button>
                      </form>
                \s\s\s\s\s\s\
                """);
        } else if (!internal && Objects.equals(record.get("canal"), "WEB") && truth(record.get("vigente")) && !oneOf(record.get("pago"), "APROBADO", "EN_CONCILIACION")) {
            html.append("""
                
                \s\s\s\s\s\s\s\s\
                """);
            if (gateway) {
                html.append("""
                    
                            <form method="post" action="\
                    """);
                html.append(escape(url("portal.pay_web", "code", record.get("codigo"))));
                html.append("""
                    ">
                    \s\s\s\s\s\s\s\s\s\s\
                    """);
                html.append(csrf());
                html.append("""
                    
                              <input type="hidden" name="operacion" value="\
                    """);
                html.append(escape((Objects.equals(record.get("pago"), "PENDIENTE") ? record.get("operacion") : operation)));
                html.append("""
                    ">
                              <button class="btn primary full" type="submit" data-busy="Abriendo pasarela…">\
                    """);
                html.append(escape((Objects.equals(record.get("pago"), "PENDIENTE") ? "Volver a la pasarela" : "Continuar al pago")));
                html.append("""
                    </button>
                            </form>
                    \s\s\s\s\s\s\s\s\
                    """);
            } else {
                html.append("<p class=\"muted\">El pago en línea no está habilitado en este entorno.</p>");
            }
            html.append("""
                
                \s\s\s\s\s\s\
                """);
        } else if (truth(record.get("vigente")) && Objects.equals(record.get("canal"), "AGENCIA")) {
            html.append("""
                
                        <p class="muted">Indica el código de reserva al personal de caja para pagar en efectivo.</p>
                \s\s\s\s\s\s\
                """);
        }
        html.append("""
            
            \s\s\s\s\s\s\
            """);
        if (!internal && Objects.equals(record.get("canal"), "WEB") && Objects.equals(record.get("pago"), "PENDIENTE") && gateway) {
            html.append("""
                
                        <form method="post" action="\
                """);
            html.append(escape(url("portal.refresh_payment", "code", record.get("codigo"))));
            html.append("""
                ">
                \s\s\s\s\s\s\s\s\s\s\
                """);
            html.append(csrf());
            html.append("""
                
                          <button class="btn ghost full" type="submit" data-busy="Consultando…">Actualizar pago</button>
                        </form>
                \s\s\s\s\s\s\
                """);
        }
        html.append("""
            
            \s\s\s\s\s\s\
            """);
        if ((!internal || can("agencia")) && Objects.equals(record.get("estado"), "CONFIRMADA") && Objects.equals(record.get("pago"), "APROBADO")) {
            html.append("""
                
                \s\s\s\s\s\s\s\s\
                """);
            if (truth(record.get("pasaje"))) {
                html.append("""
                    
                              <a class="btn primary full" href="\
                    """);
                html.append(escape(url((internal ? "portal.staff_ticket" : "portal.ticket"), "code", record.get("codigo"))));
                html.append("""
                    ">Ver pasaje</a>
                    \s\s\s\s\s\s\s\s\
                    """);
            } else {
                html.append("""
                    
                              <form method="post" action="\
                    """);
                html.append(escape(url((internal ? "portal.staff_issue_ticket" : "portal.issue_ticket"), "code", record.get("codigo"))));
                html.append("""
                    ">
                    \s\s\s\s\s\s\s\s\s\s\s\s\
                    """);
                html.append(csrf());
                html.append("""
                    
                                <button type="submit" class="btn primary full" data-busy="Emitiendo…">Emitir pasaje</button>
                              </form>
                    \s\s\s\s\s\s\s\s\
                    """);
            }
            html.append("""
                
                \s\s\s\s\s\s\
                """);
        }
        html.append("""
            
            \s\s\s\s\s\s\
            """);
        if ((!internal || can("agencia")) && truth(record.get("vigente")) && !oneOf(record.get("pago"), "PENDIENTE", "APROBADO")) {
            html.append("""
                
                        <form method="post" action="\
                """);
            html.append(escape(url((internal ? "portal.staff_cancel" : "portal.cancel"), "code", record.get("codigo"))));
            html.append("""
                " data-confirm="¿Cancelar la reserva y liberar el asiento?">
                \s\s\s\s\s\s\s\s\s\s\
                """);
            html.append(csrf());
            html.append("""
                
                          <button type="submit" class="btn danger full">Cancelar reserva</button>
                        </form>
                \s\s\s\s\s\s\
                """);
        }
        html.append("""
            
                </aside>
              </div>
              </div>
            </div>
            """);
        return frame("Estado de reserva | Ángel Divino Bus", html.toString(), "");
    }

    String ticket(Row record, boolean internal) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page narrow">
              <a class="back no-print" href="\
            """);
        html.append(escape(url((internal ? "portal.staff_detail" : "portal.detail"), "code", record.get("codigo"))));
        html.append("""
            ">Volver a la reserva</a>
              <div class="page-head"><div><h1>Tu pasaje digital</h1><p>\
            """);
        html.append(escape(record.get("pasaje")));
        html.append("""
            </p></div></div>
              <article class="card ticket">
                <div class="ticket-top"><strong>Ángel Divino Bus S.A.C.</strong><span class="status confirmada">Pago aprobado</span></div>
                <div class="pad">
                  <h2>\
            """);
        html.append(escape(record.get("origen")));
        html.append(" a ");
        html.append(escape(record.get("destino")));
        html.append("""
            </h2>
                  <dl class="detail-grid">
                    <div><dt>Pasajero</dt><dd>\
            """);
        html.append(escape(record.get("nombres")));
        html.append(" ");
        html.append(escape(record.get("apellidos")));
        html.append("""
            </dd></div>
                    <div><dt>Documento</dt><dd>\
            """);
        html.append(escape(record.get("documento")));
        html.append("""
            </dd></div>
                    <div><dt>Salida</dt><dd>\
            """);
        html.append(escape(date(record.get("fecha_salida"), "dd/MM/uuuu · HH:mm")));
        html.append("""
            </dd></div>
                    <div><dt>Asiento</dt><dd>\
            """);
        html.append(escape(format("%02d", record.get("asiento"))));
        html.append("""
            </dd></div>
                    <div><dt>Reserva</dt><dd class="code">\
            """);
        html.append(escape(record.get("codigo")));
        html.append("""
            </dd></div>
                    <div><dt>Tarifa pactada</dt><dd>\
            """);
        html.append(escape(pen(record.get("tarifa_pactada"))));
        html.append("""
            </dd></div>
                  </dl>
                </div>
              </article>
              <div class="actions space-top no-print">
                <a class="btn primary" href="\
            """);
        html.append(escape(url((internal ? "portal.staff_download_ticket" : "portal.download_ticket"), "code", record.get("codigo"))));
        html.append("""
            ">Descargar PDF</a>
                <button class="btn ghost" type="button" data-print>Imprimir pasaje</button>
              </div>
            </div>
            """);
        return frame("Pasaje digital | Ángel Divino Bus", html.toString(), "");
    }

    String error(String title, String message) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page centered">
              <div class="card pad stack-form">
                <h1>\
            """);
        html.append(escape(title));
        html.append("""
            </h1>
                <p role="alert">\
            """);
        html.append(escape(message));
        html.append("""
            </p>
                <a class="btn primary" data-back href="\
            """);
        html.append(escape((truth(request.user) && truth(request.internal) ? url("staff.home") : url("portal.home"))));
        html.append("""
            ">Volver</a>
              </div>
            </div>
            """);
        return frame(title + " | Ángel Divino Bus", html.toString(), "");
    }
}
