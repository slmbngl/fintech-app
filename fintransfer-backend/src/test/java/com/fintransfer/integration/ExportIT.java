package com.fintransfer.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fintransfer.dto.request.RegisterCustomerRequest;
import com.fintransfer.dto.response.AccountResponse;
import com.fintransfer.dto.response.CustomerResponse;
import com.fintransfer.service.CustomerAdminService;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * CSV / XLSX export end to end: file content, role based access, parameter validation.
 * The file formatting itself is covered in detail by the pure unit tests TableCsvTest / TableXlsxTest.
 */
class ExportIT extends AbstractIntegrationTest {

    private static final String PASSWORD = "Password123";
    private static final String XLSX_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    @Autowired
    private CustomerAdminService customerAdminService;

    private record Person(long customerId, long accountId, String accountNumber, String reference, String token) {
    }

    /** A customer with a login and one account that holds {@code balance} (seeded by a deposit). */
    private Person person(String firstName, String balance) throws Exception {
        String email = "exp-" + UUID.randomUUID() + "@example.com";
        CustomerResponse customer = customerAdminService.register(
                new RegisterCustomerRequest(firstName, "User", email, null, PASSWORD));
        AccountResponse account = accountWithBalance(customer.id(), balance);
        var transactions = history(account.id());   // empty when the balance is zero (no seed deposit)
        String reference = transactions.isEmpty() ? null : transactions.get(0).reference();
        return new Person(customer.id(), account.id(), account.accountNumber(), reference,
                login(email, PASSWORD));
    }

