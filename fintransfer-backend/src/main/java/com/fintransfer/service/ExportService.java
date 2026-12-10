package com.fintransfer.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.fintransfer.entity.Account;
import com.fintransfer.entity.Customer;
import com.fintransfer.entity.FinancialTransaction;
import com.fintransfer.exception.ResourceNotFoundException;
import com.fintransfer.repository.AccountRepository;
import com.fintransfer.repository.CustomerRepository;
import com.fintransfer.repository.FinancialTransactionRepository;

import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.fintransfer.dto.response.AccountMovementReportResponse;
import com.fintransfer.dto.response.PeriodReportResponse;
import com.fintransfer.dto.response.TransactionSummaryResponse;
import com.fintransfer.enums.ReportPeriod;

/** Builds the tables behind CSV / XLSX exports. Formatting lives in TableCsv and TableXlsx. */
@Service
public class ExportService {

    public record Table(String key, String name, List<String> headers, List<List<Object>> rows) {
    }

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final CustomerRepository customers;
    private final AccountRepository accounts;
    private final FinancialTransactionRepository transactions;

    private final ReportService reports;

    public ExportService(CustomerRepository customers, AccountRepository accounts,
                         FinancialTransactionRepository transactions, ReportService reports) {
        this.customers = customers;
        this.accounts = accounts;
        this.transactions = transactions;
        this.reports = reports;
    }

    /** Manager export: every customer, account and transaction. */
    @Transactional(readOnly = true)
    public List<Table> allData(LocalDate from, LocalDate to) {
        DateRange range = DateRange.of(from, to);
        List<Customer> customerList = customers.findAll(Sort.by("id"));
        List<Account> accountList = accounts.findAll(Sort.by("id"));

        Map<Long, List<Account>> byCustomer = accountList.stream()
                .collect(Collectors.groupingBy(a -> a.getCustomer().getId()));

        List<List<Object>> customerRows = new ArrayList<>();
        for (Customer c : customerList) {
            List<Account> own = byCustomer.getOrDefault(c.getId(), List.of());
            BigDecimal total = own.stream().map(Account::getBalance).reduce(BigDecimal.ZERO, BigDecimal::add);
            customerRows.add(row(c.getId(), c.getFirstName(), c.getLastName(), c.getEmail(), c.getPhone(),
                    own.size(), total, c.getCreatedAt()));
        }

        List<List<Object>> accountRows = new ArrayList<>();
        for (Account a : accountList) {
            accountRows.add(row(a.getId(), a.getAccountNumber(), a.getCustomer().getId(),
                    fullName(a.getCustomer()), a.getBalance(), a.getStatus().name(), a.getCreatedAt()));
        }

        List<List<Object>> txRows = new ArrayList<>();
        for (FinancialTransaction t : transactions.findAll(spec(range, null), NEWEST_FIRST)) {
            Account s = t.getSourceAccount();
            Account d = t.getTargetAccount();
            txRows.add(row(t.getReference(), t.getCreatedAt(), t.getType().name(), t.getStatus().name(),
                    t.getAmount(),
                    s == null ? null : s.getAccountNumber(), s == null ? null : fullName(s.getCustomer()),
                    d == null ? null : d.getAccountNumber(), d == null ? null : fullName(d.getCustomer()),
                    t.getSourceBalanceAfter(), t.getTargetBalanceAfter(),
                    t.getReversalOf() == null ? null : t.getReversalOf().getReference(),
                    t.getDescription(), t.getFailureCode(), t.getFailureReason(), t.getCompletedAt()));
        }

        return List.of(
                new Table("customers", "Müşteriler", List.of("Id", "Ad", "Soyad", "E-posta", "Telefon",
                        "Hesap sayısı", "Toplam bakiye", "Kayıt tarihi"), customerRows),
                new Table("accounts", "Hesaplar", List.of("Id", "Hesap no", "Müşteri id", "Müşteri",
                        "Bakiye", "Durum", "Açılış tarihi"), accountRows),
                new Table("transactions", "İşlemler", List.of("Referans", "Tarih", "Tür", "Durum", "Tutar",
                        "Kaynak hesap", "Kaynak müşteri", "Hedef hesap", "Hedef müşteri",
                        "Kaynak bakiye sonrası", "Hedef bakiye sonrası", "İade edilen işlem",
                        "Açıklama", "Hata kodu", "Hata nedeni", "Tamamlanma"), txRows));
    }

