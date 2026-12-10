package com.fintransfer.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

/** Excel-friendly CSV: UTF-8 BOM, ';' separator, decimal comma, formula-injection guard. */
public final class TableCsv {

    private TableCsv() {
    }

    public static byte[] toBytes(ExportService.Table table) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(line(table.headers()));
        for (List<Object> row : table.rows()) {
            sb.append(line(row));
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String line(List<?> cells) {
        return cells.stream().map(TableCsv::cell).collect(Collectors.joining(";")) + "\r\n";
    }

    private static String cell(Object value) {
        if (value == null) {
            return "";
        }
        String s = value instanceof BigDecimal b ? b.toPlainString().replace('.', ',') : value.toString();
        if (!(value instanceof Number) && !s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        if (s.contains(";") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
        /** Several tables in one CSV: title row, header row, data rows, blank line. */
    public static byte[] toBytes(List<ExportService.Table> tables) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        for (ExportService.Table t : tables) {
            sb.append(line(List.of(t.name())));
            sb.append(line(t.headers()));
            for (List<Object> row : t.rows()) {
                sb.append(line(row));
            }
            sb.append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }
}