package com.sacumen.roombook.room.repository;

import com.sacumen.roombook.TestcontainersConfiguration;
import org.springframework.context.annotation.Import;
import com.sacumen.roombook.room.entity.Room;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sacumen.roombook.booking.entity.Booking;
import com.sacumen.roombook.booking.repository.BookingRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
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
class RoomRepositoryTest {

    private static final LocalDateTime TEN = LocalDateTime.of(2030, 1, 7, 10, 0);
    private static final LocalDateTime ELEVEN = TEN.plusHours(1);
    private static final LocalDateTime CREATED = LocalDateTime.of(2030, 1, 1, 9, 0);

    @Autowired
    BookingRepository bookings;

    // ---------- findAvailable: every test asks for [10:00, 11:00) ----------

    /** Unique per test (JUnit creates a new instance per test): hides rooms committed by other test classes. */
    private final String prefix = "Avail-" + UUID.randomUUID() + "-";

    private Room room(String name, int capacity) {
        return rooms.save(new Room(prefix + name, capacity, null, Set.of()));
    }

    private Booking book(Room room, LocalDateTime start, LocalDateTime end) {
        return bookings.save(new Booking(room, "alice", "Meeting", start, end, CREATED));
    }

    /** Names (without prefix) of this test's rooms that findAvailable returns for 10:00–11:00, in result order. */
    private List<String> availableNames(int capacity) {
        bookings.flush();
        return rooms.findAvailable(TEN, ELEVEN, capacity).stream()
                .map(Room::getName)
                .filter(name -> name.startsWith(prefix))
                .map(name -> name.substring(prefix.length()))
                .toList();
    }

    @Test
    void findAvailableExcludesRoomWithOverlappingBooking() {
        Room busy = room("busy", 6);
        room("free", 6);
        book(busy, TEN.plusMinutes(30), ELEVEN.plusMinutes(30));   // 10:30–11:30 overlaps 10:00–11:00

        assertThat(availableNames(1)).containsExactly("free");
    }

    @Test
    void findAvailableIncludesRoomWithOnlyAdjacentBookings() {
        Room adjacent = room("adjacent", 6);
        book(adjacent, TEN.minusHours(1), TEN);        // 09:00–10:00 ends exactly at start
        book(adjacent, ELEVEN, ELEVEN.plusHours(1));   // 11:00–12:00 starts exactly at end

        assertThat(availableNames(1)).containsExactly("adjacent");
    }

    @Test
    void findAvailableIncludesRoomWhoseOverlappingBookingIsCancelled() {
        Room room = room("cancelled-booking", 6);
        book(room, TEN, ELEVEN).cancel();              // same slot, but CANCELLED

        assertThat(availableNames(1)).containsExactly("cancelled-booking");
    }

    @Test
    void findAvailableExcludesInactiveRooms() {
        room("inactive", 6).deactivate();
        room("active", 6);

        assertThat(availableNames(1)).containsExactly("active");
    }

    @Test
    void findAvailableExcludesRoomsThatAreTooSmall() {
        room("five-seats", 5);
        room("six-seats", 6);                          // exactly the requested capacity: included
        room("seven-seats", 7);

        assertThat(availableNames(6)).containsExactly("six-seats", "seven-seats");
    }

    @Test
    void findAvailableSortsSmallestFirstThenByName() {
        room("C-ten", 10);
        room("B-four", 4);
        room("Z-six", 6);
        room("A-six", 6);

        assertThat(availableNames(1)).containsExactly("B-four", "A-six", "Z-six", "C-ten");
    }

    @Autowired
    RoomRepository rooms;

    @Autowired
    EntityManager em;

    @Test
    void savesAndLoadsRoomWithEquipment() {
        Room saved = rooms.saveAndFlush(new Room("Everest", 8, 3, Set.of("PROJECTOR", "WHITEBOARD")));
        em.clear();

        Room loaded = rooms.findById(saved.getId()).orElseThrow();
        assertThat(loaded.getName()).isEqualTo("Everest");
        assertThat(loaded.getCapacity()).isEqualTo(8);
        assertThat(loaded.getFloor()).isEqualTo(3);
        assertThat(loaded.isActive()).isTrue();
        assertThat(loaded.getEquipment()).containsExactlyInAnyOrder("PROJECTOR", "WHITEBOARD");
    }

    @Test
    void findByActiveTrueSkipsInactiveRooms() {
        rooms.save(new Room("Active", 4, null, Set.of()));
        Room inactive = new Room("Inactive", 4, null, Set.of());
        inactive.deactivate();
        rooms.saveAndFlush(inactive);

        assertThat(rooms.findByActiveTrue()).extracting(Room::getName)
                .contains("Active")
                .doesNotContain("Inactive");
    }

    @Test
    void existsByName() {
        rooms.saveAndFlush(new Room("K2", 6, 1, Set.of()));

        assertThat(rooms.existsByName("K2")).isTrue();
        assertThat(rooms.existsByName("Nope")).isFalse();
    }

    @Test
    void duplicateNameIsRejected() {
        rooms.saveAndFlush(new Room("Dup", 4, null, Set.of()));

        assertThatThrownBy(() -> rooms.saveAndFlush(new Room("Dup", 6, null, Set.of())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void zeroCapacityIsRejected() {
        assertThatThrownBy(() -> rooms.saveAndFlush(new Room("Zero", 0, null, Set.of())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findByIdForUpdateReturnsRoom() {
        Room saved = rooms.saveAndFlush(new Room("Locked", 4, null, Set.of()));

        assertThat(rooms.findByIdForUpdate(saved.getId())).isPresent();
    }
}
