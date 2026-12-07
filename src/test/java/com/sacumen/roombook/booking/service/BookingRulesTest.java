package com.sacumen.roombook.booking.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sacumen.roombook.common.error.BookingRuleViolationException;
import com.sacumen.roombook.config.BookingProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Plain JUnit (no Spring): BookingRules built by hand with test properties and a fixed clock. */
class BookingRulesTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    // now = 2026-12-05T08:00 in Asia/Kolkata
    private static final Clock CLOCK = Clock.fixed(
            ZonedDateTime.of(2026, 12, 5, 8, 0, 0, 0, ZONE).toInstant(), ZONE);
    private static final BookingProperties PROPERTIES = new BookingProperties(
            LocalTime.of(9, 0), LocalTime.of(19, 0), Duration.ofMinutes(15), Duration.ofHours(4), ZONE);

    private static final LocalDate TODAY = LocalDate.now(CLOCK);
    private static final LocalDate TOMORROW = TODAY.plusDays(1);
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);

    private final BookingRules rules = new BookingRules(PROPERTIES, CLOCK);

    private static LocalDateTime at(LocalDate day, int hour, int minute) {
        return day.atTime(hour, minute);
    }

    static Stream<Arguments> validIntervals() {
        return Stream.of(
                Arguments.of("09:00–10:00 (starts at open)", at(TOMORROW, 9, 0), at(TOMORROW, 10, 0)),
                Arguments.of("18:00–19:00 (ends at close)", at(TOMORROW, 18, 0), at(TOMORROW, 19, 0)),
                Arguments.of("exactly 15 min", at(TOMORROW, 10, 0), at(TOMORROW, 10, 15)),
                Arguments.of("exactly 4 h", at(TOMORROW, 10, 0), at(TOMORROW, 14, 0)));
    }

    @ParameterizedTest(name = "[{index}] {0} is allowed")
    @MethodSource("validIntervals")
    void acceptsValidIntervals(String description, LocalDateTime start, LocalDateTime end) {
        assertThatCode(() -> rules.validate(start, end)).doesNotThrowAnyException();
    }

    static Stream<Arguments> invalidIntervals() {
        return Stream.of(
                Arguments.of("14 min", at(TOMORROW, 10, 0), at(TOMORROW, 10, 14),
                        "at least 15 minutes"),
                Arguments.of("4 h 1 min", at(TOMORROW, 10, 0), at(TOMORROW, 14, 1),
                        "at most 240 minutes"),
                Arguments.of("start 08:59", at(TOMORROW, 8, 59), at(TOMORROW, 10, 0),
                        "business hours 09:00–19:00"),
                Arguments.of("end 19:01", at(TOMORROW, 18, 0), at(TOMORROW, 19, 1),
                        "business hours 09:00–19:00"),
                Arguments.of("end before start", at(TOMORROW, 11, 0), at(TOMORROW, 10, 0),
                        "must be after its start"),
                Arguments.of("end equals start", at(TOMORROW, 10, 0), at(TOMORROW, 10, 0),
                        "must be after its start"),
                Arguments.of("crosses midnight", at(TOMORROW, 23, 30), at(TOMORROW.plusDays(1), 0, 30),
                        "same day"),
                Arguments.of("start in the past (yesterday)", at(YESTERDAY, 10, 0), at(YESTERDAY, 11, 0),
                        "cannot start in the past"));
    }

    @ParameterizedTest(name = "[{index}] {0} is rejected")
    @MethodSource("invalidIntervals")
    void rejectsInvalidIntervals(String description, LocalDateTime start, LocalDateTime end, String expectedMessage) {
        assertThatThrownBy(() -> rules.validate(start, end))
                .isInstanceOf(BookingRuleViolationException.class)
                .hasMessageContaining(expectedMessage);
    }
}
