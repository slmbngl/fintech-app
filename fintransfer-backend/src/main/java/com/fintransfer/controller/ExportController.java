package com.fintransfer.controller;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;

import com.fintransfer.exception.InvalidRequestException;
import com.fintransfer.service.ExportService;
import com.fintransfer.service.ExportService.Table;
import com.fintransfer.service.TableCsv;
import com.fintransfer.service.TableXlsx;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.fintransfer.enums.ReportPeriod;
import com.fintransfer.security.CurrentUser;
@RestController
@RequestMapping("/api/export")
@Tag(name = "Export", description = "CSV / XLSX downloads (dates inclusive, UTC)")
public class ExportController {

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private static final MediaType CSV = MediaType.parseMediaType("text/csv;charset=UTF-8");

    private final ExportService exportService;

    public ExportController(ExportService exportService) {
        this.exportService = exportService;
    }

    @GetMapping("/all")
    @PreAuthorize("hasRole('MANAGER')")
    @Operation(summary = "Export all customers, accounts and transactions (manager only)",
            description = "format=xlsx: one workbook with 3 sheets. format=csv: needs dataset=customers|accounts|transactions.")
    public ResponseEntity<byte[]> all(
            @RequestParam(defaultValue = "xlsx") String format,
            @RequestParam(required = false) String dataset,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to)
            throws IOException {
        return respond(exportService.allData(from, to), format, dataset, "fintransfer-tum-veriler");
    }

    @GetMapping("/customers/{customerId}")
    @PreAuthorize("hasRole('MANAGER') or @access.ownsCustomer(#customerId)")
    @Operation(summary = "Export one customer's accounts and transactions",
            description = "Customers can only export themselves. format=csv needs dataset=accounts|transactions.")
    public ResponseEntity<byte[]> customer(
            @PathVariable Long customerId,
            @RequestParam(defaultValue = "xlsx") String format,
            @RequestParam(required = false) String dataset,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to)
            throws IOException {
        return respond(exportService.customerData(customerId, from, to), format, dataset,
                "fintransfer-hesap-raporu");
    }

    private ResponseEntity<byte[]> respond(List<Table> tables, String format, String dataset, String baseName)
            throws IOException {
        String stamp = DateTimeFormatter.BASIC_ISO_DATE.format(java.time.LocalDate.now(ZoneOffset.UTC));
        byte[] body;
        MediaType type;
        String filename;
        switch (format.toLowerCase()) {
            case "xlsx" -> {
                body = TableXlsx.toBytes(tables);
                type = XLSX;
                filename = baseName + "-" + stamp + ".xlsx";
            }
            case "csv" -> {
                Table table = tables.stream().filter(t -> t.key().equalsIgnoreCase(String.valueOf(dataset)))
                        .findFirst()
                        .orElseThrow(() -> new InvalidRequestException("format=csv requires dataset="
                                + tables.stream().map(Table::key).toList()));
                body = TableCsv.toBytes(table);
                type = CSV;
                filename = baseName + "-" + table.key() + "-" + stamp + ".csv";
            }
            default -> throw new InvalidRequestException("format must be 'xlsx' or 'csv'");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .cacheControl(CacheControl.noStore())
                .contentType(type)
                .body(body);
    }
        @GetMapping("/report")
    @PreAuthorize("hasRole('MANAGER') or (#accountId != null and @access.ownsAccount(#accountId))")
    @Operation(summary = "Download the Reports screen as XLSX or CSV",
            description = "Manager: summary + periodic (+ account movement when accountId is given). "
                    + "Customer: only the movement report of an own account.")
    public ResponseEntity<byte[]> report(
            @RequestParam(defaultValue = "xlsx") String format,
            @RequestParam(defaultValue = "DAILY") ReportPeriod period,
            @RequestParam(required = false) Long accountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to)
            throws IOException {
        List<Table> tables = exportService.reportData(CurrentUser.isManager(), period, accountId, from, to);
        String stamp = DateTimeFormatter.BASIC_ISO_DATE.format(LocalDate.now(ZoneOffset.UTC));
        return switch (format.toLowerCase()) {
            case "xlsx" -> file(TableXlsx.toBytes(tables), XLSX, "fintransfer-rapor-" + stamp + ".xlsx");
            case "csv" -> file(TableCsv.toBytes(tables), CSV, "fintransfer-rapor-" + stamp + ".csv");
            default -> throw new InvalidRequestException("format must be 'xlsx' or 'csv'");
        };
    }

    private static ResponseEntity<byte[]> file(byte[] body, MediaType type, String filename) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .cacheControl(CacheControl.noStore())
                .contentType(type)
                .body(body);
    }
}