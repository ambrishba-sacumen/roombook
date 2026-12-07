package com.sacumen.roombook.room.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class RoomRequestValidationTest {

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
                .collect(java.util.stream.Collectors.toSet());
    }

    @Test
    void validCreateRequestPasses() {
        assertThat(invalidFields(new CreateRoomRequest("Everest", 8, 3, Set.of("TV")))).isEmpty();
    }

    @Test
    void floorAndEquipmentAreOptional() {
        assertThat(invalidFields(new CreateRoomRequest("Everest", 8, null, null))).isEmpty();
    }

    static Stream<Arguments> invalidCreateRequests() {
        return Stream.of(
                Arguments.of("null name", new CreateRoomRequest(null, 8, 3, null), "name"),
                Arguments.of("blank name", new CreateRoomRequest("  ", 8, 3, null), "name"),
                Arguments.of("name too long", new CreateRoomRequest("x".repeat(101), 8, 3, null), "name"),
                Arguments.of("null capacity", new CreateRoomRequest("A", null, 3, null), "capacity"),
                Arguments.of("zero capacity", new CreateRoomRequest("A", 0, 3, null), "capacity"),
                Arguments.of("negative capacity", new CreateRoomRequest("A", -1, 3, null), "capacity"),
                Arguments.of("blank equipment item", new CreateRoomRequest("A", 8, 3, Set.of(" ")), "equipment[]"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidCreateRequests")
    void invalidCreateRequestIsRejected(String label, CreateRoomRequest request, String field) {
        assertThat(invalidFields(request)).anyMatch(path -> path.startsWith(field.replace("[]", "")));
    }

    @Test
    void updateRequestHasSameRules() {
        assertThat(invalidFields(new UpdateRoomRequest("", 0, null, Set.of(""))))
                .anyMatch(p -> p.equals("name"))
                .anyMatch(p -> p.equals("capacity"))
                .anyMatch(p -> p.startsWith("equipment"));
        assertThat(invalidFields(new UpdateRoomRequest("Everest", 4, null, null))).isEmpty();
    }
}
