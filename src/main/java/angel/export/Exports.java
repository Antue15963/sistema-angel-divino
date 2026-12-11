package angel.export;

import com.lowagie.text.Document;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import static angel.data.Database.Row;
import static angel.domain.Domain.LIMA;
import static angel.domain.Domain.UTC;

public final class Exports {
    private static final Color BLUE = new Color(0x123F54);
    private static final Color LIGHT = new Color(0xF0F6F7);
    private static final String[] HEADERS = {"Fecha y hora", "Ruta", "Estado", "Oferta", "Reservas",
            "Ocupados", "Ventas", "Ingresos (S/)", "Conciliación"};
    private static final String[] SUMMARY_LABELS = {"Salidas", "Reservas", "Ventas", "Asientos ofertados",
            "Ocupados", "Ocupación (%)", "Ingresos (S/)", "Por conciliar"};
    private static final String[] SUMMARY_FIELDS = {"salidas", "reservas", "ventas", "ofertados",
            "ocupados", "ocupacion", "ingresos", "conciliacion"};

    public static String pen(Object amount) {
        return "S/ " + String.format(Locale.US, "%,.2f", amount);
    }

    public static String date(LocalDateTime utc, String pattern) {
        return utc.atOffset(UTC).atZoneSameInstant(LIMA).format(DateTimeFormatter.ofPattern(pattern));
    }

