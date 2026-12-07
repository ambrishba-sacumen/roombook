package com.sacumen.roombook.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sacumen.roombook.TestcontainersConfiguration;
import com.sacumen.roombook.booking.dto.BookingResponse;
import com.sacumen.roombook.booking.dto.CreateBookingRequest;
import com.sacumen.roombook.booking.dto.RecurringBookingRequest;
import com.sacumen.roombook.booking.dto.RecurringBookingResponse;
import com.sacumen.roombook.common.error.BookingConflictException;
import com.sacumen.roombook.room.dto.CreateRoomRequest;
import com.sacumen.roombook.room.service.RoomService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.data.domain.Pageable;

/** createWeekly through the real BookingService and PostgreSQL. Each test uses a fresh room. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class BookingWeeklySeriesTest {

    @Autowired
    BookingService bookingService;

    @Autowired
    RoomService roomService;

    @Autowired
    Clock clock;

    Long roomId;
    LocalDateTime start;   // tomorrow 10:00
    LocalDateTime end;     // tomorrow 11:00

    @BeforeEach
    void setUp() {
        roomId = roomService.create(new CreateRoomRequest("Weekly-" + UUID.randomUUID(), 8, 1, Set.of())).id();
        LocalDate tomorrow = LocalDate.now(clock).plusDays(1);
        start = tomorrow.atTime(10, 0);
        end = tomorrow.atTime(11, 0);
    }

    private List<BookingResponse> bookingsInRoom() {
        return bookingService.search(roomId, null, null, Pageable.unpaged()).getContent();
    }

    @Test
    void savesFreeWeeksWithSharedSeriesIdAndReportsTheTakenWeek() {
        // someone already has the third week
        bookingService.create(new CreateBookingRequest(roomId, "bob", "Taken", start.plusWeeks(2), end.plusWeeks(2)));

        RecurringBookingResponse result = bookingService.createWeekly(
                new RecurringBookingRequest(roomId, "alice", "Weekly sync", start, end, 4));

        assertThat(result.created()).extracting(BookingResponse::start)
                .containsExactly(start, start.plusWeeks(1), start.plusWeeks(3));
        assertThat(result.conflicts()).singleElement().satisfies(c -> {
            assertThat(c.start()).isEqualTo(start.plusWeeks(2));
            assertThat(c.reason()).contains("already booked");
        });

        // what is actually stored: 3 series rows sharing the id, plus bob's one-off booking
        List<BookingResponse> stored = bookingsInRoom();
        assertThat(stored).filteredOn(b -> result.seriesId().equals(b.seriesId())).hasSize(3);
        assertThat(stored).filteredOn(b -> b.seriesId() == null).extracting(BookingResponse::organiser)
                .containsExactly("bob");
    }

    @Test
    void whenNoWeekIsFreeNothingIsSaved() {
        bookingService.create(new CreateBookingRequest(roomId, "bob", "Week 1", start, end));
        bookingService.create(new CreateBookingRequest(roomId, "bob", "Week 2", start.plusWeeks(1), end.plusWeeks(1)));

        assertThatThrownBy(() -> bookingService.createWeekly(
                new RecurringBookingRequest(roomId, "alice", "Weekly sync", start, end, 2)))
                .isInstanceOf(BookingConflictException.class)
                .hasMessageStartingWith("No occurrence could be booked");

        assertThat(bookingsInRoom()).hasSize(2).allSatisfy(b -> assertThat(b.seriesId()).isNull());
    }
}
