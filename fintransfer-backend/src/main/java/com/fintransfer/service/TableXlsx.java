package com.fintransfer.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

public final class TableXlsx {

    private TableXlsx() {
    }

    public static byte[] toBytes(List<ExportService.Table> tables) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Font bold = wb.createFont();
            bold.setBold(true);
            CellStyle head = wb.createCellStyle();
            head.setFont(bold);
            CellStyle money = wb.createCellStyle();
            money.setDataFormat(wb.createDataFormat().getFormat("#,##0.00"));
            CellStyle date = wb.createCellStyle();
            date.setDataFormat(wb.createDataFormat().getFormat("yyyy-mm-dd hh:mm:ss"));

            for (ExportService.Table table : tables) {
                Sheet sheet = wb.createSheet(table.name());
                Row header = sheet.createRow(0);
                for (int i = 0; i < table.headers().size(); i++) {
                    Cell c = header.createCell(i);
                    c.setCellValue(table.headers().get(i));
                    c.setCellStyle(head);
                    sheet.setColumnWidth(i, 22 * 256); // autoSizeColumn needs AWT fonts, avoid on servers
                }
                int r = 1;
                for (List<Object> row : table.rows()) {
                    Row xr = sheet.createRow(r++);
                    for (int i = 0; i < row.size(); i++) {
                        Object v = row.get(i);
                        if (v == null) {
                            continue;
                        }
                        Cell c = xr.createCell(i);
                        if (v instanceof BigDecimal b) {
                            c.setCellValue(b.doubleValue());
                            c.setCellStyle(money);
                        } else if (v instanceof Number n) {
                            c.setCellValue(n.doubleValue());
                        } else if (v instanceof Instant in) {
                            c.setCellValue(LocalDateTime.ofInstant(in, ZoneOffset.UTC));
                            c.setCellStyle(date);
                        } else {
                            c.setCellValue(v.toString()); // always a string cell, never a formula
                        }
                    }
                }
                sheet.createFreezePane(0, 1);
            }
            wb.write(out);
            return out.toByteArray();
        }
    }
}