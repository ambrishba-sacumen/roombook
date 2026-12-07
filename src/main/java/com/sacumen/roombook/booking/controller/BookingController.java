package com.sacumen.roombook.booking.controller;

import com.sacumen.roombook.booking.dto.BookingResponse;
import com.sacumen.roombook.booking.dto.CreateBookingRequest;
import com.sacumen.roombook.booking.dto.RecurringBookingRequest;
import com.sacumen.roombook.booking.dto.RecurringBookingResponse;
import com.sacumen.roombook.booking.service.BookingService;
import com.sacumen.roombook.common.error.InvalidSortException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@Tag(name = "Bookings", description = "Book, look up, search and cancel room bookings")
@RestController
@RequestMapping("/bookings")
public class BookingController {

    /** Booking entity properties a client may pass in ?sort= (entity names: startTime, not the JSON's start). */
    private static final Set<String> SORTABLE = Set.of("id", "organiser", "title", "startTime", "endTime", "createdAt");

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @Operation(summary = "Book a room",
            description = "Of concurrent requests for the same slot exactly one succeeds; the others get 409.")
    @ApiResponse(responseCode = "201", description = "Booking created; Location header points to it")
    @ApiResponse(responseCode = "400", description = "Invalid request body, or a booking rule is broken "
            + "(duration, business hours, same day, in the past)",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Room not found",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Slot already booked, room inactive, or room busy (retry)",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    public ResponseEntity<BookingResponse> create(@Valid @RequestBody CreateBookingRequest request) {
        BookingResponse created = bookingService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @Operation(summary = "Book a room weekly",
            description = "Books the slot [start, end) and the same slot every following week, `weeks` occurrences "
                    + "in total. Occurrences that overlap an existing booking or break a rule are skipped and listed "
                    + "in `conflicts`; the rest are booked and share one `seriesId`.")
    @ApiResponse(responseCode = "201", description = "At least one occurrence booked; skipped ones are in conflicts")
    @ApiResponse(responseCode = "400", description = "Invalid request body, or the first occurrence breaks a booking rule",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Room not found",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Room inactive, no occurrence could be booked, or room busy (retry)",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/weekly")
    public ResponseEntity<RecurringBookingResponse> createWeekly(@Valid @RequestBody RecurringBookingRequest request) {
        // No Location header: a series has no URL of its own. Each created booking carries its id.
        return ResponseEntity.status(HttpStatus.CREATED).body(bookingService.createWeekly(request));
    }

    @Operation(summary = "Get a booking by id")
    @ApiResponse(responseCode = "200", description = "The booking")
    @ApiResponse(responseCode = "400", description = "Id is not a number",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Booking not found",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    public BookingResponse get(@PathVariable Long id) {
        return bookingService.getById(id);
    }

    @Operation(summary = "Cancel a booking", description = "Soft cancel: status becomes CANCELLED and the slot is freed.")
    @ApiResponse(responseCode = "200", description = "The booking, now CANCELLED")
    @ApiResponse(responseCode = "400", description = "Id is not a number",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Booking not found",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Booking is already cancelled",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/{id}/cancel")
    public BookingResponse cancel(@PathVariable Long id) {
        return bookingService.cancel(id);
    }

    /**
     * e.g. GET /bookings?roomId=1&date=2030-01-07&organiser=alice&page=0&size=20&sort=startTime,desc.
     * All filters optional. Defaults to 20 per page sorted by startTime ascending.
     * The Page is written as a stable DTO (spring.data.web.pageable.serialization-mode: via-dto).
     */
    @Operation(summary = "Search bookings (paged)",
            description = "All filters optional. date matches bookings overlapping that day; organiser ignores case. "
                    + "Defaults to 20 per page sorted by startTime; size is capped at 100. sort is property[,asc|desc] "
                    + "with property one of: createdAt, endTime, id, organiser, startTime, title.")
    @ApiResponse(responseCode = "200", description = "A page of bookings")
    @ApiResponse(responseCode = "400", description = "Invalid filter (e.g. date not in yyyy-MM-dd format) or sort property",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping
    public Page<BookingResponse> search(
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) String organiser,
            @ParameterObject @PageableDefault(size = 20, sort = "startTime", direction = Sort.Direction.ASC) Pageable pageable) {
        InvalidSortException.requireAllowed(pageable.getSort(), SORTABLE);
        return bookingService.search(roomId, organiser, date, pageable);
    }
}
