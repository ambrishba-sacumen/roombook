package com.sacumen.roombook.booking.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/**
 * A weekly recurring booking: the first occurrence is [start, end), then the same time slot every 7 days,
 * {@code weeks} occurrences in total (the first one included).
 * Only shape is checked here; booking rules and overlaps are checked per occurrence by the service.
 */
public record RecurringBookingRequest(
        @Schema(example = "1") @NotNull Long roomId,
        @Schema(example = "alice") @NotBlank @Size(max = 100) String organiser,
        @Schema(example = "Sprint planning") @NotBlank @Size(max = 200) String title,
        @Schema(example = "2030-01-07T10:00:00", description = "Local date-time, no offset, in the business time zone (see the API description)") @NotNull LocalDateTime start,
        @Schema(example = "2030-01-07T11:00:00", description = "Local date-time, no offset, in the business time zone (see the API description); exclusive") @NotNull LocalDateTime end,
        @Schema(example = "4", description = "Occurrences in total, the first one included") @NotNull @Min(2) @Max(12) Integer weeks) {   // @NotNull: @Min/@Max alone let null through
}
