package com.selassies.table.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

// The application reads the time through this bean instead of calling Instant.now() directly,
// so tests can replace it with a fixed clock and time-based rules stay testable.
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