    public static byte[] ticket(Row row) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 48, 48, 48, 48);
        PdfWriter.getInstance(document, output);
        document.open();
        title(document, "Pasaje digital");
        line(document, row.text("pasaje"), 14, true);
        PdfPTable table = table(new float[]{118, 365});
        String[][] values = {
                {"Pasajero", row.text("nombres") + " " + row.text("apellidos")},
                {"Documento", row.text("documento")},
                {"Trayecto", route(row)},
                {"Salida", date(row.time("fecha_salida"), "dd/MM/uuuu HH:mm") + " (hora de Perú)"},
                {"Asiento", "%02d".formatted(row.number("asiento"))},
                {"Tarifa pactada", pen(row.get("tarifa_pactada"))},
                {"Reserva", row.text("codigo")},
                {"Emisión", date(row.time("fecha_emision"), "dd/MM/uuuu HH:mm")}
        };
        for (int i = 0; i < values.length; i++) {
            for (String value : values[i]) {
                cell(table, value, i, false);
            }
        }
        document.add(table);
        document.close();
        return output.toByteArray();
    }

    public static byte[] reportPdf(List<Row> records, Row summary, String period) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4.rotate(), 34, 34, 34, 34);
        PdfWriter.getInstance(document, output);
        document.open();
        title(document, "Reporte de reservas y ventas");
        line(document, period, 11, false);
        line(document, "%s reservas · %s ventas · %s %% de ocupación · %s en ingresos".formatted(
                summary.get("reservas"), summary.get("ventas"), summary.get("ocupacion"), pen(summary.get("ingresos"))), 12, true);
        if (records.isEmpty()) {
            line(document, "Sin salidas para los filtros seleccionados.", 11, false);
        } else {
            PdfPTable table = table(new float[]{102, 167, 82, 48, 57, 61, 49, 85, 79});
            table.setHeaderRows(1);
            for (String header : HEADERS) {
                cell(table, header, 0, true);
            }
            for (int i = 0; i < records.size(); i++) {
                Object[] values = reportValues(records.get(i));
                values[7] = String.format(Locale.US, "%,.2f", values[7]);
                for (Object value : values) {
                    cell(table, value.toString(), i, false);
                }
            }
            document.add(table);
        }
        document.close();
        return output.toByteArray();
    }

    private static void title(Document document, String title) {
        line(document, "Ángel Divino Bus S.A.C.", 12, true);
        line(document, title, 22, true);
    }

    private static void line(Document document, String value, int size, boolean bold) {
        Paragraph paragraph = new Paragraph(value, font(size, bold, BLUE));
        paragraph.setSpacingAfter(9);
        document.add(paragraph);
    }

    private static com.lowagie.text.Font font(int size, boolean bold, Color color) {
        return FontFactory.getFont(FontFactory.HELVETICA, size,
                bold ? com.lowagie.text.Font.BOLD : com.lowagie.text.Font.NORMAL, color);
    }

    private static PdfPTable table(float[] widths) {
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        table.setSplitLate(false);
        table.setSpacingBefore(9);
        return table;
    }

    private static void cell(PdfPTable table, String text, int row, boolean header) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font(10, header, header ? Color.WHITE : BLUE)));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(8);
        cell.setBackgroundColor(header ? BLUE : row % 2 == 0 ? Color.WHITE : LIGHT);
        table.addCell(cell);
    }

    public static byte[] reportXlsx(List<Row> records, Row summary, String period) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var styles = workbook.getStylesSource().getCTStylesheet();
            if (!styles.isSetCellStyles()) {
                var named = styles.addNewCellStyles();
                var normal = named.addNewCellStyle();
                normal.setName("Normal");
                normal.setXfId(0);
                normal.setBuiltinId(0);
                named.setCount(1);
            }
            org.apache.poi.xssf.usermodel.XSSFCellStyle header = workbook.createCellStyle();
            header.setFillForegroundColor(new XSSFColor(BLUE, null));
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            org.apache.poi.ss.usermodel.Font font = workbook.createFont();
            font.setColor(IndexedColors.WHITE.getIndex());
            font.setBold(true);
            header.setFont(font);
            header.setVerticalAlignment(VerticalAlignment.CENTER);
            CellStyle currency = workbook.createCellStyle();
            currency.setDataFormat(workbook.createDataFormat().getFormat("\"S/\" #,##0.00"));

            Sheet trips = workbook.createSheet("Salidas");
            sheetRow(trips, 0, (Object[]) HEADERS).forEach(cell -> cell.setCellStyle(header));
            for (int i = 0; i < records.size(); i++) {
                sheetRow(trips, i + 1, reportValues(records.get(i))).getCell(7).setCellStyle(currency);
            }
            trips.createFreezePane(0, 1);
            trips.setAutoFilter(new CellRangeAddress(0, records.size(), 0, HEADERS.length - 1));
            int[] widths = {22, 42, 17, 12, 12, 13, 12, 19, 17};
            for (int i = 0; i < widths.length; i++) {
                trips.setColumnWidth(i, 256 * widths[i]);
            }
            Sheet totals = workbook.createSheet("Resumen");
            sheetRow(totals, 0, "Indicador", "Valor").forEach(cell -> cell.setCellStyle(header));
            sheetRow(totals, 1, "Periodo", period);
            for (int i = 0; i < SUMMARY_LABELS.length; i++) {
                var row = sheetRow(totals, i + 2, SUMMARY_LABELS[i], summary.get(SUMMARY_FIELDS[i]));
                if (SUMMARY_FIELDS[i].equals("ingresos")) {
                    row.getCell(1).setCellStyle(currency);
                }
            }
            totals.setColumnWidth(0, 27 * 256);
            totals.setColumnWidth(1, 52 * 256);
            workbook.write(output);
            return output.toByteArray();
        }
    }

    private static org.apache.poi.ss.usermodel.Row sheetRow(Sheet sheet, int index, Object... values) {
        var row = sheet.createRow(index);
        for (int i = 0; i < values.length; i++) {
            Cell cell = row.createCell(i);
            if (values[i] instanceof Number number) {
                cell.setCellValue(number.doubleValue());
            } else {
                cell.setCellValue(values[i].toString());
            }
        }
        return row;
    }

    public static String route(Row row) {
        return row.text("origen") + " – " + row.text("destino");
    }

    private static Object[] reportValues(Row row) {
        return new Object[]{date(row.time("fecha_salida"), "dd/MM/uuuu HH:mm"), route(row), row.get("estado"),
                row.get("ofertados"), row.get("reservas"), row.id("confirmadas") + row.id("temporales"),
                row.get("ventas"), row.get("ingresos"), row.get("conciliacion")};
    }
}
