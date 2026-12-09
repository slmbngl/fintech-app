package com.fintransfer.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import com.fintransfer.enums.ReportPeriod;
import com.fintransfer.enums.TransactionStatus;
import com.fintransfer.enums.TransactionType;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Aggregate queries for reporting. Plain SQL is used on purpose: GROUP BY / FILTER / date_trunc are
 * clearer and faster in SQL than in JPQL, and the results are simple value records.
 *
 * <p>Definitions (SUCCESS transactions only): <b>inflow</b> = money entering the system (no source account,
 * e.g. deposits), <b>outflow</b> = money leaving it (no target account, e.g. withdrawals), <b>transfer
 * volume</b> = money moved between two accounts (neither inflow nor outflow).
 */
@Repository
public class ReportRepository {

    private static final String AGGREGATES = """
            COALESCE(SUM(amount) FILTER (WHERE status = 'SUCCESS' AND source_account_id IS NULL), 0) AS inflow,
            COALESCE(SUM(amount) FILTER (WHERE status = 'SUCCESS' AND target_account_id IS NULL), 0) AS outflow,
            COALESCE(SUM(amount) FILTER (WHERE status = 'SUCCESS' AND source_account_id IS NOT NULL
                                           AND target_account_id IS NOT NULL), 0) AS transfer_volume,
            COUNT(*) FILTER (WHERE status = 'SUCCESS') AS success_count,
            COUNT(*) FILTER (WHERE status = 'FAILED')  AS failed_count,
            COUNT(*) FILTER (WHERE status = 'PENDING') AS pending_count
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public ReportRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Totals(BigDecimal inflow, BigDecimal outflow, BigDecimal transferVolume,
                         long successCount, long failedCount, long pendingCount) {
    }

    public record PeriodTotals(String periodStart, Totals totals) {
    }

    public record MovementRow(TransactionType type, String direction, TransactionStatus status,
                              long count, BigDecimal totalAmount) {
    }

    public Totals summary(Instant from, Instant toExclusive) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String where = where(params, from, toExclusive, List.of());
        String sql = "SELECT " + AGGREGATES + " FROM transactions" + where;
        return jdbc.queryForObject(sql, params, (rs, rowNum) -> mapTotals(rs));
    }

    public List<PeriodTotals> periodic(ReportPeriod period, Instant from, Instant toExclusive) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String where = where(params, from, toExclusive, List.of());
        // period.sqlUnit() is an enum constant, not user input.
        String bucket = "date_trunc('" + period.sqlUnit() + "', created_at AT TIME ZONE 'UTC')";
        String sql = "SELECT to_char(" + bucket + ", 'YYYY-MM-DD') AS period_start, " + AGGREGATES
                + " FROM transactions" + where + " GROUP BY 1 ORDER BY 1";
        return jdbc.query(sql, params,
                (rs, rowNum) -> new PeriodTotals(rs.getString("period_start"), mapTotals(rs)));
    }

    public List<MovementRow> accountMovement(Long accountId, Instant from, Instant toExclusive) {
        MapSqlParameterSource params = new MapSqlParameterSource("accountId", accountId);
        String where = where(params, from, toExclusive,
                List.of("(source_account_id = :accountId OR target_account_id = :accountId)"));
        String sql = """
                SELECT type,
                       CASE WHEN target_account_id = :accountId THEN 'IN' ELSE 'OUT' END AS direction,
                       status,
                       COUNT(*) AS cnt,
                       COALESCE(SUM(amount), 0) AS total
                FROM transactions""" + where + " GROUP BY type, direction, status ORDER BY type, direction, status";
        return jdbc.query(sql, params, (rs, rowNum) -> new MovementRow(
                TransactionType.valueOf(rs.getString("type")),
                rs.getString("direction"),
                TransactionStatus.valueOf(rs.getString("status")),
                rs.getLong("cnt"),
                rs.getBigDecimal("total")));
    }

    private static Totals mapTotals(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Totals(
                rs.getBigDecimal("inflow"),
                rs.getBigDecimal("outflow"),
                rs.getBigDecimal("transfer_volume"),
                rs.getLong("success_count"),
                rs.getLong("failed_count"),
                rs.getLong("pending_count"));
    }

    private static String where(MapSqlParameterSource params, Instant from, Instant toExclusive,
                                List<String> baseConditions) {
        List<String> conditions = new ArrayList<>(baseConditions);
        if (from != null) {
            conditions.add("created_at >= :from");
            params.addValue("from", OffsetDateTime.ofInstant(from, ZoneOffset.UTC));
        }
        if (toExclusive != null) {
            conditions.add("created_at < :toExclusive");
            params.addValue("toExclusive", OffsetDateTime.ofInstant(toExclusive, ZoneOffset.UTC));
        }
        return conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
    }
}
