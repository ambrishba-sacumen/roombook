package com.sacumen.roombook.room.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.Set;

/**
 * Body of POST /rooms. New rooms are always active.
 *
 * @param floor     optional
 * @param equipment optional; null is treated as no equipment
 */
public record CreateRoomRequest(
        @Schema(example = "Everest") @NotBlank @Size(max = 100) String name,
        @Schema(example = "8", minimum = "1") @NotNull @Positive Integer capacity,
        @Schema(example = "3") Integer floor,
        @Schema(example = "[\"PROJECTOR\", \"WHITEBOARD\"]") Set<@NotBlank @Size(max = 100) String> equipment) {
}
