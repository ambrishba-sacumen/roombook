package com.sacumen.roombook.booking.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/**
 * Body of POST /bookings. Booking is for the half-open interval [start, end).
 * Only shape is checked here; end-after-start, duration, business hours and "not in the past"
 * depend on BookingProperties and the Clock, so the service checks them.
 */
public record CreateBookingRequest(
        @Schema(example = "1") @NotNull Long roomId,
        @Schema(example = "alice") @NotBlank @Size(max = 100) String organiser,
        @Schema(example = "Sprint planning") @NotBlank @Size(max = 200) String title,
        @Schema(example = "2030-01-07T10:00:00", description = "Local date-time, no offset, in the business time zone (see the API description)") @NotNull LocalDateTime start,
        @Schema(example = "2030-01-07T11:00:00", description = "Local date-time, no offset, in the business time zone (see the API description); exclusive") @NotNull LocalDateTime end) {
}
