package com.fintransfer.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Bound from {@code app.security.*} (see application.yml). */
@ConfigurationProperties(prefix = "app.security")
public record SecurityProperties(
        String jwtSecret,
        Duration jwtTtl,
        String bootstrapManagerEmail,
        String bootstrapManagerPassword) {
}
