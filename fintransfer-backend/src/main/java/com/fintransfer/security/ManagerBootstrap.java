package com.fintransfer.security;

import java.time.Clock;
import java.util.Locale;

import com.fintransfer.entity.AppUser;
import com.fintransfer.enums.UserRole;
import com.fintransfer.repository.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Creates the first account manager on startup when none exists, so the system can be logged into. */
@Component
public class ManagerBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ManagerBootstrap.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SecurityProperties properties;
    private final Clock clock;

    public ManagerBootstrap(UserRepository userRepository, PasswordEncoder passwordEncoder,
                            SecurityProperties properties, Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (userRepository.existsByRole(UserRole.MANAGER)) {
            return;
        }
        String email = properties.bootstrapManagerEmail().trim().toLowerCase(Locale.ROOT);
        userRepository.save(AppUser.manager(email, passwordEncoder.encode(properties.bootstrapManagerPassword()),
                clock.instant()));
        log.warn("No account manager existed: created '{}'. Change MANAGER_EMAIL / MANAGER_PASSWORD for real use.",
                email);
    }
}
