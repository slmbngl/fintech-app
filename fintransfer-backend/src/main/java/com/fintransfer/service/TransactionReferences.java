package com.fintransfer.service;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/** Generates the unique, human readable reference of a transaction, e.g. {@code TXN-20260115-3F9A1C7B2D4E}. */
final class TransactionReferences {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private TransactionReferences() {
    }

    static String generate(Instant now) {
        String random = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        return "TXN-" + DAY.format(now) + "-" + random;
    }
}
