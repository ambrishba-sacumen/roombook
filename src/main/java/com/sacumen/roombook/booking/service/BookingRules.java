package com.sacumen.roombook.booking.service;

import com.sacumen.roombook.common.error.BookingRuleViolationException;
import com.sacumen.roombook.config.BookingProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.springframework.stereotype.Component;

/**
 * Checks a requested booking interval [start, end) against the business rules in {@link BookingProperties}.
 * Times are local times in the business zone (the injected {@link Clock} is in that zone).
 */
@Component
public class BookingRules {

    private final BookingProperties properties;
    private final Clock clock;

    public BookingRules(BookingProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /** @throws BookingRuleViolationException describing the first rule the interval breaks */
    public void validate(LocalDateTime start, LocalDateTime end) {
        if (!end.isAfter(start)) {
            throw new BookingRuleViolationException(
                    "Booking end (" + end + ") must be after its start (" + start + ")");
        }

        Duration duration = Duration.between(start, end);
        if (duration.compareTo(properties.minDuration()) < 0) {
            throw new BookingRuleViolationException("Booking must last at least "
                    + minutes(properties.minDuration()) + ", was " + minutes(duration));
        }
        if (duration.compareTo(properties.maxDuration()) > 0) {
            throw new BookingRuleViolationException("Booking must last at most "
                    + minutes(properties.maxDuration()) + ", was " + minutes(duration));
        }

        if (!start.toLocalDate().equals(end.toLocalDate())) {
            throw new BookingRuleViolationException("Booking must start and end on the same day");
        }

        LocalTime open = properties.openTime();
        LocalTime close = properties.closeTime();
        if (start.toLocalTime().isBefore(open) || end.toLocalTime().isAfter(close)) {
            throw new BookingRuleViolationException(
                    "Booking must be within business hours " + open + "–" + close);
        }

        LocalDateTime now = LocalDateTime.now(clock);
        if (start.isBefore(now)) {
            throw new BookingRuleViolationException("Booking cannot start in the past (now is " + now + ")");
        }
    }

    private static String minutes(Duration duration) {
        return duration.toMinutes() + " minutes";
    }
}
