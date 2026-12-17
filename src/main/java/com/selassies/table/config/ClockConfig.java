package com.selassies.table.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

// Injected so tests can fix "now". Uses the restaurant's zone, so "in the past" follows the
// restaurant's clock, not the server's.
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock(@Value("${restaurant.time-zone}") String timeZone) {
        return Clock.system(ZoneId.of(timeZone));
    }
}
