package com.sacumen.roombook.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the application's {@link Clock}. Inject it wherever the current time is needed;
 * never call {@code LocalDateTime.now()} directly. Tests can replace it with {@link Clock#fixed}.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean
    public Clock clock(BookingProperties properties) {
        return Clock.system(properties.zone());
    }
}
