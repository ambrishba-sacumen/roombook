package com.sacumen.roombook.booking.dto;

import com.sacumen.roombook.booking.entity.Booking;
import com.sacumen.roombook.booking.entity.BookingStatus;
import java.time.LocalDateTime;
import java.util.UUID;

/** Booking as returned by the API. */
public record BookingResponse(
        Long id,
        Long roomId,
        String roomName,
        String organiser,
        String title,
        LocalDateTime start,
        LocalDateTime end,
        BookingStatus status,
        UUID seriesId) {   // null for one-off bookings

    /**
     * Reads the lazy room's name, so call this inside the service transaction
     * (open-in-view is off), or with a booking whose room is already loaded.
     */
    public static BookingResponse from(Booking booking) {
        return new BookingResponse(
                booking.getId(),
                booking.getRoom().getId(),
                booking.getRoom().getName(),
                booking.getOrganiser(),
                booking.getTitle(),
                booking.getStartTime(),
                booking.getEndTime(),
                booking.getStatus(),
                booking.getSeriesId());
    }
}
