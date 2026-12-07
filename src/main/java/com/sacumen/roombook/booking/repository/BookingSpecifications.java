package com.sacumen.roombook.booking.repository;

import com.sacumen.roombook.booking.entity.Booking;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/**
 * Optional search filters for bookings. Each method returns {@link Specification#unrestricted()}
 * when its filter is null (or blank), so callers can combine them freely with {@code and}.
 */
public final class BookingSpecifications {

    private BookingSpecifications() {
    }

    /** All filters together; null filters are ignored. Bookings of any status are included. */
    public static Specification<Booking> matching(Long roomId, String organiser, LocalDate date) {
        return hasRoomId(roomId).and(hasOrganiser(organiser)).and(overlapsDay(date));
    }

    public static Specification<Booking> hasRoomId(Long roomId) {
        if (roomId == null) {
            return Specification.unrestricted();
        }
        return (root, query, cb) -> cb.equal(root.get("room").get("id"), roomId);
    }

    /** Exact match on organiser, ignoring case. */
    public static Specification<Booking> hasOrganiser(String organiser) {
        if (organiser == null || organiser.isBlank()) {
            return Specification.unrestricted();
        }
        String wanted = organiser.trim().toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.get("organiser")), wanted);
    }

    /** Bookings overlapping [date 00:00, date+1 00:00), same half-open rule as existsOverlap. */
    public static Specification<Booking> overlapsDay(LocalDate date) {
        if (date == null) {
            return Specification.unrestricted();
        }
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime nextDayStart = date.plusDays(1).atStartOfDay();
        return (root, query, cb) -> cb.and(
                cb.lessThan(root.get("startTime"), nextDayStart),
                cb.greaterThan(root.get("endTime"), dayStart));
    }
}
