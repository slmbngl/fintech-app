package com.fintransfer.service;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Development notifier: prints the link to the backend console instead of sending a mail. */
@Component
public class LoggingPasswordResetNotifier implements PasswordResetNotifier {

    private static final Logger log = LoggerFactory.getLogger(LoggingPasswordResetNotifier.class);

    @Override
    public void sendResetLink(String email, String link, Instant expiresAt) {
        log.info("PASSWORD RESET LINK for {} (valid until {}): {}", email, expiresAt, link);
    }
}