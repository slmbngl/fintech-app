package com.fintransfer.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ClockConfig {

    /** Injected wherever "now" is needed so time can be controlled in tests. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
