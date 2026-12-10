package com.fintransfer.unit;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.fintransfer.service.ExportService.Table;
import com.fintransfer.service.TableCsv;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Pure unit test of the Excel-friendly CSV writer: no Spring context, no database. */
class TableCsvTest {

    private static final String BOM = "\uFEFF";

    private static List<Object> row(Object... cells) {
        return new ArrayList<>(Arrays.asList(cells));   // List.of would reject null cells
    }

    @SafeVarargs
    private static Table table(List<String> headers, List<Object>... rows) {
        return new Table("key", "Name", headers, List.of(rows));
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    @Test
    void startsWithUtf8Bom_usesSemicolonAndCrLf() {
        byte[] bytes = TableCsv.toBytes(table(List.of("A", "B"), row("x", "y")));

        assertThat(bytes[0]).isEqualTo((byte) 0xEF);
        assertThat(bytes[1]).isEqualTo((byte) 0xBB);
        assertThat(bytes[2]).isEqualTo((byte) 0xBF);
        assertThat(text(bytes)).isEqualTo(BOM + "A;B\r\n" + "x;y\r\n");
    }

    @Test
    void turkishCharacters_surviveUtf8() {
        String csv = text(TableCsv.toBytes(table(List.of("İşlem no", "Müşteri"), row("ığüşöç", "ÇĞİÖŞÜ"))));

        assertThat(csv).contains("İşlem no;Müşteri").contains("ığüşöç;ÇĞİÖŞÜ");
    }

    @Test
    void bigDecimal_usesDecimalComma_andKeepsItsScale() {
        String csv = text(TableCsv.toBytes(table(List.of("Tutar"),
                row(new BigDecimal("1234.50")), row(new BigDecimal("0.00")), row(new BigDecimal("-5.25")))));

        assertThat(csv).isEqualTo(BOM + "Tutar\r\n" + "1234,50\r\n" + "0,00\r\n" + "-5,25\r\n");
    }

    @Test
    void bigDecimal_isNeverWrittenInScientificNotation() {
        String csv = text(TableCsv.toBytes(table(List.of("Tutar"), row(new BigDecimal("1E+3")))));

        assertThat(csv).contains("1000").doesNotContain("E+");
    }

    @Test
    void nullCell_becomesEmptyCell() {
        String csv = text(TableCsv.toBytes(table(List.of("A", "B", "C"), row("x", null, "z"))));

        assertThat(csv).isEqualTo(BOM + "A;B;C\r\n" + "x;;z\r\n");
    }

    @Test
    void numbers_arePlain_andNegativeNumbersAreNotTreatedAsFormulas() {
        String csv = text(TableCsv.toBytes(table(List.of("N"), row(-7), row(42L), row(true))));

        assertThat(csv).isEqualTo(BOM + "N\r\n" + "-7\r\n" + "42\r\n" + "true\r\n");
    }

    @ParameterizedTest
    @ValueSource(strings = {"=SUM(1+1)", "+1+1", "-2+3", "@cmd", "\tTAB"})
    void textStartingWithFormulaCharacter_isPrefixedWithApostrophe(String dangerous) {
        String csv = text(TableCsv.toBytes(table(List.of("H"), row(dangerous))));

        assertThat(csv).isEqualTo(BOM + "H\r\n" + "'" + dangerous + "\r\n");
    }

    @Test
    void harmlessText_isNotPrefixed() {
        String csv = text(TableCsv.toBytes(table(List.of("H"), row("TXN-20260101-ABC"), row("a=b"))));

        assertThat(csv).contains("TXN-20260101-ABC").contains("a=b").doesNotContain("'");
    }

    @Test
    void cellsWithSeparatorQuotesOrNewlines_areQuoted() {
        String csv = text(TableCsv.toBytes(table(List.of("H"),
                row("a;b"), row("say \"hi\""), row("line1\nline2"))));

        assertThat(csv).isEqualTo(BOM + "H\r\n" + "\"a;b\"\r\n" + "\"say \"\"hi\"\"\"\r\n" + "\"line1\nline2\"\r\n");
    }

    @Test
    void dangerousTextWithSeparator_isPrefixedAndQuoted() {
        String csv = text(TableCsv.toBytes(table(List.of("H"), row("=1;2"))));

        assertThat(csv).isEqualTo(BOM + "H\r\n" + "\"'=1;2\"\r\n");
    }

    @Test
    void tableWithoutRows_hasOnlyTheHeader() {
        String csv = text(TableCsv.toBytes(new Table("k", "N", List.of("A", "B"), List.of())));

        assertThat(csv).isEqualTo(BOM + "A;B\r\n");
    }

    @Test
    void severalTables_areWrittenAsTitleHeaderRowsAndBlankLine() {
        Table first = new Table("a", "Birinci", List.of("Alan", "Değer"), List.of(row("x", 1)));
        Table second = new Table("b", "İkinci", List.of("P"), List.of(row("y")));

        String csv = text(TableCsv.toBytes(List.of(first, second)));

        assertThat(csv).isEqualTo(BOM
                + "Birinci\r\n" + "Alan;Değer\r\n" + "x;1\r\n" + "\r\n"
                + "İkinci\r\n" + "P\r\n" + "y\r\n" + "\r\n");
        assertThat(csv.indexOf(BOM, 1)).isEqualTo(-1);   // only one BOM, at the very start
    }
}