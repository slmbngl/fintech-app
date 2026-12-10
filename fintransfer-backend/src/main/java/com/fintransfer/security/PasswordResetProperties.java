package com.fintransfer.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Bound from {@code app.password-reset.*} (see application.yml). */
@ConfigurationProperties(prefix = "app.password-reset")
public record PasswordResetProperties(
        /** How long a reset link stays valid. */
        Duration tokenTtl,
        /** Address of the web app; the link in the message is {@code <frontendBaseUrl>/reset-password?token=...}. */
        String frontendBaseUrl) {
}