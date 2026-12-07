package com.sacumen.roombook.booking.controller;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sacumen.roombook.booking.dto.BookingResponse;
import com.sacumen.roombook.booking.dto.CreateBookingRequest;
import com.sacumen.roombook.booking.dto.RecurringBookingRequest;
import com.sacumen.roombook.booking.dto.RecurringBookingResponse;
import com.sacumen.roombook.booking.entity.BookingStatus;
import com.sacumen.roombook.booking.service.BookingService;
import com.sacumen.roombook.common.error.BookingConflictException;
import com.sacumen.roombook.common.error.BookingRuleViolationException;
import com.sacumen.roombook.common.error.FixedClockTestConfig;
import com.sacumen.roombook.common.error.ResourceNotFoundException;
import com.sacumen.roombook.config.SecurityConfig;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(BookingController.class)
@Import({FixedClockTestConfig.class, SecurityConfig.class})
@WithMockUser(roles = "ADMIN")   // access rules are tested in ApiSecurityTest
class BookingControllerTest {

    private static final LocalDateTime START = LocalDateTime.of(2030, 1, 7, 10, 0);
    private static final LocalDateTime END = START.plusHours(1);
    private static final BookingResponse STANDUP = new BookingResponse(
            10L, 1L, "Everest", "alice", "Standup", START, END, BookingStatus.CONFIRMED, null);

    @Autowired
    MockMvc mvc;

    @MockitoBean
    BookingService bookingService;

