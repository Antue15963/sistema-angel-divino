package angel.web;

import angel.data.Database;
import angel.export.Exports;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

import static angel.domain.Domain.data;

class ViewSupport {
    final Http.Request request;
    final boolean demoMode;
    final String demoRole;

    ViewSupport(Http.Request request, boolean demoMode) {
        this.request = request;
        this.demoMode = demoMode;
        this.demoRole = request.role;
    }

    String url(String endpoint, Object... fields) {
        return urlWith(endpoint, Map.of(), fields);
    }

    String urlWith(String endpoint, Map<String, ?> query, Object... fields) {
        Map<String, Object> parameters = data(fields);
        parameters.putAll(query);
        String path = switch (endpoint) {
            case "static" -> "/static/" + parameters.remove("filename");
            case "access.login" -> "/personal/acceso";
            case "access.logout" -> "/personal/salir";
            case "portal.home" -> "/";
            case "portal.search" -> "/viajes";
            case "portal.seat_map" -> "/viajes/" + parameters.remove("trip_id") + "/asientos";
            case "portal.new_booking" -> "/viajes/" + parameters.remove("trip_id") + "/reserva";
            case "portal.book" -> "/reservas";
            case "portal.lookup", "portal.verify" -> "/reservas/consulta";
            case "portal.detail" -> "/reservas/" + parameters.remove("code");
            case "portal.staff_detail" -> "/personal/reservas/" + parameters.remove("code");
            case "portal.cancel" -> "/reservas/" + parameters.remove("code") + "/cancelacion";
            case "portal.staff_cancel" -> "/personal/reservas/" + parameters.remove("code") + "/cancelacion";
            case "portal.pay_web" -> "/reservas/" + parameters.remove("code") + "/pago";
            case "portal.refresh_payment" -> "/reservas/" + parameters.remove("code") + "/actualizar-pago";
            case "portal.pay_cash" -> "/personal/reservas/" + parameters.remove("code") + "/efectivo";
            case "portal.issue_ticket", "portal.ticket" -> "/reservas/" + parameters.remove("code") + "/pasaje";
            case "portal.staff_issue_ticket", "portal.staff_ticket" -> "/personal/reservas/" + parameters.remove("code") + "/pasaje";
            case "portal.download_ticket" -> "/reservas/" + parameters.remove("code") + "/pasaje.pdf";
            case "portal.staff_download_ticket" -> "/personal/reservas/" + parameters.remove("code") + "/pasaje.pdf";
            case "staff.home" -> "/personal";
            case "staff.reservation_list" -> "/personal/reservas";
            case "staff.schedule" -> "/personal/programacion";
            case "staff.trip_create" -> "/personal/programacion/viajes";
            case "staff.trip_edit" -> "/personal/programacion/viajes/" + parameters.remove("trip_id");
            case "staff.catalogs" -> "/personal/catalogos";
            case "staff.route_save" -> "/personal/catalogos/rutas";
            case "staff.route_edit" -> "/personal/catalogos/rutas/" + parameters.remove("item_id");
            case "staff.vehicle_save" -> "/personal/catalogos/vehiculos";
            case "staff.vehicle_edit" -> "/personal/catalogos/vehiculos/" + parameters.remove("item_id");
            case "staff.users_view", "staff.user_save" -> "/personal/usuarios";
            case "staff.user_edit" -> "/personal/usuarios/" + parameters.remove("user_id");
            case "staff.reports_view" -> "/personal/reportes";
            case "staff.export" -> "/personal/reportes/" + parameters.remove("formato");
            default -> throw new IllegalArgumentException("Página desconocida: " + endpoint);
        };
        return request.prefix + path + Http.params(parameters);
    }

    boolean can(String permission) {
        return request.can(permission);
    }

    String csrfToken() {
        return request.session.csrf();
    }

    List<List<?>> notices() {
        if (request.session == null) {
            return List.of();
        }
        List<?> notice = request.session.takeNotice();
        return notice.size() == 2 ? List.of(notice) : List.of();
    }

    static String escape(Object value) {
        return Objects.toString(value, "").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&#34;").replace("'", "&#39;");
    }

    static Object property(Map<String, ?> row, String key, Object fallback) {
        return row.containsKey(key) ? row.get(key) : fallback;
    }

    static boolean truth(Object value) {
        return switch (value) {
            case null -> false;
            case Boolean b -> b;
            case Number n -> n.doubleValue() != 0;
            case String s -> !s.isEmpty();
            case Collection<?> c -> !c.isEmpty();
            case Map<?, ?> map -> !map.isEmpty();
            default -> true;
        };
    }

    static int number(Object value) {
        return ((Number) value).intValue();
    }

    static String capitalize(Object value) {
        String text = Objects.toString(value, "");
        return text.isEmpty() ? text : text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1).toLowerCase(Locale.ROOT);
    }

    static String lower(Object value) {
        return Objects.toString(value, "").toLowerCase(Locale.ROOT);
    }

    static String string(Object value) {
        return Objects.toString(value, "");
    }

    static String pen(Object value) {
        return Exports.pen(value);
    }

    static String format(String pattern, Object... values) {
        return String.format(Locale.US, pattern, values);
    }

    static String date(Object value, String pattern) {
        return Exports.date((LocalDateTime) value, pattern);
    }

    static List<String> cities(List<Database.Row> routes, String field) {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        routes.forEach(row -> names.add(row.text(field)));
        return List.copyOf(names);
    }

    static String json(Object... fields) {
        return new String(Json.write(Arrays.asList(fields)), StandardCharsets.UTF_8);
    }

    static boolean oneOf(Object value, Object... alternatives) {
        return Arrays.asList(alternatives).contains(value);
    }
}
