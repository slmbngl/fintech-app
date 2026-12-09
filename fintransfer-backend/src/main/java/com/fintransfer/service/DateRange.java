package com.fintransfer.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import com.fintransfer.exception.InvalidRequestException;

/** Inclusive calendar-date range (UTC) converted to an instant range with an exclusive upper bound. */
public record DateRange(Instant from, Instant toExclusive) {

    public static DateRange of(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidRequestException("'from' date must not be after 'to' date");
        }
        return new DateRange(
                from == null ? null : from.atStartOfDay(ZoneOffset.UTC).toInstant(),
                to == null ? null : to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
    }
}
