package com.selassies.table.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

// The application reads the time through this bean instead of calling Instant.now() directly,
// so tests can replace it with a fixed clock and time-based rules stay testable.
// The clock runs in the restaurant's time zone, so "is this booking in the past?" is judged by the
// restaurant's wall clock, not by wherever the server happens to run.
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock(@Value("${restaurant.time-zone}") String timeZone) {
        return Clock.system(ZoneId.of(timeZone));
    }
}
