package com.sacumen.roombook.booking.repository;

import com.sacumen.roombook.TestcontainersConfiguration;
import org.springframework.context.annotation.Import;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sacumen.roombook.booking.entity.Booking;
import com.sacumen.roombook.booking.entity.BookingStatus;
import com.sacumen.roombook.room.entity.Room;
import com.sacumen.roombook.room.repository.RoomRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Runs against a throwaway PostgreSQL 16 container (Flyway applies all migrations, Hibernate validates the mapping).
 * Each test is rolled back by @DataJpaTest.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class BookingRepositoryTest {

    private static final LocalDateTime START = LocalDateTime.of(2030, 1, 7, 10, 0);
    private static final LocalDateTime CREATED = LocalDateTime.of(2030, 1, 1, 9, 0);

    @Autowired
    BookingRepository bookings;

    @Autowired
    RoomRepository rooms;

    @Autowired
    EntityManager em;

    @Test
    void savesAndLoadsBookingAsConfirmedWithLazyRoom() {
        Room room = rooms.save(new Room("Booking-Room", 4, null, Set.of()));
        Booking saved = bookings.saveAndFlush(
                new Booking(room, "alice", "Standup", START, START.plusMinutes(30), CREATED));
        em.clear();

        Booking loaded = bookings.findById(saved.getId()).orElseThrow();
        assertThat(loaded.getOrganiser()).isEqualTo("alice");
        assertThat(loaded.getTitle()).isEqualTo("Standup");
        assertThat(loaded.getStartTime()).isEqualTo(START);
        assertThat(loaded.getEndTime()).isEqualTo(START.plusMinutes(30));
        assertThat(loaded.getCreatedAt()).isEqualTo(CREATED);
        assertThat(loaded.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(Hibernate.isInitialized(loaded.getRoom())).isFalse();
        assertThat(loaded.getRoom().getId()).isEqualTo(room.getId());
    }

    @Test
    void statusIsStoredAsItsName() {
        Room room = rooms.save(new Room("Status-Room", 4, null, Set.of()));
        Booking booking = new Booking(room, "bob", "Retro", START, START.plusHours(1), CREATED);
        booking.cancel();
        bookings.saveAndFlush(booking);

        Object stored = em.createNativeQuery("select status from booking where id = :id")
                .setParameter("id", booking.getId())
                .getSingleResult();
        assertThat(stored).isEqualTo("CANCELLED");
    }

    @Test
    void newBookingHasNoSeries() {
        Room room = rooms.save(new Room("Series-None-Room", 4, null, Set.of()));
        Booking saved = bookings.saveAndFlush(new Booking(room, "alice", "One-off", START, START.plusHours(1), CREATED));
        em.clear();

        assertThat(bookings.findById(saved.getId()).orElseThrow().getSeriesId()).isNull();
    }

    @Test
    void seriesIdIsMappedToTheUuidColumn() {
        Room room = rooms.save(new Room("Series-Room", 4, null, Set.of()));
        Booking saved = bookings.saveAndFlush(new Booking(room, "alice", "Weekly", START, START.plusHours(1), CREATED));
        UUID seriesId = UUID.randomUUID();
        // Nothing in the domain sets a series yet, so write the column directly and read it back through JPA.
        em.createNativeQuery("update booking set series_id = :series where id = :id")
                .setParameter("series", seriesId)
                .setParameter("id", saved.getId())
                .executeUpdate();
        em.clear();

        assertThat(bookings.findById(saved.getId()).orElseThrow().getSeriesId()).isEqualTo(seriesId);
    }

    @Test
    void seriesIdColumnIsNullableUuidWithIndex() {
        Object[] column = (Object[]) em.createNativeQuery("""
                select data_type, is_nullable from information_schema.columns
                where table_name = 'booking' and column_name = 'series_id'""").getSingleResult();
        assertThat(column).containsExactly("uuid", "YES");

        Object indexDef = em.createNativeQuery("""
                select indexdef from pg_indexes where tablename = 'booking' and indexname = 'ix_booking_series_id'""")
                .getSingleResult();
        assertThat((String) indexDef).contains("(series_id)");
    }

    /** Existing CONFIRMED booking is [10:00, 11:00) on START's date. */
    @ParameterizedTest(name = "[{0}, {1}) -> overlap={2}")
    @CsvSource({
            "10:00, 11:00, true",   // identical
            "10:15, 10:45, true",   // inside
            "09:00, 12:00, true",   // covers
            "09:30, 10:30, true",   // overlaps start
            "10:30, 11:30, true",   // overlaps end
            "09:00, 10:00, false",  // back-to-back before
            "11:00, 12:00, false",  // back-to-back after
            "08:00, 09:00, false",  // entirely before
            "12:00, 13:00, false"   // entirely after
    })
    void existsOverlapMatrix(LocalTime from, LocalTime to, boolean expected) {
        Room room = rooms.save(new Room("Overlap-Room", 4, null, Set.of()));
        bookings.saveAndFlush(new Booking(room, "alice", "Existing", START, START.plusHours(1), CREATED));

        boolean overlap = bookings.existsOverlap(room.getId(),
                START.toLocalDate().atTime(from), START.toLocalDate().atTime(to));

        assertThat(overlap).isEqualTo(expected);
    }

    @Test
    void cancelledBookingDoesNotOverlap() {
        Room room = rooms.save(new Room("Cancelled-Room", 4, null, Set.of()));
        Booking cancelled = new Booking(room, "alice", "Gone", START, START.plusHours(1), CREATED);
        cancelled.cancel();
        bookings.saveAndFlush(cancelled);

        assertThat(bookings.existsOverlap(room.getId(), START, START.plusHours(1))).isFalse();
    }

    @Test
    void bookingInAnotherRoomDoesNotOverlap() {
        Room booked = rooms.save(new Room("Booked-Room", 4, null, Set.of()));
        Room other = rooms.save(new Room("Other-Room", 4, null, Set.of()));
        bookings.saveAndFlush(new Booking(booked, "alice", "Busy", START, START.plusHours(1), CREATED));

        assertThat(bookings.existsOverlap(other.getId(), START, START.plusHours(1))).isFalse();
    }

    @Test
    void endNotAfterStartIsRejectedByDatabase() {
        Room room = rooms.save(new Room("Check-Room", 4, null, Set.of()));

        assertThatThrownBy(() -> bookings.saveAndFlush(
                new Booking(room, "carol", "Zero length", START, START, CREATED)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
