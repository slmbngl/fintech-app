package com.fintransfer.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.fintransfer.service.ExportService.Table;
import com.fintransfer.service.TableXlsx;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/** Pure unit test of the XLSX writer: the bytes are read back with Apache POI. */
class TableXlsxTest {

    private static List<Object> row(Object... cells) {
        return new ArrayList<>(Arrays.asList(cells));   // List.of would reject null cells
    }

    private static XSSFWorkbook open(byte[] bytes) throws Exception {
        return new XSSFWorkbook(new ByteArrayInputStream(bytes));
    }

    @Test
    void producesAReadableWorkbook_withOneSheetPerTable_inOrder() throws Exception {
        Table first = new Table("a", "Müşteriler", List.of("Id"), List.of(row(1)));
        Table second = new Table("b", "Hesaplar", List.of("No"), List.of(row("1000000001")));

        byte[] bytes = TableXlsx.toBytes(List.of(first, second));

        assertThat(bytes[0]).isEqualTo((byte) 'P');   // an xlsx file is a zip archive ("PK")
        assertThat(bytes[1]).isEqualTo((byte) 'K');
        try (XSSFWorkbook wb = open(bytes)) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(2);
            assertThat(wb.getSheetName(0)).isEqualTo("Müşteriler");
            assertThat(wb.getSheetName(1)).isEqualTo("Hesaplar");
        }
    }

    @Test
    void firstRowIsTheBoldHeader_andPaneIsFrozen() throws Exception {
        Table table = new Table("k", "T", List.of("Referans", "Tutar"), List.of(row("TXN-1", 5)));

        try (XSSFWorkbook wb = open(TableXlsx.toBytes(List.of(table)))) {
            Sheet sheet = wb.getSheetAt(0);
            Row header = sheet.getRow(0);
            assertThat(header.getCell(0).getStringCellValue()).isEqualTo("Referans");
            assertThat(header.getCell(1).getStringCellValue()).isEqualTo("Tutar");
            XSSFCellStyle style = (XSSFCellStyle) header.getCell(0).getCellStyle();
            assertThat(style.getFont().getBold()).isTrue();
            assertThat(sheet.getPaneInformation()).isNotNull();
            assertThat(sheet.getPaneInformation().isFreezePane()).isTrue();
        }
    }

    @Test
    void bigDecimal_isANumericCellWithMoneyFormat() throws Exception {
        Table table = new Table("k", "T", List.of("Tutar"), List.of(row(new BigDecimal("1234.50"))));

        try (XSSFWorkbook wb = open(TableXlsx.toBytes(List.of(table)))) {
            Cell cell = wb.getSheetAt(0).getRow(1).getCell(0);
            assertThat(cell.getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(cell.getNumericCellValue()).isEqualTo(1234.5);
            assertThat(cell.getCellStyle().getDataFormatString()).isEqualTo("#,##0.00");
        }
    }

    @Test
    void integerAndLong_areNumericCells() throws Exception {
        Table table = new Table("k", "T", List.of("A", "B"), List.of(row(7, 9_000_000_000L)));

        try (XSSFWorkbook wb = open(TableXlsx.toBytes(List.of(table)))) {
            Row data = wb.getSheetAt(0).getRow(1);
            assertThat(data.getCell(0).getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(data.getCell(0).getNumericCellValue()).isEqualTo(7.0);
            assertThat(data.getCell(1).getNumericCellValue()).isEqualTo(9_000_000_000.0);
        }
    }

    @Test
    void instant_isADateCellInUtc() throws Exception {
        Instant instant = Instant.parse("2026-03-15T10:30:45Z");
        Table table = new Table("k", "T", List.of("Tarih"), List.of(row(instant)));

        try (XSSFWorkbook wb = open(TableXlsx.toBytes(List.of(table)))) {
            Cell cell = wb.getSheetAt(0).getRow(1).getCell(0);
            assertThat(cell.getCellType()).isEqualTo(CellType.NUMERIC);
            assertThat(DateUtil.isCellDateFormatted(cell)).isTrue();
            assertThat(cell.getLocalDateTimeCellValue())
                    .isEqualTo(LocalDateTime.ofInstant(instant, ZoneOffset.UTC));
        }
    }

    @Test
    void text_isAlwaysAStringCell_neverAFormula() throws Exception {
        Table table = new Table("k", "T", List.of("H"), List.of(row("=SUM(1+1)"), row("+1"), row("@cmd")));

        try (XSSFWorkbook wb = open(TableXlsx.toBytes(List.of(table)))) {
            Sheet sheet = wb.getSheetAt(0);
            for (int r = 1; r <= 3; r++) {
                assertThat(sheet.getRow(r).getCell(0).getCellType()).isEqualTo(CellType.STRING);
            }
            assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("=SUM(1+1)");
        }
    }

    @Test
    void nullCell_isLeftEmpty_andOtherCellsKeepTheirColumn() throws Exception {
        Table table = new Table("k", "T", List.of("A", "B", "C"), List.of(row("x", null, "z")));

        try (XSSFWorkbook wb = open(TableXlsx.toBytes(List.of(table)))) {
            Row data = wb.getSheetAt(0).getRow(1);
            assertThat(data.getCell(0).getStringCellValue()).isEqualTo("x");
            assertThat(data.getCell(1)).isNull();
            assertThat(data.getCell(2).getStringCellValue()).isEqualTo("z");
        }
    }

    @Test
    void tableWithoutRows_hasOnlyTheHeaderRow() throws Exception {
        Table table = new Table("k", "Boş", List.of("A", "B"), List.of());

        try (XSSFWorkbook wb = open(TableXlsx.toBytes(List.of(table)))) {
            assertThat(wb.getSheetAt(0).getPhysicalNumberOfRows()).isEqualTo(1);
        }
    }

    @Test
    void manyRows_areAllWritten() throws Exception {
        List<List<Object>> rows = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            rows.add(row("TXN-" + i, new BigDecimal(i)));
        }
        Table table = new Table("k", "T", List.of("Ref", "Tutar"), rows);

        try (XSSFWorkbook wb = open(TableXlsx.toBytes(List.of(table)))) {
            Sheet sheet = wb.getSheetAt(0);
            assertThat(sheet.getLastRowNum()).isEqualTo(500);
            assertThat(sheet.getRow(500).getCell(0).getStringCellValue()).isEqualTo("TXN-499");
        }
    }
}