    /** One customer's own accounts and the transactions touching them (counterparty balance is never exported). */
    @Transactional(readOnly = true)
    public List<Table> customerData(Long customerId, LocalDate from, LocalDate to) {
        customers.findById(customerId).orElseThrow(() -> ResourceNotFoundException.customer(customerId));
        DateRange range = DateRange.of(from, to);

        List<Account> own = accounts.findByCustomerIdOrderByIdAsc(customerId);
        Set<Long> ownIds = own.stream().map(Account::getId).collect(Collectors.toSet());

        List<List<Object>> accountRows = new ArrayList<>();
        for (Account a : own) {
            accountRows.add(row(a.getAccountNumber(), a.getBalance(), a.getStatus().name(), a.getCreatedAt()));
        }

        List<List<Object>> txRows = new ArrayList<>();
        List<FinancialTransaction> list = ownIds.isEmpty()
                ? List.of() : transactions.findAll(spec(range, ownIds), NEWEST_FIRST);
        for (FinancialTransaction t : list) {
            Account s = t.getSourceAccount();
            Account d = t.getTargetAccount();
            boolean fromOwn = s != null && ownIds.contains(s.getId());
            boolean toOwn = d != null && ownIds.contains(d.getId());
            String direction = fromOwn && toOwn ? "İç transfer" : fromOwn ? "Çıkış" : "Giriş";
            BigDecimal balanceAfter = fromOwn ? t.getSourceBalanceAfter() : t.getTargetBalanceAfter();
            txRows.add(row(t.getReference(), t.getCreatedAt(), t.getType().name(), direction,
                    t.getStatus().name(), t.getAmount(),
                    s == null ? null : s.getAccountNumber(), d == null ? null : d.getAccountNumber(),
                    balanceAfter, t.getDescription(), t.getFailureCode()));
        }

        return List.of(
                new Table("accounts", "Hesaplarım", List.of("Hesap no", "Bakiye", "Durum", "Açılış tarihi"),
                        accountRows),
                new Table("transactions", "İşlemlerim", List.of("Referans", "Tarih", "Tür", "Yön", "Durum",
                        "Tutar", "Kaynak hesap", "Hedef hesap", "Bakiye (işlem sonrası)", "Açıklama",
                        "Hata kodu"), txRows));
    }
        /** Same data the Reports screen shows, so the file always equals what the user sees. */
        @Transactional(readOnly = true)
    public List<Table> reportData(boolean manager, ReportPeriod period, Long accountId,
                                  LocalDate from, LocalDate to) {
        DateRange range = DateRange.of(from, to);
        List<Table> tables = new ArrayList<>();

        if (manager) {
            TransactionSummaryResponse s = reports.summary(from, to);
            tables.add(new Table("summary", "Genel özet", List.of("Alan", "Değer"), List.of(
                    row("Başlangıç", s.from()), row("Bitiş", s.to()),
                    row("Toplam giriş", s.totalInflow()), row("Toplam çıkış", s.totalOutflow()),
                    row("Net akış", s.netFlow()), row("Transfer hacmi", s.totalTransferVolume()),
                    row("Başarılı", s.successCount()), row("Başarısız", s.failedCount()),
                    row("Bekleyen", s.pendingCount()))));

            PeriodReportResponse p = reports.periodic(period, from, to);
            List<List<Object>> periodRows = new ArrayList<>();
            for (PeriodReportResponse.Entry e : p.entries()) {
                periodRows.add(row(e.periodStart(), e.totalInflow(), e.totalOutflow(), e.totalTransferVolume(),
                        e.successCount(), e.failedCount(), e.pendingCount()));
            }
            tables.add(new Table("periodic", "Dönemsel rapor (" + period + ")",
                    List.of("Dönem başı", "Giriş", "Çıkış", "Transfer", "Başarılı", "Başarısız", "Bekleyen"),
                    periodRows));
        }

        if (accountId != null) {
            AccountMovementReportResponse m = reports.accountMovement(accountId, from, to);
            tables.add(new Table("movement", "Hesap özeti " + m.accountNumber(), List.of("Alan", "Değer"),
                    List.of(row("Hesap no", m.accountNumber()), row("Güncel bakiye", m.currentBalance()),
                            row("Toplam alacak", m.totalCredited()), row("Toplam borç", m.totalDebited()),
                            row("Net hareket", m.netMovement()), row("Başarılı", m.successCount()),
                            row("Başarısız", m.failedCount()))));

            List<List<Object>> txRows = new ArrayList<>();
            for (FinancialTransaction t : transactions.findAll(spec(range, Set.of(accountId)), NEWEST_FIRST)) {
                boolean outgoing = t.getSourceAccount() != null && accountId.equals(t.getSourceAccount().getId());
                txRows.add(row(t.getReference(), t.getCreatedAt(), t.getType().name(),
                        outgoing ? "Çıkış" : "Giriş", t.getStatus().name(), t.getAmount()));
            }
            tables.add(new Table("transactions", "Hesap hareketleri",
                    List.of("İşlem no", "Tarih", "Tür", "Yön", "Durum", "Tutar"), txRows));
        }
        return tables;
    }
    /** accountIds == null: all transactions; otherwise those where one of the accounts is source or target. */
    private static Specification<FinancialTransaction> spec(DateRange range, Collection<Long> accountIds) {
        return (root, query, cb) -> {
            root.fetch("sourceAccount", JoinType.LEFT).fetch("customer", JoinType.LEFT);
            root.fetch("targetAccount", JoinType.LEFT).fetch("customer", JoinType.LEFT);
            List<Predicate> p = new ArrayList<>();
            if (range.from() != null) {
                p.add(cb.greaterThanOrEqualTo(root.get("createdAt"), range.from()));
            }
            if (range.toExclusive() != null) {
                p.add(cb.lessThan(root.get("createdAt"), range.toExclusive()));
            }
            if (accountIds != null) {
                p.add(cb.or(root.get("sourceAccount").get("id").in(accountIds),
                        root.get("targetAccount").get("id").in(accountIds)));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
    }

    private static String fullName(Customer c) {
        return c.getFirstName() + " " + c.getLastName();
    }

    /** List.of rejects nulls, so rows are built with a null-friendly helper. */
    private static List<Object> row(Object... cells) {
        return new ArrayList<>(java.util.Arrays.asList(cells));
    }
}