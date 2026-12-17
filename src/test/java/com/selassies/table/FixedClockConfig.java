package com.selassies.table;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

// Freezes "now" at 2026-12-20 12:00 restaurant time, so tests about past and future bookings
// give the same result whatever day they run on.
@TestConfiguration
public class FixedClockConfig {

    public static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    @Bean
    @Primary
    public Clock fixedClock() {
        return Clock.fixed(NOW, ZoneId.of("Africa/Accra"));
    }
}
