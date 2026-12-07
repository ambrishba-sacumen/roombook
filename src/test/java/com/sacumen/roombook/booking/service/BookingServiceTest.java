package com.sacumen.roombook.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.sacumen.roombook.booking.dto.BookingResponse;
import com.sacumen.roombook.booking.dto.CreateBookingRequest;
import com.sacumen.roombook.booking.dto.RecurringBookingRequest;
import com.sacumen.roombook.booking.dto.RecurringBookingResponse;
import com.sacumen.roombook.booking.entity.Booking;
import com.sacumen.roombook.booking.entity.BookingStatus;
import com.sacumen.roombook.booking.repository.BookingRepository;
import com.sacumen.roombook.common.error.BookingConflictException;
import com.sacumen.roombook.common.error.BookingRuleViolationException;
import com.sacumen.roombook.common.error.ResourceNotFoundException;
import com.sacumen.roombook.room.entity.Room;
import com.sacumen.roombook.room.repository.RoomRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2030-01-01T03:30:00Z"), ZONE); // 09:00 IST
    private static final LocalDateTime NOW = LocalDateTime.of(2030, 1, 1, 9, 0);
    private static final LocalDateTime START = LocalDateTime.of(2030, 1, 7, 10, 0);
    private static final LocalDateTime END = START.plusHours(1);

    @Mock
    BookingRepository bookings;

    @Mock
    RoomRepository rooms;

    @Mock
    BookingRules bookingRules; // rule checks are covered by BookingRulesTest; a mock does nothing by default

    BookingService service;

    @BeforeEach
    void setUp() {
        service = new BookingService(bookings, rooms, bookingRules, CLOCK);
    }

    private static Room room(long id, boolean active) {
        Room room = new Room("Everest", 8, 3, Set.of());
        ReflectionTestUtils.setField(room, "id", id); // id is normally set by the database
        if (!active) {
            room.deactivate();
        }
        return room;
    }

    private static Booking booking(long id, Room room) {
        Booking booking = new Booking(room, "alice", "Standup", START, END, NOW);
        ReflectionTestUtils.setField(booking, "id", id);
        return booking;
    }

    private static CreateBookingRequest request() {
        return new CreateBookingRequest(1L, "alice", "Standup", START, END);
    }

    @Test
    void createSavesConfirmedBookingWithCreatedAtFromClock() {
        when(rooms.findByIdForUpdate(1L)).thenReturn(Optional.of(room(1L, true)));
        when(bookings.existsOverlap(1L, START, END)).thenReturn(false);
        when(bookings.saveAndFlush(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            ReflectionTestUtils.setField(b, "id", 10L);
            return b;
        });

        BookingResponse created = service.create(request());

        assertThat(created).isEqualTo(new BookingResponse(
                10L, 1L, "Everest", "alice", "Standup", START, END, BookingStatus.CONFIRMED, null));
        ArgumentCaptor<Booking> saved = ArgumentCaptor.forClass(Booking.class);
        verify(bookings).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(NOW);
    }

    // ---------- createWeekly ----------

    private static RecurringBookingRequest weekly(int weeks) {
        return new RecurringBookingRequest(1L, "alice", "Weekly sync", START, END, weeks);
    }

    /** saveAndFlush returns the booking with a database-like id 100, 101, ... */
    private void saveAssignsIds() {
        AtomicLong ids = new AtomicLong(100);
        when(bookings.saveAndFlush(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            ReflectionTestUtils.setField(b, "id", ids.getAndIncrement());
            return b;
        });
    }

    @Test
    void createWeeklyBooksEveryWeekWithOneSharedSeriesId() {
        when(rooms.findByIdForUpdate(1L)).thenReturn(Optional.of(room(1L, true)));
        saveAssignsIds();

        RecurringBookingResponse result = service.createWeekly(weekly(3));

        assertThat(result.seriesId()).isNotNull();
        assertThat(result.conflicts()).isEmpty();
        assertThat(result.created()).extracting(BookingResponse::start, BookingResponse::end).containsExactly(
                tuple(START, END), tuple(START.plusWeeks(1), END.plusWeeks(1)), tuple(START.plusWeeks(2), END.plusWeeks(2)));
        assertThat(result.created()).extracting(BookingResponse::seriesId).containsOnly(result.seriesId());
        assertThat(result.created()).extracting(BookingResponse::status).containsOnly(BookingStatus.CONFIRMED);

        ArgumentCaptor<Booking> saved = ArgumentCaptor.forClass(Booking.class);
        verify(bookings, times(3)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues()).extracting(Booking::getCreatedAt).containsOnly(NOW);
        verify(rooms, times(1)).findByIdForUpdate(1L);   // room locked once for the whole series
    }

    @Test
    void createWeeklySkipsOverlappingWeeksAndReportsThem() {
        when(rooms.findByIdForUpdate(1L)).thenReturn(Optional.of(room(1L, true)));
        // only week 1 (the second occurrence) overlaps an existing booking
        when(bookings.existsOverlap(eq(1L), any(), any()))
                .thenAnswer(inv -> START.plusWeeks(1).equals(inv.getArgument(1)));
        saveAssignsIds();

        RecurringBookingResponse result = service.createWeekly(weekly(3));

        assertThat(result.created()).extracting(BookingResponse::start)
                .containsExactly(START, START.plusWeeks(2));
        assertThat(result.conflicts()).containsExactly(new RecurringBookingResponse.Conflict(
                START.plusWeeks(1), END.plusWeeks(1),
                "Room 1 is already booked between " + START.plusWeeks(1) + " and " + END.plusWeeks(1)));
        verify(bookings, times(2)).saveAndFlush(any());
    }

    @Test
    void createWeeklyReportsLaterWeekThatBreaksABookingRule() {
        when(rooms.findByIdForUpdate(1L)).thenReturn(Optional.of(room(1L, true)));
        // only week 2 (the third occurrence) breaks a rule
        doAnswer(inv -> {
            if (START.plusWeeks(2).equals(inv.getArgument(0))) {
                throw new BookingRuleViolationException("Booking must be within business hours 09:00–19:00");
            }
            return null;
        }).when(bookingRules).validate(any(), any());
        saveAssignsIds();

        RecurringBookingResponse result = service.createWeekly(weekly(3));

        assertThat(result.created()).extracting(BookingResponse::start).containsExactly(START, START.plusWeeks(1));
        assertThat(result.conflicts()).singleElement()
                .satisfies(c -> {
                    assertThat(c.start()).isEqualTo(START.plusWeeks(2));
                    assertThat(c.reason()).isEqualTo("Booking must be within business hours 09:00–19:00");
                });
        verify(bookings, never()).existsOverlap(1L, START.plusWeeks(2), END.plusWeeks(2));
    }

    @Test
    void createWeeklyWithNoFreeWeekThrows409ListingConflictsAndSavesNothing() {
        when(rooms.findByIdForUpdate(1L)).thenReturn(Optional.of(room(1L, true)));
        when(bookings.existsOverlap(eq(1L), any(), any())).thenReturn(true);

        assertThatThrownBy(() -> service.createWeekly(weekly(2)))
                .isInstanceOf(BookingConflictException.class)
                .hasMessageStartingWith("No occurrence could be booked")
                .hasMessageContaining(START + "–" + END)
                .hasMessageContaining(START.plusWeeks(1) + "–" + END.plusWeeks(1))
                .hasMessageContaining("already booked");
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void createWeeklyWithInvalidFirstOccurrenceFailsBeforeLookingUpRoom() {
        doThrow(new BookingRuleViolationException("Booking cannot start in the past"))
                .when(bookingRules).validate(START, END);

        assertThatThrownBy(() -> service.createWeekly(weekly(4)))
                .isInstanceOf(BookingRuleViolationException.class)
                .hasMessageContaining("in the past");
        verifyNoInteractions(rooms, bookings);
    }

    @Test
    void createWeeklyRejectsUnknownRoom() {
        when(rooms.findByIdForUpdate(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createWeekly(weekly(4)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Room 1");
        verifyNoInteractions(bookings);
    }

    @Test
    void createWeeklyRejectsInactiveRoom() {
        when(rooms.findByIdForUpdate(1L)).thenReturn(Optional.of(room(1L, false)));

        assertThatThrownBy(() -> service.createWeekly(weekly(4)))
                .isInstanceOf(BookingConflictException.class)
                .hasMessageContaining("inactive");
        verifyNoInteractions(bookings);
    }

    @Test
    void createValidatesRulesBeforeLookingUpRoom() {
        doThrow(new BookingRuleViolationException("Booking cannot start in the past"))
                .when(bookingRules).validate(START, END);

        assertThatThrownBy(() -> service.create(request()))
                .isInstanceOf(BookingRuleViolationException.class)
                .hasMessageContaining("in the past");
        verifyNoInteractions(rooms, bookings);
    }

    @Test
    void createRejectsUnknownRoom() {
        when(rooms.findByIdForUpdate(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(request()))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Room 1");
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void createRejectsInactiveRoom() {
        when(rooms.findByIdForUpdate(1L)).thenReturn(Optional.of(room(1L, false)));

        assertThatThrownBy(() -> service.create(request()))
                .isInstanceOf(BookingConflictException.class)
                .hasMessageContaining("inactive");
        verify(bookings, never()).existsOverlap(anyLong(), any(), any());
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void createRejectsOverlap() {
        when(rooms.findByIdForUpdate(1L)).thenReturn(Optional.of(room(1L, true)));
        when(bookings.existsOverlap(1L, START, END)).thenReturn(true);

        assertThatThrownBy(() -> service.create(request()))
                .isInstanceOf(BookingConflictException.class)
                .hasMessageContaining("already booked");
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void cancelSetsStatusCancelled() {
        when(bookings.findById(10L)).thenReturn(Optional.of(booking(10L, room(1L, true))));

        BookingResponse cancelled = service.cancel(10L);

        assertThat(cancelled.status()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void cancelRejectsAlreadyCancelled() {
        Booking booking = booking(10L, room(1L, true));
        booking.cancel();
        when(bookings.findById(10L)).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> service.cancel(10L))
                .isInstanceOf(BookingConflictException.class)
                .hasMessageContaining("already cancelled");
    }

    @Test
    void cancelRejectsUnknownBooking() {
        when(bookings.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.cancel(99L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Booking 99");
    }

    @Test
    void getByIdReturnsResponse() {
        when(bookings.findById(10L)).thenReturn(Optional.of(booking(10L, room(1L, true))));

        assertThat(service.getById(10L)).isEqualTo(new BookingResponse(
                10L, 1L, "Everest", "alice", "Standup", START, END, BookingStatus.CONFIRMED, null));
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchMapsPageOfBookingsToResponses() {
        PageRequest pageable = PageRequest.of(0, 20);
        when(bookings.findAll(any(Specification.class), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(booking(10L, room(1L, true))), pageable, 1));

        Page<BookingResponse> page = service.search(1L, "alice", START.toLocalDate(), pageable);

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent()).containsExactly(new BookingResponse(
                10L, 1L, "Everest", "alice", "Standup", START, END, BookingStatus.CONFIRMED, null));
    }

    @Test
    void getByIdRejectsUnknownBooking() {
        when(bookings.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getById(99L)).isInstanceOf(ResourceNotFoundException.class);
    }
}
