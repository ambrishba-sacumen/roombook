package com.sacumen.roombook.booking.service;

import com.sacumen.roombook.booking.dto.BookingResponse;
import com.sacumen.roombook.booking.dto.CreateBookingRequest;
import com.sacumen.roombook.booking.dto.RecurringBookingRequest;
import com.sacumen.roombook.booking.dto.RecurringBookingResponse;
import com.sacumen.roombook.booking.entity.Booking;
import com.sacumen.roombook.booking.entity.BookingStatus;
import com.sacumen.roombook.booking.repository.BookingRepository;
import com.sacumen.roombook.booking.repository.BookingSpecifications;
import com.sacumen.roombook.common.error.BookingConflictException;
import com.sacumen.roombook.common.error.BookingRuleViolationException;
import com.sacumen.roombook.common.error.ResourceNotFoundException;
import com.sacumen.roombook.room.entity.Room;
import com.sacumen.roombook.room.repository.RoomRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Responses are built inside the transaction because Booking.room is lazy and open-in-view is off. */
@Service
public class BookingService {

    private final BookingRepository bookings;
    private final RoomRepository rooms;
    private final BookingRules bookingRules;
    private final Clock clock;

    public BookingService(BookingRepository bookings, RoomRepository rooms, BookingRules bookingRules, Clock clock) {
        this.bookings = bookings;
        this.rooms = rooms;
        this.bookingRules = bookingRules;
        this.clock = clock;
    }

    /**
     * Locking the room row (SELECT ... FOR UPDATE) makes concurrent creates for the same room run one at a
     * time: the second waits until the first commits, then its overlap check sees the first booking.
     * saveAndFlush sends the INSERT while the lock is still held, so errors surface here, not at commit.
     */
    @Transactional
    public BookingResponse create(CreateBookingRequest request) {
        bookingRules.validate(request.start(), request.end());
        Room room = rooms.findByIdForUpdate(request.roomId())
                .orElseThrow(() -> new ResourceNotFoundException("Room " + request.roomId() + " not found"));
        if (!room.isActive()) {
            throw new BookingConflictException("Room " + room.getId() + " is inactive and cannot be booked");
        }
        if (bookings.existsOverlap(room.getId(), request.start(), request.end())) {
            throw new BookingConflictException("Room " + room.getId() + " is already booked between "
                    + request.start() + " and " + request.end());
        }
        Booking booking = new Booking(room, request.organiser(), request.title(),
                request.start(), request.end(), LocalDateTime.now(clock));
        return BookingResponse.from(bookings.saveAndFlush(booking));
    }

    /**
     * Books the same slot every week, {@code weeks} occurrences in total, sharing one seriesId.
     * Occurrences that break a rule or overlap an existing booking are skipped and reported in conflicts;
     * the rest are booked. The room row stays locked for the whole loop, so the overlap checks cannot race.
     *
     * @throws BookingRuleViolationException if the first occurrence breaks a booking rule (400)
     * @throws ResourceNotFoundException if the room does not exist (404)
     * @throws BookingConflictException if the room is inactive, or no occurrence could be booked (409)
     */
    @Transactional
    public RecurringBookingResponse createWeekly(RecurringBookingRequest request) {
        bookingRules.validate(request.start(), request.end());
        Room room = rooms.findByIdForUpdate(request.roomId())
                .orElseThrow(() -> new ResourceNotFoundException("Room " + request.roomId() + " not found"));
        if (!room.isActive()) {
            throw new BookingConflictException("Room " + room.getId() + " is inactive and cannot be booked");
        }

        UUID seriesId = UUID.randomUUID();
        LocalDateTime createdAt = LocalDateTime.now(clock);
        List<BookingResponse> created = new ArrayList<>();
        List<RecurringBookingResponse.Conflict> conflicts = new ArrayList<>();

        for (int i = 0; i < request.weeks(); i++) {
            LocalDateTime start = request.start().plusWeeks(i);
            LocalDateTime end = request.end().plusWeeks(i);
            try {
                bookingRules.validate(start, end);
            } catch (BookingRuleViolationException e) {
                conflicts.add(new RecurringBookingResponse.Conflict(start, end, e.getMessage()));
                continue;
            }
            if (bookings.existsOverlap(room.getId(), start, end)) {
                conflicts.add(new RecurringBookingResponse.Conflict(start, end,
                        "Room " + room.getId() + " is already booked between " + start + " and " + end));
                continue;
            }
            Booking booking = new Booking(room, request.organiser(), request.title(), start, end, createdAt, seriesId);
            created.add(BookingResponse.from(bookings.saveAndFlush(booking)));
        }

        if (created.isEmpty()) {
            throw new BookingConflictException("No occurrence could be booked: " + conflicts.stream()
                    .map(c -> c.start() + "–" + c.end() + " (" + c.reason() + ")")
                    .collect(Collectors.joining("; ")));
        }
        return new RecurringBookingResponse(seriesId, created, conflicts);
    }

    /** Soft cancel: status becomes CANCELLED and the slot is freed. */
    @Transactional
    public BookingResponse cancel(Long id) {
        Booking booking = find(id);
        if (booking.getStatus() == BookingStatus.CANCELLED) {
            throw new BookingConflictException("Booking " + id + " is already cancelled");
        }
        booking.cancel();
        return BookingResponse.from(booking);
    }

    @Transactional(readOnly = true)
    public BookingResponse getById(Long id) {
        return BookingResponse.from(find(id));
    }

    /** All filters are optional (null = not filtered). date matches bookings overlapping that day. */
    @Transactional(readOnly = true)
    public Page<BookingResponse> search(Long roomId, String organiser, LocalDate date, Pageable pageable) {
        return bookings.findAll(BookingSpecifications.matching(roomId, organiser, date), pageable)
                .map(BookingResponse::from);
    }

    private Booking find(Long id) {
        return bookings.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Booking " + id + " not found"));
    }
}
