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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class BookingRequestValidationTest {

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

    @Test
    void validRequestPasses() {
        assertThat(invalidFields(new CreateBookingRequest(1L, "alice", "Standup", START, END))).isEmpty();
    }

    @Test
    void maxLengthsAreAccepted() {
        assertThat(invalidFields(new CreateBookingRequest(1L, "o".repeat(100), "t".repeat(200), START, END)))
                .isEmpty();
    }

    static Stream<Arguments> invalidRequests() {
        return Stream.of(
                Arguments.of("null roomId", new CreateBookingRequest(null, "alice", "T", START, END), "roomId"),
                Arguments.of("null organiser", new CreateBookingRequest(1L, null, "T", START, END), "organiser"),
                Arguments.of("blank organiser", new CreateBookingRequest(1L, "  ", "T", START, END), "organiser"),
                Arguments.of("organiser too long",
                        new CreateBookingRequest(1L, "o".repeat(101), "T", START, END), "organiser"),
                Arguments.of("null title", new CreateBookingRequest(1L, "alice", null, START, END), "title"),
                Arguments.of("blank title", new CreateBookingRequest(1L, "alice", "", START, END), "title"),
                Arguments.of("title too long",
                        new CreateBookingRequest(1L, "alice", "t".repeat(201), START, END), "title"),
                Arguments.of("null start", new CreateBookingRequest(1L, "alice", "T", null, END), "start"),
                Arguments.of("null end", new CreateBookingRequest(1L, "alice", "T", START, null), "end"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRequests")
    void invalidRequestIsRejected(String label, CreateBookingRequest request, String field) {
        assertThat(invalidFields(request)).containsExactly(field);
    }
}
