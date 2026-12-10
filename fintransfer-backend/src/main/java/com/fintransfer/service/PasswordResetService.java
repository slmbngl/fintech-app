package com.fintransfer.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import com.fintransfer.entity.AppUser;
import com.fintransfer.entity.PasswordResetToken;
import com.fintransfer.enums.UserRole;
import com.fintransfer.exception.InvalidResetTokenException;
import com.fintransfer.exception.PhoneCheckFailedException;
import com.fintransfer.repository.CustomerRepository;
import com.fintransfer.repository.PasswordResetTokenRepository;
import com.fintransfer.repository.UserRepository;
import com.fintransfer.security.PasswordResetProperties;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Forgot password" flow: request a one-time link, then set a new password with it.
 * The token is 256 random bits, only its SHA-256 hash is stored, it is valid for a short time and works once.
 * Customers with a phone number on file must also give its last 4 digits (second factor next to the e-mail
 * link); account managers have no phone on file and only need the link.
 */
@Service
public class PasswordResetService {

    private static final int TOKEN_BYTES = 32;
    private static final int PHONE_DIGITS = 4;
    /** Wrong phone answers a link tolerates; 10^4 possible answers must not be guessable. */
    static final int MAX_PHONE_ATTEMPTS = 3;

    private final UserRepository userRepository;
    private final CustomerRepository customerRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetNotifier notifier;
    private final PasswordResetProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public PasswordResetService(UserRepository userRepository, CustomerRepository customerRepository,
                                PasswordResetTokenRepository tokenRepository, PasswordEncoder passwordEncoder,
                                PasswordResetNotifier notifier, PasswordResetProperties properties, Clock clock) {
        this.userRepository = userRepository;
        this.customerRepository = customerRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.notifier = notifier;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Sends a reset link when the email belongs to an enabled login. Returns normally either way, so the
     * caller cannot find out which emails are registered.
     */
    @Transactional
    public void requestReset(String email) {
        userRepository.findByEmailIgnoreCase(email.trim()).filter(AppUser::isEnabled).ifPresent(user -> {
            Instant now = clock.instant();
            tokenRepository.invalidateOpenTokens(user.getId(), now);

            String rawToken = newToken();
            Instant expiresAt = now.plus(properties.tokenTtl());
            tokenRepository.save(new PasswordResetToken(user.getId(), hash(rawToken), expiresAt, now));

            String link = properties.frontendBaseUrl() + "/reset-password?token=" + rawToken;
            notifier.sendResetLink(user.getEmail(), link, expiresAt);
        });
    }

    /** For the reset page: is the link still usable, and must it ask for the phone digits? */
    @Transactional(readOnly = true)
    public boolean requiresPhoneCheck(String rawToken) {
        PasswordResetToken token = usableToken(rawToken);
        return phoneDigitsOf(userOf(token)) != null;
    }

    /**
     * Not rolled back when the phone answer is wrong (PhoneCheckFailedException) or when it burns the link
     * (InvalidResetTokenException): the counted attempt has to be stored.
     */
    @Transactional(noRollbackFor = {PhoneCheckFailedException.class, InvalidResetTokenException.class})
    public void reset(String rawToken, String newPassword, String phoneLast4) {
        Instant now = clock.instant();
        PasswordResetToken token = usableToken(rawToken);
        String expectedDigits = phoneDigitsOf(userOf(token));

        if (expectedDigits != null && !matches(expectedDigits, phoneLast4)) {
            tokenRepository.recordFailedAttempt(token.getId(), now, MAX_PHONE_ATTEMPTS);
            boolean burned = tokenRepository.findById(token.getId())
                    .map(t -> t.getUsedAt() != null).orElse(true);
            throw burned ? new InvalidResetTokenException() : new PhoneCheckFailedException();
        }

        // one UPDATE decides who wins when the same link is submitted twice at the same time
        if (tokenRepository.consume(hash(rawToken.trim()), now) != 1) {
            throw new InvalidResetTokenException();
        }
        AppUser user = userRepository.findById(token.getUserId()).orElseThrow(InvalidResetTokenException::new);
        user.changePassword(passwordEncoder.encode(newPassword));
        tokenRepository.invalidateOpenTokens(user.getId(), now);   // older links of this user die with it
    }

    private PasswordResetToken usableToken(String rawToken) {
        Instant now = clock.instant();
        return tokenRepository.findByTokenHash(hash(rawToken.trim()))
                .filter(t -> t.isUsableAt(now))
                .orElseThrow(InvalidResetTokenException::new);
    }

    private AppUser userOf(PasswordResetToken token) {
        return userRepository.findById(token.getUserId())
                .filter(AppUser::isEnabled)
                .orElseThrow(InvalidResetTokenException::new);
    }

    /** The phone digits to verify, or null when no check applies (manager, or no usable phone on file). */
    private String phoneDigitsOf(AppUser user) {
        if (user.getRole() != UserRole.CUSTOMER || user.getCustomerId() == null) {
            return null;
        }
        return customerRepository.findById(user.getCustomerId())
                .map(c -> c.getPhone())
                .map(PasswordResetService::onlyDigits)
                .filter(digits -> digits.length() >= PHONE_DIGITS)
                .orElse(null);
    }

    private static boolean matches(String phoneDigits, String answer) {
        String given = answer == null ? "" : onlyDigits(answer);
        String expected = phoneDigits.substring(phoneDigits.length() - PHONE_DIGITS);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), given.getBytes(StandardCharsets.UTF_8));
    }

    private static String onlyDigits(String value) {
        return value.replaceAll("\\D", "");
    }

    private String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** SHA-256 as 64 hex characters; public so tests can create tokens with known values. */
    public static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}