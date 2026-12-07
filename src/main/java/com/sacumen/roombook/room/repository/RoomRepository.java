package com.sacumen.roombook.room.repository;

import com.sacumen.roombook.room.entity.Room;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, Long> {

    List<Room> findByActiveTrue();

    boolean existsByName(String name);

    boolean existsByNameAndIdNot(String name, Long id);

    /**
     * Active rooms with at least {@code capacity} seats that are free for the whole half-open interval
     * [start, end): no CONFIRMED booking overlaps it (same overlap rule as BookingRepository.existsOverlap,
     * so back-to-back bookings do not block and CANCELLED bookings are ignored).
     * Smallest suitable room first, then by name.
     */
    @Query("""
            select r from Room r
            where r.active = true
              and r.capacity >= :capacity
              and not exists (
                  select 1 from Booking b
                  where b.room = r
                    and b.status = com.sacumen.roombook.booking.entity.BookingStatus.CONFIRMED
                    and b.startTime < :end
                    and b.endTime > :start)
            order by r.capacity asc, r.name asc
            """)
    List<Room> findAvailable(@Param("start") LocalDateTime start,
                             @Param("end") LocalDateTime end,
                             @Param("capacity") int capacity);

    /**
     * Loads the room and locks its row (SELECT ... FOR UPDATE) until the transaction ends.
     * createBooking calls this before the overlap check so that two concurrent bookings
     * for the same room run one after the other. Must be called inside a transaction.
     * Waits at most 3 s for the lock; after that the database gives up and an exception is thrown.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    @Query("select r from Room r where r.id = :id")
    Optional<Room> findByIdForUpdate(@Param("id") Long id);
}
