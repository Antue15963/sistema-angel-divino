package angel.service;

import angel.data.Database;
import angel.data.Sql;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static angel.data.Database.*;
import static angel.domain.Domain.*;

public final class Reports {
    public record Report(List<Row> routes, List<Row> records, Row summary) {}
    private static final List<String> COUNTS = List.of("ofertados", "reservas", "temporales", "canceladas",
            "vencidas", "confirmadas", "ventas", "conciliacion");

    private final Database db;

    public Reports(Database db) {
        this.db = db;
    }

    public Report load(Map<String, ?> data) {
        Period range = period(data.get("desde"), data.get("hasta"));
        String selection = Objects.toString(data.get("id_ruta"), "");
        int id = selection.isEmpty() || selection.equals("0") ? 0 : positiveId(data, "id_ruta", "Ruta");
        return db.read(c -> {
            List<Row> routes = rows(c, Sql.Trips.ROUTES);
            if (id != 0 && routes.stream().noneMatch(row -> row.number("id_ruta") == id)) {
                throw new Problem("La ruta seleccionada no existe.");
            }
            List<Row> records = rows(c, Sql.Reports.PERIOD, range.start(), range.end(), id, id);
            return new Report(routes, records, summarize(records));
        });
    }

    public static Row summarize(List<Row> records) {
        Row summary = new Row();
        summary.put("salidas", records.size());
        for (String field : COUNTS) {
            summary.put(field, records.stream().mapToLong(row -> row.id(field)).sum());
        }
        long occupied = summary.id("temporales") + summary.id("confirmadas");
        long offered = summary.id("ofertados");
        summary.put("ocupados", occupied);
        summary.put("ocupacion", offered == 0 ? 0
                : BigDecimal.valueOf(occupied * 100).divide(BigDecimal.valueOf(offered), 1, RoundingMode.HALF_EVEN).doubleValue());
        summary.put("ingresos", records.stream().map(row -> row.money("ingresos"))
                .reduce(new BigDecimal("0.00"), BigDecimal::add));
        return summary;
    }
}
