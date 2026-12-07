package com.sacumen.roombook.room.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.Set;

/**
 * Body of PUT /rooms/{id}: a full replacement of the editable fields.
 * A null floor clears it; null equipment clears the list. The active flag is
 * not changed here (use deactivate).
 */
public record UpdateRoomRequest(
        @Schema(example = "Everest") @NotBlank @Size(max = 100) String name,
        @Schema(example = "8", minimum = "1") @NotNull @Positive Integer capacity,
        @Schema(example = "3") Integer floor,
        @Schema(example = "[\"PROJECTOR\", \"WHITEBOARD\"]") Set<@NotBlank @Size(max = 100) String> equipment) {
}
