package com.sacumen.roombook.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Booking business rules, bound from {@code roombook.*} in application.yml.
 *
 * @param openTime    earliest time a booking may start (inclusive), in {@link #zone()}
 * @param closeTime   latest time a booking may end (inclusive), in {@link #zone()}
 * @param minDuration shortest allowed booking
 * @param maxDuration longest allowed booking
 * @param zone        time zone in which business hours are interpreted
 */
@Validated
@ConfigurationProperties(prefix = "roombook")
public record BookingProperties(
        @NotNull LocalTime openTime,
        @NotNull LocalTime closeTime,
        @NotNull Duration minDuration,
        @NotNull Duration maxDuration,
        @NotNull ZoneId zone) {

    public BookingProperties {
        if (openTime != null && closeTime != null && !openTime.isBefore(closeTime)) {
            throw new IllegalArgumentException(
                    "roombook.open-time (" + openTime + ") must be before roombook.close-time (" + closeTime + ")");
        }
        if (minDuration != null && maxDuration != null) {
            if (minDuration.isNegative() || minDuration.isZero()) {
                throw new IllegalArgumentException("roombook.min-duration must be positive, was " + minDuration);
            }
            if (minDuration.compareTo(maxDuration) > 0) {
                throw new IllegalArgumentException(
                        "roombook.min-duration (" + minDuration + ") must not exceed roombook.max-duration (" + maxDuration + ")");
            }
        }
    }
}
