package com.sacumen.roombook.booking.repository;

import com.sacumen.roombook.booking.entity.Booking;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingRepository extends JpaRepository<Booking, Long>, JpaSpecificationExecutor<Booking> {

    /**
     * True if a CONFIRMED booking in the room overlaps the half-open interval [start, end).
     * Strict comparisons mean back-to-back bookings do not overlap; CANCELLED bookings are ignored.
     */
    @Query("""
            select count(b) > 0 from Booking b
            where b.room.id = :roomId
              and b.status = com.sacumen.roombook.booking.entity.BookingStatus.CONFIRMED
              and b.startTime < :end
              and b.endTime > :start
            """)
    boolean existsOverlap(@Param("roomId") Long roomId,
                          @Param("start") LocalDateTime start,
                          @Param("end") LocalDateTime end);
}
