package com.fintransfer.service;

import java.time.Instant;

/**
 * Delivers a password reset link to its owner. The service does not care how: development logs the link,
 * a production setup would provide an implementation that sends an e-mail (SMTP, SES, ...) and replace the
 * logging one.
 */
public interface PasswordResetNotifier {

    void sendResetLink(String email, String link, Instant expiresAt);
}