    private MvcResult getOk(String token, String url) throws Exception {
        return mockMvc.perform(get(url).header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andReturn();
    }

    private static String csvOf(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static List<String> sheetNames(MvcResult result) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            List<String> names = new ArrayList<>();
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                names.add(wb.getSheetName(i));
            }
            return names;
        }
    }

    // ------------------------------------------------------------------ manager: all data

    @Test
    void manager_xlsxExport_hasThreeSheets_andIsAReadableWorkbook() throws Exception {
        person("Xlsx", "100.00");

        MvcResult result = getOk(managerToken(), "/api/export/all?format=xlsx");

        assertThat(result.getResponse().getContentType()).isEqualTo(XLSX_TYPE);
        assertThat(result.getResponse().getHeader("Content-Disposition")).contains("attachment").contains(".xlsx");
        assertThat(sheetNames(result)).containsExactly("Müşteriler", "Hesaplar", "İşlemler");
    }

    @Test
    void manager_xlsxIsTheDefaultFormat() throws Exception {
        MvcResult result = getOk(managerToken(), "/api/export/all");

        assertThat(result.getResponse().getContentType()).isEqualTo(XLSX_TYPE);
    }

    @Test
    void manager_csvExport_ofCustomers_hasBomHeaderAndTheNewCustomer() throws Exception {
        Person p = person("Csv", "100.00");

        MvcResult result = getOk(managerToken(), "/api/export/all?format=csv&dataset=customers");

        byte[] body = result.getResponse().getContentAsByteArray();
        assertThat(result.getResponse().getContentType()).startsWith("text/csv");
        assertThat(result.getResponse().getHeader("Content-Disposition")).contains(".csv");
        assertThat(body[0]).isEqualTo((byte) 0xEF);   // UTF-8 BOM: Excel shows Turkish characters correctly
        assertThat(body[1]).isEqualTo((byte) 0xBB);
        assertThat(body[2]).isEqualTo((byte) 0xBF);
        String csv = csvOf(result);
        assertThat(csv).contains("Id;Ad;Soyad;E-posta;Telefon;Hesap sayısı;Toplam bakiye;Kayıt tarihi");
        assertThat(csv).contains(p.customerId() + ";Csv;User;exp-");
    }

    @Test
    void manager_csvExport_ofTransactions_containsReferenceAndDecimalCommaAmount() throws Exception {
        Person p = person("Tx", "75.00");

        String csv = csvOf(getOk(managerToken(), "/api/export/all?format=csv&dataset=transactions"));

        assertThat(csv).contains("Referans;Tarih;Tür;Durum;Tutar");
        assertThat(csv).contains(p.reference());
        assertThat(csv).contains(";75,00;");
    }

    @Test
    void manager_csvExport_ofAccounts_containsTheAccountNumber() throws Exception {
        Person p = person("Acc", "10.00");

        String csv = csvOf(getOk(managerToken(), "/api/export/all?format=csv&dataset=accounts"));

        assertThat(csv).contains("Id;Hesap no;Müşteri id;Müşteri;Bakiye;Durum;Açılış tarihi");
        assertThat(csv).contains(p.accountNumber());
    }

    @Test
    void csvExport_neutralisesFormulaInjection() throws Exception {
        person("=SUM(1+1)", "10.00");

        String csv = csvOf(getOk(managerToken(), "/api/export/all?format=csv&dataset=customers"));

        assertThat(csv).contains(";'=SUM(1+1);");       // prefixed with an apostrophe: Excel shows text
        assertThat(csv).doesNotContain(";=SUM(1+1);");
    }

    @Test
    void dateRange_outsideTheTransactions_givesAnEmptyTransactionTable() throws Exception {
        Person p = person("Old", "10.00");

        String csv = csvOf(getOk(managerToken(),
                "/api/export/all?format=csv&dataset=transactions&from=2000-01-01&to=2000-01-02"));

        assertThat(csv).contains("Referans;Tarih");
        assertThat(csv).doesNotContain(p.reference());
    }

    // ------------------------------------------------------------------ validation

    @Test
    void csvWithoutDataset_isRejected() throws Exception {
        mockMvc.perform(get("/api/export/all?format=csv").header("Authorization", bearer(managerToken())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void csvWithUnknownDataset_isRejected() throws Exception {
        mockMvc.perform(get("/api/export/all?format=csv&dataset=nope").header("Authorization", bearer(managerToken())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownFormat_isRejected() throws Exception {
        mockMvc.perform(get("/api/export/all?format=pdf&dataset=customers")
                        .header("Authorization", bearer(managerToken())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void fromAfterTo_isRejected() throws Exception {
        mockMvc.perform(get("/api/export/all?format=xlsx&from=2026-02-01&to=2026-01-01")
                        .header("Authorization", bearer(managerToken())))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ access control

    @Test
    void customer_cannotExportAllData() throws Exception {
        Person customer = person("Plain", "10.00");

        mockMvc.perform(get("/api/export/all?format=xlsx").header("Authorization", bearer(customer.token())))
                .andExpect(status().isForbidden());
    }

    @Test
    void export_withoutToken_isUnauthorized() throws Exception {
        mockMvc.perform(get("/api/export/all?format=xlsx")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/export/report?format=xlsx")).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------------ one customer

    @Test
    void customer_canExportOwnData_withTwoSheets() throws Exception {
        Person me = person("Mine", "50.00");

        MvcResult result = getOk(me.token(), "/api/export/customers/" + me.customerId() + "?format=xlsx");

        assertThat(sheetNames(result)).containsExactly("Hesaplarım", "İşlemlerim");
    }

    @Test
    void customer_cannotExportSomeoneElse() throws Exception {
        Person me = person("Me", "50.00");
        Person other = person("Other", "50.00");

        mockMvc.perform(get("/api/export/customers/" + other.customerId() + "?format=xlsx")
                        .header("Authorization", bearer(me.token())))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerExport_containsOwnAccountsAndTransactions_butNotOtherCustomersAccounts() throws Exception {
        Person me = person("Mine", "50.00");
        Person other = person("Other", "50.00");

        String accounts = csvOf(getOk(me.token(),
                "/api/export/customers/" + me.customerId() + "?format=csv&dataset=accounts"));
        String transactions = csvOf(getOk(me.token(),
                "/api/export/customers/" + me.customerId() + "?format=csv&dataset=transactions"));

        assertThat(accounts).contains(me.accountNumber()).doesNotContain(other.accountNumber());
        assertThat(transactions).contains(me.reference()).doesNotContain(other.reference());
    }

    @Test
    void customerExport_directionIsRelativeToTheCustomer() throws Exception {
        Person me = person("Sender", "100.00");
        Person other = person("Receiver", "0");
        String transferReference = transfer(me.accountId(), other.accountId(), "10.00").transaction().reference();

        String mine = csvOf(getOk(me.token(),
                "/api/export/customers/" + me.customerId() + "?format=csv&dataset=transactions"));
        String theirs = csvOf(getOk(other.token(),
                "/api/export/customers/" + other.customerId() + "?format=csv&dataset=transactions"));

        assertThat(lineWith(mine, transferReference)).contains(";Çıkış;");
        assertThat(lineWith(theirs, transferReference)).contains(";Giriş;");
    }

    @Test
    void manager_canExportAnyCustomer_andUnknownCustomerIsNotFound() throws Exception {
        Person customer = person("Any", "50.00");

        MvcResult result = getOk(managerToken(), "/api/export/customers/" + customer.customerId() + "?format=xlsx");
        assertThat(sheetNames(result)).containsExactly("Hesaplarım", "İşlemlerim");

        mockMvc.perform(get("/api/export/customers/999999999?format=xlsx")
                        .header("Authorization", bearer(managerToken())))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ report export

    @Test
    void manager_generalReport_hasSummaryAndPeriodicSheets() throws Exception {
        person("Rep", "20.00");

        MvcResult result = getOk(managerToken(), "/api/export/report?format=xlsx&period=DAILY");

        assertThat(sheetNames(result)).containsExactly("Genel özet", "Dönemsel rapor (DAILY)");
    }

    @Test
    void manager_reportWithAccount_addsTheAccountSheets() throws Exception {
        Person p = person("RepAcc", "20.00");

        MvcResult result = getOk(managerToken(),
                "/api/export/report?format=xlsx&period=MONTHLY&accountId=" + p.accountId());

        assertThat(sheetNames(result)).containsExactly("Genel özet", "Dönemsel rapor (MONTHLY)",
                "Hesap özeti " + p.accountNumber(), "Hesap hareketleri");
    }

    @Test
    void customer_ownAccountReport_csvShowsTransactionReferenceAndDecimalComma() throws Exception {
        Person me = person("Acc", "75.00");

        MvcResult result = getOk(me.token(), "/api/export/report?format=csv&period=DAILY&accountId=" + me.accountId());

        String csv = csvOf(result);
        assertThat(result.getResponse().getHeader("Content-Disposition")).contains(".csv");
        assertThat(csv).contains("Hesap özeti " + me.accountNumber());
        assertThat(csv).contains("İşlem no;Tarih;Tür;Yön;Durum;Tutar");
        assertThat(lineWith(csv, me.reference())).contains(";DEPOSIT;Giriş;SUCCESS;75,00");
        assertThat(csv).doesNotContain("Genel özet");     // a customer never gets the global summary
    }

    @Test
    void customer_cannotExportReportOfAnotherAccount() throws Exception {
        Person me = person("Me", "10.00");
        Person other = person("Them", "10.00");

        mockMvc.perform(get("/api/export/report?format=xlsx&period=DAILY&accountId=" + other.accountId())
                        .header("Authorization", bearer(me.token())))
                .andExpect(status().isForbidden());
    }

    @Test
    void customer_cannotExportTheGeneralReport() throws Exception {
        Person me = person("NoAcc", "10.00");

        mockMvc.perform(get("/api/export/report?format=xlsx&period=DAILY")
                        .header("Authorization", bearer(me.token())))
                .andExpect(status().isForbidden());
    }

    @Test
    void report_ofUnknownAccount_isNotFound_andUnknownPeriodIsRejected() throws Exception {
        String manager = managerToken();

        mockMvc.perform(get("/api/export/report?format=xlsx&period=DAILY&accountId=999999999")
                        .header("Authorization", bearer(manager)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/export/report?format=xlsx&period=SOMETIMES")
                        .header("Authorization", bearer(manager)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/export/report?format=pdf&period=DAILY")
                        .header("Authorization", bearer(manager)))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ helpers

    private static String lineWith(String csv, String needle) {
        return csv.lines().filter(l -> l.contains(needle)).findFirst()
                .orElseThrow(() -> new AssertionError("no line containing " + needle + " in:\n" + csv));
    }
}