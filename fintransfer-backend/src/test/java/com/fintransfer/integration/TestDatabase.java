package com.fintransfer.integration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

/**
 * Decides which PostgreSQL the integration tests use, so that nobody has to set environment variables:
 * <ol>
 *   <li>{@code TEST_DB_URL} is set: that database is used as it is (CI, a custom PostgreSQL, ...).</li>
 *   <li>otherwise the PostgreSQL of {@code docker compose up -d postgres} is used if it answers on
 *       localhost ({@code POSTGRES_PORT}, default 5432). The separate database {@code fintransfer_test}
 *       is created on the first run, so the development data in {@code fintransfer} is never touched.</li>
 *   <li>otherwise {@link #resolve()} returns {@code null} and the caller starts a throw-away
 *       container with Testcontainers.</li>
 * </ol>
 */
final class TestDatabase {

    static final String TEST_DB_NAME = "fintransfer_test";

    record Settings(String url, String username, String password) {
    }

    private TestDatabase() {
    }

    /** The database to use, or {@code null} when no ready-made PostgreSQL was found. */
    static Settings resolve() {
        String username = envOrDefault("TEST_DB_USERNAME", "fintransfer");
        String password = envOrDefault("TEST_DB_PASSWORD", "fintransfer");

        String explicitUrl = System.getenv("TEST_DB_URL");
        if (explicitUrl != null && !explicitUrl.isBlank()) {
            return new Settings(explicitUrl, username, password);
        }

        String port = envOrDefault("POSTGRES_PORT", "5432");
        String baseUrl = "jdbc:postgresql://localhost:" + port + "/";
        try {
            ensureDatabase(baseUrl + "postgres", username, password, TEST_DB_NAME);
        } catch (SQLException e) {
            return null;   // not running here (or other credentials): fall back to Testcontainers
        }
        return new Settings(baseUrl + TEST_DB_NAME, username, password);
    }

    private static void ensureDatabase(String maintenanceUrl, String username, String password, String name)
            throws SQLException {
        Properties props = new Properties();
        props.setProperty("user", username);
        props.setProperty("password", password);
        props.setProperty("connectTimeout", "3");
        props.setProperty("loginTimeout", "3");
        try (Connection connection = DriverManager.getConnection(maintenanceUrl, props)) {
            try (PreparedStatement exists =
                         connection.prepareStatement("SELECT 1 FROM pg_database WHERE datname = ?")) {
                exists.setString(1, name);
                try (ResultSet rs = exists.executeQuery()) {
                    if (rs.next()) {
                        return;
                    }
                }
            }
            try (Statement create = connection.createStatement()) {
                create.execute("CREATE DATABASE " + name);   // constant name, never user input
            } catch (SQLException e) {
                if (!"42P04".equals(e.getSQLState())) {      // 42P04: created meanwhile by another JVM
                    throw e;
                }
            }
        }
    }

    private static String envOrDefault(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}