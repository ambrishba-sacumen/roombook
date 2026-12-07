package com.sacumen.roombook.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class ClockConfigTest {

    @Configuration
    @EnableConfigurationProperties(BookingProperties.class)
    static class Props {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Props.class, ClockConfig.class)
            .withPropertyValues(
                    "roombook.open-time=09:00",
                    "roombook.close-time=19:00",
                    "roombook.min-duration=15m",
                    "roombook.max-duration=4h");

    @Test
    void clockUsesConfiguredZone() {
        runner.withPropertyValues("roombook.zone=Asia/Kolkata")
                .run(ctx -> assertThat(ctx.getBean(Clock.class).getZone()).isEqualTo(ZoneId.of("Asia/Kolkata")));
    }

    @Test
    void clockFollowsZoneChanges() {
        runner.withPropertyValues("roombook.zone=Europe/London")
                .run(ctx -> assertThat(ctx.getBean(Clock.class).getZone()).isEqualTo(ZoneId.of("Europe/London")));
    }
}
