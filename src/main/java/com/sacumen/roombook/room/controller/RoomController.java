package com.sacumen.roombook.room.controller;

import com.sacumen.roombook.common.error.InvalidSortException;
import com.sacumen.roombook.room.dto.CreateRoomRequest;
import com.sacumen.roombook.room.dto.RoomResponse;
import com.sacumen.roombook.room.dto.UpdateRoomRequest;
import com.sacumen.roombook.room.service.RoomService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@Tag(name = "Rooms", description = "Create, list, update and deactivate meeting rooms")
@RestController
@RequestMapping("/rooms")
public class RoomController {

    /** Room entity properties a client may pass in ?sort=. */
    private static final Set<String> SORTABLE = Set.of("id", "name", "capacity", "floor");

    private final RoomService roomService;

    public RoomController(RoomService roomService) {
        this.roomService = roomService;
    }

    @Operation(summary = "Create a room", description = "ADMIN only.")
    @ApiResponse(responseCode = "201", description = "Room created; Location header points to it")
    @ApiResponse(responseCode = "400", description = "Invalid request body (see the errors list)",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "A room with this name already exists",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Logged in, but not an ADMIN",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    public ResponseEntity<RoomResponse> create(@Valid @RequestBody CreateRoomRequest request) {
        RoomResponse created = roomService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /** Paged list, e.g. GET /rooms?page=0&size=20&sort=name,asc. Defaults to 20 per page by id. */
    @Operation(summary = "List rooms (paged)", description = "Defaults to 20 per page sorted by id; size is capped at 100. "
            + "sort is property[,asc|desc] with property one of: capacity, floor, id, name.")
    @ApiResponse(responseCode = "200", description = "A page of rooms")
    @ApiResponse(responseCode = "400", description = "Sort by a property that is not allowed",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping
    public PagedModel<RoomResponse> list(
            @ParameterObject @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.ASC) Pageable pageable) {
        InvalidSortException.requireAllowed(pageable.getSort(), SORTABLE);
        return new PagedModel<>(roomService.list(pageable));
    }

    @Operation(summary = "Find free rooms",
            description = "Active rooms with at least `capacity` seats and no CONFIRMED booking overlapping [start, end), "
                    + "smallest first, then by name. start/end must satisfy the booking rules.")
    @ApiResponse(responseCode = "200", description = "Available rooms (may be empty)")
    @ApiResponse(responseCode = "400", description = "Missing or malformed start/end, capacity < 1, "
            + "or the interval breaks a booking rule (duration, business hours, same day, in the past)",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/available")
    public List<RoomResponse> available(
            @Parameter(description = "Start, e.g. 2030-01-07T10:00:00", example = "2030-01-07T10:00:00")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @Parameter(description = "End (exclusive), e.g. 2030-01-07T11:00:00", example = "2030-01-07T11:00:00")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end,
            @Parameter(description = "Minimum number of seats")
            @RequestParam(defaultValue = "1") @Min(1) int capacity) {
        return roomService.findAvailable(start, end, capacity);
    }

    @Operation(summary = "Get a room by id")
    @ApiResponse(responseCode = "200", description = "The room")
    @ApiResponse(responseCode = "400", description = "Id is not a number",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Room not found",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    public RoomResponse get(@PathVariable Long id) {
        return roomService.get(id);
    }

    @Operation(summary = "Update a room", description = "ADMIN only. Replaces name, capacity, floor and equipment.")
    @ApiResponse(responseCode = "200", description = "The updated room")
    @ApiResponse(responseCode = "400", description = "Invalid request body or id",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Room not found",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Another room already has this name",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Logged in, but not an ADMIN",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PutMapping("/{id}")
    public RoomResponse update(@PathVariable Long id, @Valid @RequestBody UpdateRoomRequest request) {
        return roomService.update(id, request);
    }

    @Operation(summary = "Deactivate a room", description = "ADMIN only. Soft delete: the room can no longer be booked. Repeating it is a no-op.")
    @ApiResponse(responseCode = "200", description = "The room, now inactive")
    @ApiResponse(responseCode = "400", description = "Id is not a number",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Room not found",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = "Logged in, but not an ADMIN",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PatchMapping("/{id}/deactivate")
    public RoomResponse deactivate(@PathVariable Long id) {
        return roomService.deactivate(id);
    }
}
