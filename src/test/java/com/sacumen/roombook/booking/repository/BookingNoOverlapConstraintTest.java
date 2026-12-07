package com.sacumen.roombook.booking.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sacumen.roombook.TestcontainersConfiguration;
import com.sacumen.roombook.booking.entity.Booking;
import com.sacumen.roombook.room.entity.Room;
import com.sacumen.roombook.room.repository.RoomRepository;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;
import com.sacumen.roombook.common.error.GlobalExceptionHandler;
import java.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ProblemDetail;

/**
 * The V3 exclusion constraint on real PostgreSQL, bypassing BookingService on purpose:
 * even if the application check were skipped, the database refuses overlapping CONFIRMED bookings.
 * Each test is rolled back by @DataJpaTest.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class BookingNoOverlapConstraintTest {

    private static final LocalDateTime TEN = LocalDateTime.of(2030, 1, 7, 10, 0);
    private static final LocalDateTime ELEVEN = TEN.plusHours(1);
    private static final LocalDateTime NOW = LocalDateTime.of(2030, 1, 1, 9, 0);

    @Autowired
    BookingRepository bookings;

    @Autowired
    RoomRepository rooms;

    Room room;

    @BeforeEach
    void setUp() {
        room = rooms.saveAndFlush(new Room("Constraint-" + UUID.randomUUID(), 6, 1, Set.of()));
    }

    private Booking booking(Room room, LocalDateTime start, LocalDateTime end) {
        return new Booking(room, "alice", "Meeting", start, end, NOW);
    }

    @Test
    void rejectsOverlappingConfirmedBookingInSameRoom() {
        bookings.saveAndFlush(booking(room, TEN, ELEVEN));

        assertThatThrownBy(() -> bookings.saveAndFlush(booking(room, TEN.plusMinutes(30), ELEVEN.plusMinutes(30))))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("booking_no_overlap")
                // The real exception from PostgreSQL must be recognised by GlobalExceptionHandler as a 409.
                .isInstanceOfSatisfying(DataIntegrityViolationException.class, ex -> {
                    ProblemDetail problem = new GlobalExceptionHandler(Clock.systemUTC()).handleDataIntegrityViolation(ex);
                    assertThat(problem.getStatus()).isEqualTo(409);
                    assertThat(problem.getDetail()).isEqualTo("Room already booked for this time");
                });
    }

    @Test
    void allowsBackToBackBookings() {
        bookings.saveAndFlush(booking(room, TEN, ELEVEN));

        assertThatCode(() -> bookings.saveAndFlush(booking(room, ELEVEN, ELEVEN.plusHours(1))))
                .doesNotThrowAnyException();
    }

    @Test
    void allowsSameSlotInDifferentRoom() {
        Room other = rooms.saveAndFlush(new Room("Constraint-" + UUID.randomUUID(), 6, 1, Set.of()));
        bookings.saveAndFlush(booking(room, TEN, ELEVEN));

        assertThatCode(() -> bookings.saveAndFlush(booking(other, TEN, ELEVEN))).doesNotThrowAnyException();
    }

    @Test
    void cancelledBookingDoesNotBlockTheSlot() {
        Booking first = bookings.saveAndFlush(booking(room, TEN, ELEVEN));
        first.cancel();
        bookings.saveAndFlush(first);

        assertThatCode(() -> bookings.saveAndFlush(booking(room, TEN, ELEVEN))).doesNotThrowAnyException();
    }
}
