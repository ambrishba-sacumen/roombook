package com.sacumen.roombook.booking.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Result of a recurring booking: the occurrences that were booked (all sharing {@code seriesId})
 * and the ones that were not, each with the reason.
 */
public record RecurringBookingResponse(
        UUID seriesId,
        List<BookingResponse> created,
        List<Conflict> conflicts) {

    /** An occurrence that could not be booked, e.g. reason "Room 1 is already booked between ...". */
    public record Conflict(LocalDateTime start, LocalDateTime end, String reason) {
    }
}