    @Test
    void createReturns201WithLocationAndBody() throws Exception {
        when(bookingService.create(any())).thenReturn(STANDUP);

        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content("""
                        {"roomId":1,"organiser":"alice","title":"Standup",
                         "start":"2030-01-07T10:00:00","end":"2030-01-07T11:00:00"}"""))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/bookings/10"))
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.roomName").value("Everest"))
                .andExpect(jsonPath("$.start").value("2030-01-07T10:00:00"))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        verify(bookingService).create(new CreateBookingRequest(1L, "alice", "Standup", START, END));
    }

    @Test
    void createWithConflictReturns409ProblemDetail() throws Exception {
        when(bookingService.create(any())).thenThrow(new BookingConflictException("Room 1 is already booked"));

        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content("""
                        {"roomId":1,"organiser":"alice","title":"Standup",
                         "start":"2030-01-07T10:00:00","end":"2030-01-07T11:00:00"}"""))
                .andExpect(status().isConflict())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.detail").value("Room 1 is already booked"))
                .andExpect(jsonPath("$.timestamp").value(FixedClockTestConfig.NOW.toString()));
    }

    @Test
    void createRejectedByNoOverlapConstraintReturns409() throws Exception {
        // Shaped like the real thing: Hibernate leaves the constraint name null for exclusion violations (23P01);
        // only PostgreSQL's message names it.
        when(bookingService.create(any())).thenThrow(new DataIntegrityViolationException("could not execute statement",
                new ConstraintViolationException("could not execute statement",
                        new SQLException("ERROR: conflicting key value violates exclusion constraint \"booking_no_overlap\"",
                                "23P01"), null)));

        postValidBooking()
                .andExpect(status().isConflict())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.detail").value("Room already booked for this time"))
                .andExpect(jsonPath("$.timestamp").value(FixedClockTestConfig.NOW.toString()));
    }

    @Test
    void otherIntegrityViolationFallsBackToGeneric500() throws Exception {
        when(bookingService.create(any())).thenThrow(new DataIntegrityViolationException("could not execute statement",
                new ConstraintViolationException("violates foreign key constraint",
                        new SQLException("fk violation", "23503"), "fk_booking_room")));

        postValidBooking()
                .andExpect(status().isInternalServerError())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred. Please try again later."))
                .andExpect(content().string(not(containsString("fk_booking_room"))));
    }

    @Test
    void lockTimeoutReturns409Busy() throws Exception {
        when(bookingService.create(any())).thenThrow(new CannotAcquireLockException("canceling statement due to lock timeout"));

        postValidBooking()
                .andExpect(status().isConflict())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.detail").value("Room is busy, please retry"))
                .andExpect(content().string(not(containsString("lock timeout"))));
    }

    @Test
    void otherPessimisticLockingFailureReturns409Busy() throws Exception {
        when(bookingService.create(any())).thenThrow(new PessimisticLockingFailureException("deadlock detected"));

        postValidBooking()
                .andExpect(status().isConflict())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.detail").value("Room is busy, please retry"));
    }

    private static final String WEEKLY_JSON = """
            {"roomId":1,"organiser":"alice","title":"Standup",
             "start":"2030-01-07T10:00:00","end":"2030-01-07T11:00:00","weeks":3}""";

    @Test
    void createWeeklyReturns201WithCreatedAndConflicts() throws Exception {
        UUID seriesId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        BookingResponse week1 = new BookingResponse(
                10L, 1L, "Everest", "alice", "Standup", START, END, BookingStatus.CONFIRMED, seriesId);
        BookingResponse week3 = new BookingResponse(12L, 1L, "Everest", "alice", "Standup",
                START.plusWeeks(2), END.plusWeeks(2), BookingStatus.CONFIRMED, seriesId);
        RecurringBookingResponse.Conflict week2 = new RecurringBookingResponse.Conflict(
                START.plusWeeks(1), END.plusWeeks(1), "Room 1 is already booked between ...");
        when(bookingService.createWeekly(any()))
                .thenReturn(new RecurringBookingResponse(seriesId, List.of(week1, week3), List.of(week2)));

        mvc.perform(post("/bookings/weekly").contentType(MediaType.APPLICATION_JSON).content(WEEKLY_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.seriesId").value(seriesId.toString()))
                .andExpect(jsonPath("$.created[*].id", containsInAnyOrder(10, 12)))
                .andExpect(jsonPath("$.conflicts.length()").value(1))
                .andExpect(jsonPath("$.conflicts[0].start").value("2030-01-14T10:00:00"))
                .andExpect(jsonPath("$.conflicts[0].reason").value("Room 1 is already booked between ..."));

        verify(bookingService).createWeekly(new RecurringBookingRequest(1L, "alice", "Standup", START, END, 3));
    }

    @Test
    void createWeeklyWithNothingBookableReturns409() throws Exception {
        when(bookingService.createWeekly(any()))
                .thenThrow(new BookingConflictException("No occurrence could be booked: ..."));

        mvc.perform(post("/bookings/weekly").contentType(MediaType.APPLICATION_JSON).content(WEEKLY_JSON))
                .andExpect(status().isConflict())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.detail").value("No occurrence could be booked: ..."));
    }

    @Test
    void createWeeklyWithInvalidWeeksReturns400WithoutCallingService() throws Exception {
        mvc.perform(post("/bookings/weekly").contentType(MediaType.APPLICATION_JSON).content("""
                        {"roomId":1,"organiser":"alice","title":"Standup",
                         "start":"2030-01-07T10:00:00","end":"2030-01-07T11:00:00","weeks":13}"""))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.errors[0].field").value("weeks"));

        verifyNoInteractions(bookingService);
    }

    private ResultActions postValidBooking() throws Exception {
        return mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content("""
                {"roomId":1,"organiser":"alice","title":"Standup",
                 "start":"2030-01-07T10:00:00","end":"2030-01-07T11:00:00"}"""));
    }

    @Test
    void createBreakingBookingRuleReturns400ProblemDetail() throws Exception {
        when(bookingService.create(any()))
                .thenThrow(new BookingRuleViolationException("Booking must last at least 15 minutes"));

        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content("""
                        {"roomId":1,"organiser":"alice","title":"Standup",
                         "start":"2030-01-07T10:00:00","end":"2030-01-07T10:05:00"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Booking rule violated"))
                .andExpect(jsonPath("$.detail").value("Booking must last at least 15 minutes"))
                .andExpect(jsonPath("$.timestamp").value(FixedClockTestConfig.NOW.toString()));
    }

    @Test
    void createWithInvalidBodyReturns400ProblemDetail() throws Exception {
        // roomId null, organiser blank, start and end missing
        mvc.perform(post("/bookings").contentType(MediaType.APPLICATION_JSON).content("""
                        {"roomId":null,"organiser":"","title":"T"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors.length()").value(4))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("roomId", "organiser", "start", "end")))
                .andExpect(jsonPath("$.errors[?(@.field == 'roomId')].message").value("must not be null"))
                .andExpect(jsonPath("$.errors[?(@.field == 'organiser')].message").value("must not be blank"));

        verifyNoInteractions(bookingService);
    }

    @Test
    void createForUnknownRoomReturns404ProblemDetail() throws Exception {
        when(bookingService.create(any())).thenThrow(new ResourceNotFoundException("Room 1 not found"));

        postValidBooking()
                .andExpect(status().isNotFound())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Resource not found"))
                .andExpect(jsonPath("$.detail").value("Room 1 not found"))
                .andExpect(jsonPath("$.timestamp").value(FixedClockTestConfig.NOW.toString()));
    }

    @Test
    void getReturnsBooking() throws Exception {
        when(bookingService.getById(10L)).thenReturn(STANDUP);

        mvc.perform(get("/bookings/10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Standup"))
                .andExpect(content().string(containsString("\"seriesId\":null"))); // one-off: field present, null
    }

    @Test
    void getReturnsSeriesIdForRecurringBooking() throws Exception {
        UUID seriesId = UUID.fromString("3f2b8c1e-6a4d-4e2b-9c7a-1d5e8f0a2b3c");
        when(bookingService.getById(10L)).thenReturn(new BookingResponse(
                10L, 1L, "Everest", "alice", "Standup", START, END, BookingStatus.CONFIRMED, seriesId));

        mvc.perform(get("/bookings/10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seriesId").value("3f2b8c1e-6a4d-4e2b-9c7a-1d5e8f0a2b3c"));
    }

    @Test
    void cancelReturnsCancelledBooking() throws Exception {
        BookingResponse cancelled = new BookingResponse(
                10L, 1L, "Everest", "alice", "Standup", START, END, BookingStatus.CANCELLED, null);
        when(bookingService.cancel(10L)).thenReturn(cancelled);

        mvc.perform(post("/bookings/10/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void searchDefaultsTo20PerPageByStartTimeAndUsesStablePageJson() throws Exception {
        Pageable expected = PageRequest.of(0, 20, Sort.by("startTime"));
        when(bookingService.search(isNull(), isNull(), isNull(), eq(expected)))
                .thenReturn(new PageImpl<>(List.of(STANDUP), expected, 1));

        mvc.perform(get("/bookings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(10))
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.page.totalPages").value(1))
                .andExpect(jsonPath("$.pageable").doesNotExist());
    }

    @Test
    void searchPassesFiltersAndPaging() throws Exception {
        Pageable expected = PageRequest.of(2, 5, Sort.by(Sort.Direction.DESC, "startTime"));
        when(bookingService.search(eq(1L), eq("alice"), eq(LocalDate.of(2030, 1, 7)), eq(expected)))
                .thenReturn(new PageImpl<>(List.of(), expected, 0));

        mvc.perform(get("/bookings")
                        .param("roomId", "1").param("organiser", "alice").param("date", "2030-01-07")
                        .param("page", "2").param("size", "5").param("sort", "startTime,desc"))
                .andExpect(status().isOk());

        verify(bookingService).search(1L, "alice", LocalDate.of(2030, 1, 7), expected);
    }

    @Test
    void searchCapsPageSizeAt100() throws Exception {
        Pageable expected = PageRequest.of(0, 100, Sort.by("startTime"));
        when(bookingService.search(isNull(), isNull(), isNull(), eq(expected)))
                .thenReturn(new PageImpl<>(List.of(), expected, 0));

        mvc.perform(get("/bookings").param("size", "5000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(100));
    }

    @Test
    void searchWithUnknownSortPropertyReturns400() throws Exception {
        mvc.perform(get("/bookings").param("sort", "[\"string\"]"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.title").value("Invalid sort"))
                .andExpect(jsonPath("$.detail").value(containsString("Cannot sort by '[\"string\"]'")));

        verifyNoInteractions(bookingService);
    }

    @Test
    void searchWithBadDateReturns400() throws Exception {
        mvc.perform(get("/bookings").param("date", "07-01-2030"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")));

        verifyNoInteractions(bookingService);
    }
}
