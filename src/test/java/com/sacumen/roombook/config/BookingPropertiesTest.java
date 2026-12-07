package com.sacumen.roombook.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

class BookingPropertiesTest {

    @Configuration
    @EnableConfigurationProperties(BookingProperties.class)
    static class Config {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(Config.class);

    @Test
    void bindsValues() {
        runner.withPropertyValues(
                        "roombook.open-time=09:00",
                        "roombook.close-time=19:00",
                        "roombook.min-duration=15m",
                        "roombook.max-duration=4h",
                        "roombook.zone=Asia/Kolkata")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    BookingProperties p = ctx.getBean(BookingProperties.class);
                    assertThat(p.openTime()).isEqualTo(LocalTime.of(9, 0));
                    assertThat(p.closeTime()).isEqualTo(LocalTime.of(19, 0));
                    assertThat(p.minDuration()).isEqualTo(Duration.ofMinutes(15));
                    assertThat(p.maxDuration()).isEqualTo(Duration.ofHours(4));
                    assertThat(p.zone()).isEqualTo(ZoneId.of("Asia/Kolkata"));
                });
    }

    @Test
    void failsWhenAValueIsMissing() {
        runner.withPropertyValues(
                        "roombook.open-time=09:00",
                        "roombook.close-time=19:00",
                        "roombook.min-duration=15m",
                        "roombook.max-duration=4h")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void failsWhenOpenTimeIsNotBeforeCloseTime() {
        runner.withPropertyValues(
                        "roombook.open-time=19:00",
                        "roombook.close-time=09:00",
                        "roombook.min-duration=15m",
                        "roombook.max-duration=4h",
                        "roombook.zone=Asia/Kolkata")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void failsWhenMinDurationExceedsMaxDuration() {
        runner.withPropertyValues(
                        "roombook.open-time=09:00",
                        "roombook.close-time=19:00",
                        "roombook.min-duration=5h",
                        "roombook.max-duration=4h",
                        "roombook.zone=Asia/Kolkata")
                .run(ctx -> assertThat(ctx).hasFailed());
    }
}
