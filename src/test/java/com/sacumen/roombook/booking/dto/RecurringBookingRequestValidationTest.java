package com.sacumen.roombook.booking.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class RecurringBookingRequestValidationTest {

    private static final LocalDateTime START = LocalDateTime.of(2030, 1, 7, 10, 0);
    private static final LocalDateTime END = START.plusHours(1);

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    private static Set<String> invalidFields(Object request) {
        return validator.validate(request).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .collect(Collectors.toSet());
    }

    private static RecurringBookingRequest withWeeks(Integer weeks) {
        return new RecurringBookingRequest(1L, "alice", "Weekly sync", START, END, weeks);
    }

    @ParameterizedTest(name = "weeks={0} is valid")
    @ValueSource(ints = {2, 6, 12})
    void weeksWithinRangeIsValid(int weeks) {
        assertThat(invalidFields(withWeeks(weeks))).isEmpty();
    }

    @ParameterizedTest(name = "weeks={0} is rejected")
    @ValueSource(ints = {-1, 0, 1, 13, 52})
    void weeksOutsideRangeIsRejected(int weeks) {
        assertThat(invalidFields(withWeeks(weeks))).containsExactly("weeks");
    }

    static Stream<Arguments> invalidRequests() {
        return Stream.of(
                Arguments.of("null weeks", withWeeks(null), "weeks"),
                Arguments.of("null roomId", new RecurringBookingRequest(null, "alice", "T", START, END, 4), "roomId"),
                Arguments.of("blank organiser", new RecurringBookingRequest(1L, " ", "T", START, END, 4), "organiser"),
                Arguments.of("organiser too long",
                        new RecurringBookingRequest(1L, "o".repeat(101), "T", START, END, 4), "organiser"),
                Arguments.of("blank title", new RecurringBookingRequest(1L, "alice", "", START, END, 4), "title"),
                Arguments.of("title too long",
                        new RecurringBookingRequest(1L, "alice", "t".repeat(201), START, END, 4), "title"),
                Arguments.of("null start", new RecurringBookingRequest(1L, "alice", "T", null, END, 4), "start"),
                Arguments.of("null end", new RecurringBookingRequest(1L, "alice", "T", START, null, 4), "end"));
    }

    @ParameterizedTest(name = "{0} -> {2}")
    @MethodSource("invalidRequests")
    void invalidFieldIsReported(String description, RecurringBookingRequest request, String field) {
        assertThat(invalidFields(request)).containsExactly(field);
    }
}
