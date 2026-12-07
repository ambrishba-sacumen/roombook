package com.sacumen.roombook.booking.repository;

import com.sacumen.roombook.TestcontainersConfiguration;
import org.springframework.context.annotation.Import;
import static org.assertj.core.api.Assertions.assertThat;

import com.sacumen.roombook.booking.entity.Booking;
import com.sacumen.roombook.room.entity.Room;
import com.sacumen.roombook.room.repository.RoomRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * Runs against a throwaway PostgreSQL 16 container; each test is rolled back by @DataJpaTest.
 * Assertions use contains/doesNotContain where other rows in the database could also match.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class BookingSpecificationsTest {

    private static final LocalDate DAY = LocalDate.of(2031, 3, 10);
    private static final LocalDateTime CREATED = LocalDateTime.of(2031, 1, 1, 9, 0);

    @Autowired
    BookingRepository bookings;

    @Autowired
    RoomRepository rooms;

    Room roomA;
    Room roomB;
    Booking aliceOnDay;
    Booking bobOnDay;
    Booking aliceNextDay;
    Booking aliceOvernightIntoDay;
    Booking bobEndsAtMidnight;

    @BeforeEach
    void setUp() {
        roomA = rooms.save(new Room("Spec-Room-A", 4, null, Set.of()));
        roomB = rooms.save(new Room("Spec-Room-B", 4, null, Set.of()));
        aliceOnDay = save(roomA, "Alice", DAY.atTime(10, 0), DAY.atTime(11, 0));
        bobOnDay = save(roomB, "bob", DAY.atTime(14, 0), DAY.atTime(15, 0));
        aliceNextDay = save(roomA, "alice", DAY.plusDays(1).atTime(10, 0), DAY.plusDays(1).atTime(11, 0));
        aliceOvernightIntoDay = save(roomB, "ALICE", DAY.minusDays(1).atTime(23, 0), DAY.atTime(1, 0));
        bobEndsAtMidnight = save(roomA, "bob", DAY.minusDays(1).atTime(22, 0), DAY.atStartOfDay());
        bookings.flush();
    }

    private Booking save(Room room, String organiser, LocalDateTime start, LocalDateTime end) {
        return bookings.save(new Booking(room, organiser, "Meeting", start, end, CREATED));
    }

    @Test
    void roomIdFilter() {
        assertThat(bookings.findAll(BookingSpecifications.matching(roomA.getId(), null, null)))
                .containsExactlyInAnyOrder(aliceOnDay, aliceNextDay, bobEndsAtMidnight);
    }

    @Test
    void organiserFilterIgnoresCase() {
        assertThat(bookings.findAll(BookingSpecifications.matching(roomA.getId(), "aLiCe", null)))
                .containsExactlyInAnyOrder(aliceOnDay, aliceNextDay);
        assertThat(bookings.findAll(BookingSpecifications.matching(roomB.getId(), "alice", null)))
                .containsExactly(aliceOvernightIntoDay);
    }

    @Test
    void dateFilterMatchesBookingsOverlappingThatDay() {
        assertThat(bookings.findAll(BookingSpecifications.matching(null, null, DAY)))
                .contains(aliceOnDay, bobOnDay, aliceOvernightIntoDay) // overnight booking overlaps 00:00-01:00
                .doesNotContain(aliceNextDay, bobEndsAtMidnight);      // ending at 00:00 does not overlap
    }

    @Test
    void bookingAcrossMidnightAppearsOnBothDays() {
        Room roomC = rooms.save(new Room("Spec-Room-C", 4, null, Set.of()));
        Booking lateNight = save(roomC, "carol", DAY.atTime(23, 30), DAY.plusDays(1).atTime(0, 30));
        bookings.flush();

        assertThat(bookings.findAll(BookingSpecifications.matching(roomC.getId(), null, DAY)))
                .as("day it starts").containsExactly(lateNight);
        assertThat(bookings.findAll(BookingSpecifications.matching(roomC.getId(), null, DAY.plusDays(1))))
                .as("day it ends").containsExactly(lateNight);
        assertThat(bookings.findAll(BookingSpecifications.matching(roomC.getId(), null, DAY.plusDays(2))))
                .as("day after").isEmpty();
    }

    @Test
    void allFiltersCombine() {
        assertThat(bookings.findAll(BookingSpecifications.matching(roomA.getId(), "ALICE", DAY)))
                .containsExactly(aliceOnDay);
    }

    @Test
    void cancelledBookingsAreIncluded() {
        aliceOnDay.cancel();
        bookings.flush();

        assertThat(bookings.findAll(BookingSpecifications.matching(roomA.getId(), "alice", DAY)))
                .containsExactly(aliceOnDay);
    }

    @Test
    void nullAndBlankFiltersAreIgnored() {
        assertThat(bookings.findAll(BookingSpecifications.matching(null, "  ", null)))
                .contains(aliceOnDay, bobOnDay, aliceNextDay, aliceOvernightIntoDay, bobEndsAtMidnight);
    }

    @Test
    void pagingAndSortingApply() {
        Page<Booking> page = bookings.findAll(BookingSpecifications.matching(roomA.getId(), null, null),
                PageRequest.of(0, 2, Sort.by("startTime")));

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).containsExactly(bobEndsAtMidnight, aliceOnDay);
    }
}
