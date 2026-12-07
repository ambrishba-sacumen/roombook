package com.sacumen.roombook.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sacumen.roombook.TestcontainersConfiguration;
import com.sacumen.roombook.booking.dto.BookingResponse;
import com.sacumen.roombook.booking.dto.CreateBookingRequest;
import com.sacumen.roombook.booking.entity.BookingStatus;
import com.sacumen.roombook.common.error.BookingConflictException;
import com.sacumen.roombook.room.dto.CreateRoomRequest;
import com.sacumen.roombook.room.service.RoomService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * Overlap rules through the real BookingService and PostgreSQL. Each test gets a fresh room with one existing
 * CONFIRMED booking 10:00–11:00 tomorrow, so rows committed by other tests cannot interfere.
 * Intervals are half-open [start, end): touching an existing booking is allowed.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class BookingOverlapMatrixTest {

    @Autowired
    BookingService bookingService;

    @Autowired
    RoomService roomService;

    @Autowired
    Clock clock;

    LocalDate tomorrow;
    Long roomId;
    BookingResponse existing;

    @BeforeEach
    void createRoomWithExistingBooking() {
        tomorrow = LocalDate.now(clock).plusDays(1);
        roomId = newRoom();
        existing = book(roomId, "10:00", "11:00");
    }

    @ParameterizedTest(name = "[{index}] {0}: {1}–{2} → {3}")
    @CsvSource({
            "inside,          10:15, 10:45, conflict",
            "partial left,    09:30, 10:30, conflict",
            "partial right,   10:30, 11:30, conflict",
            "enclosing,       09:00, 12:00, conflict",
            "identical,       10:00, 11:00, conflict",
            "adjacent before, 09:00, 10:00, allowed",
            "adjacent after,  11:00, 12:00, allowed",
    })
    void overlapMatrixAgainstExistingBooking10to11(String caseName, String start, String end, String expected) {
        if (expected.equals("conflict")) {
            assertThatThrownBy(() -> book(roomId, start, end))
                    .isInstanceOf(BookingConflictException.class)
                    .hasMessageContaining("already booked");
        } else {
            BookingResponse created = book(roomId, start, end);
            assertThat(created.status()).isEqualTo(BookingStatus.CONFIRMED);
        }
    }

    @Test
    void overlappingACancelledBookingIsAllowed() {
        bookingService.cancel(existing.id());

        BookingResponse created = book(roomId, "10:30", "11:30");

        assertThat(created.status()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void sameSlotInADifferentRoomIsAllowed() {
        Long otherRoomId = newRoom();

        BookingResponse created = book(otherRoomId, "10:00", "11:00");

        assertThat(created.roomId()).isEqualTo(otherRoomId);
        assertThat(created.status()).isEqualTo(BookingStatus.CONFIRMED);
    }

    private Long newRoom() {
        return roomService.create(new CreateRoomRequest("Matrix-" + UUID.randomUUID(), 8, 1, Set.of())).id();
    }

    private BookingResponse book(Long room, String start, String end) {
        return bookingService.create(new CreateBookingRequest(room, "alice", "Meeting", at(start), at(end)));
    }

    private LocalDateTime at(String time) {
        return tomorrow.atTime(LocalTime.parse(time));
    }
}
