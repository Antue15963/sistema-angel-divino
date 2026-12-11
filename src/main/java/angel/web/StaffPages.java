package angel.web;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import static angel.data.Database.Row;

final class StaffPages extends PageLayout {
    StaffPages(Http.Request request, boolean demoMode) {
        super(request, demoMode);
    }

    String staffReservations(List<Row> records, boolean nextPage, int page, String query) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page">
              <div class="page-head">
                <div><h1>\
            """);
        html.append(escape((can("caja") ? "Caja de agencia" : "Gestión de reservas")));
        html.append("""
            </h1>
                  <p>\
            """);
        html.append(escape((can("caja") ? "Busca una reserva de agencia para registrar su cobro." : "Consulta reservas y entrega los pasajes confirmados.")));
        html.append("""
            </p></div>
            \s\s\s\s\
            """);
        if (can("agencia")) {
            html.append("<a class=\"btn primary\" href=\"");
            html.append(escape(url("portal.search", "agencia", 1)));
            html.append("\">Nueva reserva</a>");
        }
        html.append("""
            
              </div>
              <form class="card pad filter-form" method="get">
                <label>Buscar reserva<input name="q" type="search" value="\
            """);
        html.append(escape(query));
        html.append("""
            " placeholder="Código o nombre" maxlength="80"></label>
                <button class="btn ghost" type="submit">Buscar</button>
              </form>
            \s\s\
            """);
        if (demoMode) {
            html.append("""
                
                    <div class="actions space-top">
                      <button class="btn compact ghost" type="button" data-demo-refresh>Actualizar reservas</button>
                      <span class="muted" data-demo-feedback role="status">Actualización automática cada 4 segundos.</span>
                    </div>
                \s\s\
                """);
        }
        html.append("""
            
              <div\
            """);
        if (demoMode) {
            html.append(" data-demo-live");
        }
        html.append("""
            >
            \s\s\
            """);
        if (truth(records)) {
            html.append("""
                
                  <div class="card scroll-table space-top"><table>
                    <thead><tr><th>Código</th><th>Pasajero</th><th>Trayecto</th><th>Asiento</th><th>Reserva</th><th>Pago</th><th></th></tr></thead>
                    <tbody>\
                """);
            for (var item : records) {
                html.append("""
                    
                        <tr><td class="code">\
                    """);
                html.append(escape(item.get("codigo")));
                html.append("</td><td>");
                html.append(escape(item.get("nombres")));
                html.append(" ");
                html.append(escape(item.get("apellidos")));
                html.append("""
                    </td>
                          <td>\
                    """);
                html.append(escape(item.get("origen")));
                html.append(" a ");
                html.append(escape(item.get("destino")));
                html.append("<small>");
                html.append(escape(date(item.get("fecha_salida"), "dd/MM/uuuu · HH:mm")));
                html.append("""
                    </small></td>
                          <td>\
                    """);
                html.append(escape(format("%02d", item.get("asiento"))));
                html.append("</td><td>");
                html.append(badge(item.get("estado"), "reserva"));
                html.append("</td><td>");
                html.append(badge(item.get("pago"), "pago"));
                html.append("""
                    </td>
                          <td><a class="btn compact ghost" href="\
                    """);
                html.append(escape(url("portal.staff_detail", "code", item.get("codigo"))));
                html.append("""
                    ">Abrir</a></td></tr>
                    \s\s\s\s\
                    """);
            }
            html.append("""
                </tbody>
                  </table></div>
                \s\s\
                """);
            html.append(paged(page, nextPage, "staff.reservation_list", query, null));
            html.append("""
                
                \s\s\
                """);
        } else {
            html.append(empty("No hay reservas para mostrar", "Busca otro código o nombre."));
        }
        html.append("""
            
              </div>
            </div>
            """);
        return frame((can("caja") ? "Caja" : "Reservas de agencia") + " | Ángel Divino Bus", html.toString(), "");
    }

    String schedule(List<Row> records, boolean nextPage, int page, String query, String status, Row editing, boolean newItem, List<Row> rutas, List<Row> vehiculos) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page">
              <div class="page-head">
                <div><h1>Programación de viajes</h1><p>Administra las salidas, unidades y tarifas.</p></div>
                <div class="actions"><a class="btn ghost" href="\
            """);
        html.append(escape(url("staff.catalogs")));
        html.append("""
            ">Rutas y vehículos</a>
                <a class="btn primary" href="\
            """);
        html.append(escape(url("staff.schedule", "nuevo", 1)));
        html.append("""
            #editar">Nuevo viaje</a></div>
              </div>
            \s\s\
            """);
        if ((truth(editing) || newItem)) {
            html.append("""
                
                  <section class="card pad space-bottom" id="editar">
                    <h2>\
                """);
            html.append(escape((truth(editing) ? "Modificar viaje" : "Nueva salida")));
            html.append("""
                </h2>
                    <form class="stack-form" method="post" action="\
                """);
            html.append(escape((truth(editing) ? url("staff.trip_edit", "trip_id", editing.get("id_viaje")) : url("staff.trip_create"))));
            html.append("""
                ">
                \s\s\s\s\s\s\
                """);
            html.append(csrf());
            html.append("""
                
                      <div class="fields three">
                        <label>Ruta<select name="id_ruta" required><option value="">Selecciona una ruta</option>
                \s\s\s\s\s\s\s\s\s\s\
                """);
            for (var item : rutas) {
                html.append("<option value=\"");
                html.append(escape(item.get("id_ruta")));
                html.append("\" ");
                if (truth(editing) && Objects.equals(editing.get("id_ruta"), item.get("id_ruta"))) {
                    html.append("selected");
                }
                html.append(">");
                html.append(escape(item.get("origen")));
                html.append(" a ");
                html.append(escape(item.get("destino")));
                if (!Objects.equals(item.get("estado"), "ACTIVA")) {
                    html.append(" (inactiva)");
                }
                html.append("</option>");
            }
            html.append("""
                
                        </select></label>
                        <label>Vehículo<select name="id_vehiculo" required><option value="">Selecciona una unidad</option>
                \s\s\s\s\s\s\s\s\s\s\
                """);
            for (var item : vehiculos) {
                html.append("<option value=\"");
                html.append(escape(item.get("id_vehiculo")));
                html.append("\" ");
                if (truth(editing) && Objects.equals(editing.get("id_vehiculo"), item.get("id_vehiculo"))) {
                    html.append("selected");
                }
                html.append(">");
                html.append(escape(item.get("placa")));
                html.append(" · ");
                html.append(escape(item.get("capacidad")));
                html.append(" asientos");
                if (!Objects.equals(item.get("estado"), "ACTIVO")) {
                    html.append(" (inactivo)");
                }
                html.append("</option>");
            }
            html.append("""
                
                        </select></label>
                        <label>Salida (hora de Perú)<input type="datetime-local" name="fecha_salida" value="\
                """);
            html.append(escape((truth(editing) ? date(editing.get("fecha_salida"), "uuuu-MM-dd'T'HH:mm") : "")));
            html.append("""
                " required></label>
                        <label>Tarifa (S/)<input type="number" min="0.01" step="0.01" name="tarifa" value="\
                """);
            html.append(escape((truth(editing) ? editing.get("tarifa") : "")));
            html.append("""
                " required></label>
                        <label>Estado<select name="estado">\
                """);
            for (var state : List.of("PROGRAMADO", "CANCELADO", "REALIZADO")) {
                html.append("""
                    
                              <option value="\
                    """);
                html.append(escape(state));
                html.append("\" ");
                if (truth(editing) && Objects.equals(editing.get("estado"), state)) {
                    html.append("selected");
                }
                html.append(">");
                html.append(escape(capitalize(state)));
                html.append("""
                    </option>
                    \s\s\s\s\s\s\s\s\
                    """);
            }
            html.append("""
                </select></label>
                      </div>
                      <div class="actions"><button class="btn primary" type="submit" data-busy="Guardando…">Guardar viaje</button><a class="btn ghost" href="\
                """);
            html.append(escape(url("staff.schedule")));
            html.append("""
                ">Cerrar</a></div>
                    </form>
                  </section>
                \s\s\
                """);
        }
        html.append("""
            
              <form class="card pad filter-form" method="get">
                <label>Buscar salida<input type="search" name="q" value="\
            """);
        html.append(escape(query));
        html.append("""
            " placeholder="Ruta o placa" maxlength="80"></label>
                <label>Estado<select name="estado"><option value="">Todos</option>\
            """);
        for (var state : List.of("PROGRAMADO", "CANCELADO", "REALIZADO")) {
            html.append("""
                
                      <option value="\
                """);
            html.append(escape(state));
            html.append("\" ");
            if (Objects.equals(status, state)) {
                html.append("selected");
            }
            html.append(">");
            html.append(escape(capitalize(state)));
            html.append("""
                </option>
                \s\s\s\s\
                """);
        }
        html.append("""
            </select></label>
                <button class="btn ghost" type="submit">Filtrar</button>
              </form>
            \s\s\
            """);
        if (truth(records)) {
            html.append("""
                
                  <div class="card scroll-table space-top"><table>
                    <thead><tr><th>Ruta</th><th>Fecha y hora</th><th>Vehículo</th><th>Tarifa</th><th>Estado</th><th></th></tr></thead>
                    <tbody>\
                """);
            for (var item : records) {
                html.append("""
                    
                        <tr><td><strong>\
                    """);
                html.append(escape(item.get("origen")));
                html.append(" a ");
                html.append(escape(item.get("destino")));
                html.append("""
                    </strong></td>
                          <td>\
                    """);
                html.append(escape(date(item.get("fecha_salida"), "dd/MM/uuuu · HH:mm")));
                html.append("</td><td>");
                html.append(escape(item.get("placa")));
                html.append("""
                    </td>
                          <td>\
                    """);
                html.append(escape(pen(item.get("tarifa"))));
                html.append("</td><td>");
                html.append(badge(item.get("estado"), "reserva"));
                html.append("""
                    </td>
                          <td><a class="btn compact ghost" href="\
                    """);
                html.append(escape(url("staff.schedule", "editar", item.get("id_viaje"))));
                html.append("""
                    #editar">Modificar</a></td></tr>
                    \s\s\s\s\
                    """);
            }
            html.append("""
                </tbody>
                  </table></div>
                \s\s\
                """);
            html.append(paged(page, nextPage, "staff.schedule", query, status));
            html.append("""
                
                \s\s\
                """);
        } else {
            html.append(empty("Sin salidas programadas", "Ajusta los filtros o registra una salida."));
        }
        html.append("""
            
            </div>
            """);
        return frame("Programación de viajes | Ángel Divino Bus", html.toString(), "");
    }

    String catalogs(Row route, Row vehicle, List<Row> rutas, List<Row> vehiculos) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page">
              <div class="page-head"><div><h1>Rutas y vehículos</h1><p>Define los trayectos que vendes y la capacidad de cada unidad.</p></div></div>
              <div class="catalog-grid">
                <section class="card pad" id="rutas">
                  <h2>\
            """);
        html.append(escape((truth(route) ? "Modificar ruta" : "Registrar ruta")));
        html.append("""
            </h2>
                  <form class="stack-form" method="post" action="\
            """);
        html.append(escape((truth(route) ? url("staff.route_edit", "item_id", route.get("id_ruta")) : url("staff.route_save"))));
        html.append("""
            ">
            \s\s\s\s\s\s\s\s\
            """);
        html.append(csrf());
        html.append("""
            
                    <div class="fields two">
                      <label>Origen<input name="origen" maxlength="80" required value="\
            """);
        html.append(escape((truth(route) ? route.get("origen") : "")));
        html.append("""
            "></label>
                      <label>Destino<input name="destino" maxlength="80" required value="\
            """);
        html.append(escape((truth(route) ? route.get("destino") : "")));
        html.append("""
            "></label>
                    </div>
                    <label>Estado<select name="estado"><option value="ACTIVA">Activa</option><option value="INACTIVA"\s\
            """);
        if (truth(route) && Objects.equals(route.get("estado"), "INACTIVA")) {
            html.append("selected");
        }
        html.append("""
            >Inactiva</option></select></label>
                    <div class="actions"><button class="btn primary" type="submit" data-busy="Guardando…">Guardar ruta</button>
            \s\s\s\s\s\s\s\s\
            """);
        if (truth(route)) {
            html.append("<a class=\"btn ghost\" href=\"");
            html.append(escape(url("staff.catalogs")));
            html.append("#rutas\">Cancelar edición</a>");
        }
        html.append("""
            </div>
                  </form>
                  <ul class="flat-list">\
            """);
        if (!rutas.isEmpty()) {
            for (var item : rutas) {
                html.append("""
                    
                            <li><div><strong>\
                    """);
                html.append(escape(item.get("origen")));
                html.append(" a ");
                html.append(escape(item.get("destino")));
                html.append("</strong><br>");
                html.append(badge(item.get("estado"), "reserva"));
                html.append("</div><a class=\"text-link\" href=\"");
                html.append(escape(url("staff.catalogs", "ruta", item.get("id_ruta"))));
                html.append("""
                    #rutas">Editar</a></li>
                    \s\s\s\s\s\s\
                    """);
            }
        } else {
            html.append("<li class=\"muted\">Aún no hay rutas registradas.</li>");
        }
        html.append("""
            </ul>
                </section>
                <section class="card pad" id="vehiculos">
                  <h2>\
            """);
        html.append(escape((truth(vehicle) ? "Modificar vehículo" : "Registrar vehículo")));
        html.append("""
            </h2>
                  <form class="stack-form" method="post" action="\
            """);
        html.append(escape((truth(vehicle) ? url("staff.vehicle_edit", "item_id", vehicle.get("id_vehiculo")) : url("staff.vehicle_save"))));
        html.append("""
            ">
            \s\s\s\s\s\s\s\s\
            """);
        html.append(csrf());
        html.append("""
            
                    <div class="fields two">
                      <label>Placa<input name="placa" minlength="5" maxlength="12" required value="\
            """);
        html.append(escape((truth(vehicle) ? vehicle.get("placa") : "")));
        html.append("""
            "></label>
                      <label>Capacidad<input name="capacidad" type="number" min="1" max="100" required value="\
            """);
        html.append(escape((truth(vehicle) ? vehicle.get("capacidad") : "")));
        html.append("""
            "></label>
                    </div>
                    <label>Estado<select name="estado"><option value="ACTIVO">Activo</option><option value="INACTIVO"\s\
            """);
        if (truth(vehicle) && Objects.equals(vehicle.get("estado"), "INACTIVO")) {
            html.append("selected");
        }
        html.append("""
            >Inactivo</option></select></label>
                    <div class="actions"><button class="btn primary" type="submit" data-busy="Guardando…">Guardar vehículo</button>
            \s\s\s\s\s\s\s\s\
            """);
        if (truth(vehicle)) {
            html.append("<a class=\"btn ghost\" href=\"");
            html.append(escape(url("staff.catalogs")));
            html.append("#vehiculos\">Cancelar edición</a>");
        }
        html.append("""
            </div>
                  </form>
                  <ul class="flat-list">\
            """);
        if (!vehiculos.isEmpty()) {
            for (var item : vehiculos) {
                html.append("""
                    
                            <li><div><strong>\
                    """);
                html.append(escape(item.get("placa")));
                html.append("</strong><br><small>");
                html.append(escape(item.get("capacidad")));
                html.append(" asientos · ");
                html.append(escape(capitalize(item.get("estado"))));
                html.append("</small></div><a class=\"text-link\" href=\"");
                html.append(escape(url("staff.catalogs", "unidad", item.get("id_vehiculo"))));
                html.append("""
                    #vehiculos">Editar</a></li>
                    \s\s\s\s\s\s\
                    """);
            }
        } else {
            html.append("<li class=\"muted\">Aún no hay vehículos registrados.</li>");
        }
        html.append("""
            </ul>
                </section>
              </div>
            </div>
            """);
        return frame("Rutas y vehículos | Ángel Divino Bus", html.toString(), "");
    }

    String users(List<Row> records, List<Row> roles, List<Row> log, Row editing, boolean newItem, int page, String query, boolean nextPage) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page">
              <div class="page-head"><div><h1>Usuarios y roles</h1><p>Administra cuentas, permisos por perfil y estados de acceso.</p></div>
              <a class="btn primary" href="\
            """);
        html.append(escape(url("staff.users_view", "nuevo", 1)));
        html.append("""
            #editar">Nueva cuenta</a></div>
            \s\s\
            """);
        if ((truth(editing) || newItem)) {
            html.append("""
                
                  <section class="card pad space-bottom" id="editar"><h2>\
                """);
            html.append(escape((truth(editing) ? "Editar cuenta" : "Registrar cuenta")));
            html.append("""
                </h2>
                    <form class="stack-form" method="post" action="\
                """);
            html.append(escape((truth(editing) ? url("staff.user_edit", "user_id", editing.get("id_usuario")) : url("staff.user_save"))));
            html.append("""
                ">
                \s\s\s\s\s\s\
                """);
            html.append(csrf());
            html.append("""
                
                      <div class="fields two">
                        <label>Usuario<input name="usuario" minlength="3" maxlength="50" required value="\
                """);
            html.append(escape((truth(editing) ? editing.get("usuario") : "")));
            html.append("""
                "></label>
                        <label>\
                """);
            html.append(escape((truth(editing) ? "Nueva contraseña (opcional)" : "Contraseña")));
            html.append("<input type=\"password\" name=\"clave\" minlength=\"12\" maxlength=\"128\" autocomplete=\"new-password\" ");
            if (!truth(editing)) {
                html.append("required");
            }
            html.append("""
                ></label>
                        <label>Rol<select name="id_rol" required><option value="">Selecciona un rol</option>
                \s\s\s\s\s\s\s\s\s\s\
                """);
            for (var role : roles) {
                html.append("<option value=\"");
                html.append(escape(role.get("id_rol")));
                html.append("\" ");
                if (truth(editing) && Objects.equals(role.get("nombre"), editing.get("rol"))) {
                    html.append("selected");
                }
                html.append(">");
                html.append(escape(role.get("descripcion")));
                html.append("</option>");
            }
            html.append("""
                
                        </select></label>
                        <label>Estado<select name="estado">\
                """);
            for (var state : List.of("ACTIVO", "INACTIVO", "BLOQUEADO")) {
                html.append("""
                    
                              <option value="\
                    """);
                html.append(escape(state));
                html.append("\" ");
                if (truth(editing) && Objects.equals(editing.get("estado"), state)) {
                    html.append("selected");
                }
                html.append(">");
                html.append(escape(capitalize(state)));
                html.append("""
                    </option>
                    \s\s\s\s\s\s\s\s\
                    """);
            }
            html.append("""
                </select></label>
                      </div>
                      <div class="actions"><button class="btn primary" type="submit" data-busy="Guardando…">Guardar cuenta</button><a class="btn ghost" href="\
                """);
            html.append(escape(url("staff.users_view")));
            html.append("""
                ">Cerrar</a></div>
                    </form>
                  </section>
                \s\s\
                """);
        }
        html.append("""
            
              <form method="get" class="card pad filter-form">
                <label>Buscar cuenta<input type="search" name="q" maxlength="50" value="\
            """);
        html.append(escape(query));
        html.append("""
            " placeholder="Nombre de usuario"></label>
                <button class="btn ghost" type="submit">Buscar</button>
              </form>
            \s\s\
            """);
        if (truth(records)) {
            html.append("""
                
                  <div class="card scroll-table space-top"><table><thead><tr><th>Cuenta</th><th>Rol asignado</th><th>Estado</th><th></th></tr></thead>
                    <tbody>\
                """);
            for (var item : records) {
                html.append("""
                    
                        <tr><td><strong>\
                    """);
                html.append(escape(item.get("usuario")));
                html.append("</strong></td><td>");
                html.append(escape(item.get("descripcion")));
                html.append("</td><td>");
                html.append(badge(item.get("estado"), "reserva"));
                html.append("""
                    </td>
                          <td><a class="btn compact ghost" href="\
                    """);
                html.append(escape(url("staff.users_view", "editar", item.get("id_usuario"))));
                html.append("""
                    #editar">Editar cuenta</a></td></tr>
                    \s\s\s\s\
                    """);
            }
            html.append("""
                </tbody></table></div>
                \s\s\s\s\
                """);
            html.append(paged(page, nextPage, "staff.users_view", query, null));
            html.append("""
                
                \s\s\
                """);
        } else {
            html.append(empty("No se encontraron cuentas", "Cambia la búsqueda o registra una cuenta."));
        }
        html.append("""
            
              <section class="card pad space-top">
                <h2>Actividad reciente</h2>
                <ul class="flat-list">\
            """);
        if (!log.isEmpty()) {
            for (var item : log) {
                html.append("""
                    
                          <li><div><strong>\
                    """);
                html.append(escape(item.get("usuario")));
                html.append("</strong> · ");
                html.append(escape(item.get("accion")));
                html.append("</div><small>");
                html.append(escape(date(item.get("fecha"), "dd/MM/uuuu HH:mm")));
                html.append("""
                    </small></li>
                    \s\s\s\s\
                    """);
            }
        } else {
            html.append("<li class=\"muted\">Aún no hay actividades registradas.</li>");
        }
        html.append("""
            </ul>
              </section>
            </div>
            """);
        return frame("Usuarios y roles | Ángel Divino Bus", html.toString(), "");
    }

    String reports(Row summary, List<Row> chart, List<Row> records, int totalRecords, int page, boolean nextPage, List<Row> routes, Map<String, ?> filters, String error) {
        StringBuilder html = new StringBuilder();
        html.append("""
            
            <div class="shell page">
              <div class="page-head"><div><h1>Reportes de operación</h1><p>Reservas, ventas y ocupación por fecha de salida.</p></div>
            \s\s\
            """);
        if (!truth(error)) {
            html.append("""
                <div class="actions">
                    <a class="btn ghost" href="\
                """);
            html.append(escape(urlWith("staff.export", filters, "formato", "pdf")));
            html.append("""
                ">Exportar PDF</a>
                    <a class="btn ghost" href="\
                """);
            html.append(escape(urlWith("staff.export", filters, "formato", "xlsx")));
            html.append("""
                ">Exportar Excel</a>
                  </div>\
                """);
        }
        html.append("""
            </div>
              <form class="card pad filter-form" method="get">
                <label>Desde<input type="date" name="desde" value="\
            """);
        html.append(escape(filters.get("desde")));
        html.append("""
            " required></label>
                <label>Hasta<input type="date" name="hasta" value="\
            """);
        html.append(escape(filters.get("hasta")));
        html.append("""
            " required></label>
                <label>Ruta<select name="id_ruta"><option value="">Todas las rutas</option>\
            """);
        for (var item : routes) {
            html.append("""
                
                      <option value="\
                """);
            html.append(escape(item.get("id_ruta")));
            html.append("\" ");
            if (Objects.equals(string(filters.get("id_ruta")), string(item.get("id_ruta")))) {
                html.append("selected");
            }
            html.append(">");
            html.append(escape(item.get("origen")));
            html.append(" a ");
            html.append(escape(item.get("destino")));
            html.append("""
                </option>
                \s\s\s\s\
                """);
        }
        html.append("""
            </select></label>
                <button class="btn primary" type="submit" data-busy="Consultando…">Ver reporte</button>
              </form>
            \s\s\
            """);
        html.append(notice(error));
        html.append("""
            
            \s\s\
            """);
        if (!truth(error)) {
            html.append("""
                
                \s\s\
                """);
            if (demoMode) {
                html.append("<p class=\"muted space-top\" data-demo-feedback role=\"status\">Actualización automática cada 4 segundos.</p>");
            }
            html.append("""
                
                  <div\
                """);
            if (demoMode) {
                html.append(" data-demo-live");
            }
            html.append("""
                >
                  <div class="metric-grid">
                    <article class="card metric"><span>Reservas registradas</span><strong>\
                """);
            html.append(escape(summary.get("reservas")));
            html.append("</strong><small>");
            html.append(escape(summary.get("temporales")));
            html.append("""
                 temporales vigentes</small></article>
                    <article class="card metric"><span>Ventas confirmadas</span><strong>\
                """);
            html.append(escape(summary.get("ventas")));
            html.append("</strong><small>");
            html.append(escape(summary.get("conciliacion")));
            html.append("""
                 cobros en conciliación</small></article>
                    <article class="card metric"><span>Ingresos</span><strong>\
                """);
            html.append(escape(pen(summary.get("ingresos"))));
            html.append("</strong><small>");
            html.append(escape(summary.get("salidas")));
            html.append("""
                 salidas en el periodo</small></article>
                    <article class="card metric"><span>Ocupación de asientos</span><strong>\
                """);
            html.append(escape(summary.get("ocupacion")));
            html.append(" %</strong><small>");
            html.append(escape(summary.get("ocupados")));
            html.append(" de ");
            html.append(escape(summary.get("ofertados")));
            html.append("""
                 asientos</small></article>
                  </div>
                \s\s\
                """);
            if (truth(totalRecords)) {
                html.append("""
                    
                      <section class="card pad">
                        <div class="section-head"><h2>Ocupación por salida</h2><span class="muted">Primeras seis salidas del periodo</span></div>
                        <div class="chart">
                    \s\s\s\s\s\s\
                    """);
                for (var item : chart) {
                    html.append("""
                        
                              <div class="chart-row"><label for="viaje-\
                        """);
                    html.append(escape(item.get("id_viaje")));
                    html.append("\">");
                    html.append(escape(item.get("origen")));
                    html.append(" – ");
                    html.append(escape(item.get("destino")));
                    html.append("<small>");
                    html.append(escape(date(item.get("fecha_salida"), "dd/MM · HH:mm")));
                    html.append("""
                        </small></label>
                              <meter id="viaje-\
                        """);
                    html.append(escape(item.get("id_viaje")));
                    html.append("\" value=\"");
                    html.append(escape(number(item.get("temporales")) + number(item.get("confirmadas"))));
                    html.append("\" max=\"");
                    html.append(escape((truth(item.get("ofertados")) ? item.get("ofertados") : 1)));
                    html.append("""
                        "></meter>
                              <strong>\
                        """);
                    html.append(escape(number(item.get("temporales")) + number(item.get("confirmadas"))));
                    html.append("/");
                    html.append(escape(item.get("ofertados")));
                    html.append("""
                        </strong></div>
                        \s\s\s\s\s\s\
                        """);
                }
                html.append("""
                    
                        </div>
                      </section>
                      <div class="card scroll-table space-top">
                        <table><thead><tr><th>Salida</th><th>Ruta</th><th>Reservas</th><th>Ocupados</th><th>Ventas</th><th>Ingresos</th></tr></thead>
                        <tbody>\
                    """);
                for (var item : records) {
                    html.append("<tr><td>");
                    html.append(escape(date(item.get("fecha_salida"), "dd/MM/uuuu · HH:mm")));
                    html.append("</td><td>");
                    html.append(escape(item.get("origen")));
                    html.append(" a ");
                    html.append(escape(item.get("destino")));
                    html.append("""
                        </td>
                              <td>\
                        """);
                    html.append(escape(item.get("reservas")));
                    html.append("</td><td>");
                    html.append(escape(number(item.get("temporales")) + number(item.get("confirmadas"))));
                    html.append("/");
                    html.append(escape(item.get("ofertados")));
                    html.append("</td><td>");
                    html.append(escape(item.get("ventas")));
                    html.append("</td><td>");
                    html.append(escape(pen(item.get("ingresos"))));
                    html.append("""
                        </td></tr>
                        \s\s\s\s\
                        """);
                }
                html.append("""
                    </tbody></table>
                      </div>
                    \s\s\
                    """);
                if ((page > 1 || nextPage)) {
                    html.append("""
                        
                            <nav class="pagination" aria-label="Páginas del reporte">
                        \s\s\s\s\s\s\
                        """);
                    if (page > 1) {
                        html.append("<a class=\"btn compact ghost\" href=\"");
                        html.append(escape(urlWith("staff.reports_view", filters, "pagina", page - 1)));
                        html.append("\">Anterior</a>");
                    }
                    html.append("""
                        
                              <span>Página\s\
                        """);
                    html.append(escape(page));
                    html.append("""
                        </span>
                        \s\s\s\s\s\s\
                        """);
                    if (nextPage) {
                        html.append("<a class=\"btn compact ghost\" href=\"");
                        html.append(escape(urlWith("staff.reports_view", filters, "pagina", page + 1)));
                        html.append("\">Siguiente</a>");
                    }
                    html.append("""
                        
                            </nav>
                        \s\s\
                        """);
                }
                html.append("""
                    
                    \s\s\
                    """);
            } else {
                html.append(empty("Sin resultados para el periodo", "Elige otro rango de fechas o cambia la ruta."));
            }
            html.append("""
                
                  </div>
                \s\s\
                """);
        }
        html.append("""
            
            </div>
            """);
        return frame("Reportes de operación | Ángel Divino Bus", html.toString(), "");
    }
}
