package com.sacumen.roombook.room.controller;

import com.sacumen.roombook.common.error.BookingConflictException;
import com.sacumen.roombook.common.error.BookingRuleViolationException;
import com.sacumen.roombook.common.error.FixedClockTestConfig;
import com.sacumen.roombook.common.error.ResourceNotFoundException;
import com.sacumen.roombook.config.SecurityConfig;
import com.sacumen.roombook.room.dto.CreateRoomRequest;
import com.sacumen.roombook.room.dto.RoomResponse;
import com.sacumen.roombook.room.dto.UpdateRoomRequest;
import com.sacumen.roombook.room.service.RoomService;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(RoomController.class)
@Import({FixedClockTestConfig.class, SecurityConfig.class})
@WithMockUser(roles = "ADMIN")   // access rules are tested in ApiSecurityTest
class RoomControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    RoomService roomService;

    private static final LocalDateTime AVAIL_START = LocalDateTime.of(2030, 1, 7, 10, 0);
    private static final LocalDateTime AVAIL_END = AVAIL_START.plusHours(1);

    private static final RoomResponse EVEREST =
            new RoomResponse(1L, "Everest", 8, 3, Set.of("PROJECTOR"), true);

    @Test
    void createReturns201WithLocationAndBody() throws Exception {
        when(roomService.create(any())).thenReturn(EVEREST);

        mvc.perform(post("/rooms").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Everest","capacity":8,"floor":3,"equipment":["PROJECTOR"]}"""))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/rooms/1"))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Everest"))
                .andExpect(jsonPath("$.active").value(true));

        verify(roomService).create(new CreateRoomRequest("Everest", 8, 3, Set.of("PROJECTOR")));
    }

    @Test
    void createWithInvalidBodyReturns400ProblemDetail() throws Exception {
        mvc.perform(post("/rooms").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"","capacity":0}"""))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].message").value("must not be blank"))
                .andExpect(jsonPath("$.errors[?(@.field == 'capacity')].message").value("must be greater than 0"));

        verifyNoInteractions(roomService);
    }

    @Test
    void createWithDuplicateNameReturns409ProblemDetail() throws Exception {
        when(roomService.create(any()))
                .thenThrow(new BookingConflictException("A room named 'Everest' already exists"));

        mvc.perform(post("/rooms").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Everest","capacity":8,"floor":3,"equipment":[]}"""))
                .andExpect(status().isConflict())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Conflict"))
                .andExpect(jsonPath("$.detail").value("A room named 'Everest' already exists"))
                .andExpect(jsonPath("$.timestamp").value(FixedClockTestConfig.NOW.toString()));
    }

    @Test
    void createWithMalformedJsonReturns400() throws Exception {
        mvc.perform(post("/rooms").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(roomService);
    }

    @Test
    void listReturnsPageWithDefaults() throws Exception {
        Pageable expected = PageRequest.of(0, 20, Sort.by("id"));
        when(roomService.list(eq(expected))).thenReturn(new PageImpl<>(List.of(EVEREST), expected, 1));

        mvc.perform(get("/rooms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Everest"))
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void listPassesPagingParameters() throws Exception {
        Pageable expected = PageRequest.of(2, 5, Sort.by(Sort.Direction.DESC, "name"));
        when(roomService.list(eq(expected))).thenReturn(new PageImpl<>(List.of(), expected, 10));

        mvc.perform(get("/rooms").param("page", "2").param("size", "5").param("sort", "name,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.number").value(2))
                .andExpect(jsonPath("$.page.size").value(5));
    }

    @Test
    void listCapsPageSizeAt100() throws Exception {
        Pageable expected = PageRequest.of(0, 100, Sort.by("id"));
        when(roomService.list(eq(expected))).thenReturn(new PageImpl<>(List.of(), expected, 0));

        mvc.perform(get("/rooms").param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(100));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "[\"string\"]",   // Swagger UI's placeholder
            "password,desc",  // not a room property
    })
    void listWithUnknownSortPropertyReturns400(String sort) throws Exception {
        mvc.perform(get("/rooms").param("sort", sort))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.title").value("Invalid sort"))
                .andExpect(jsonPath("$.detail").value(containsString("Allowed: capacity, floor, id, name")));

        verifyNoInteractions(roomService);
    }

    @Test
    void getReturnsRoom() throws Exception {
        when(roomService.get(1L)).thenReturn(EVEREST);

        mvc.perform(get("/rooms/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Everest"))
                .andExpect(jsonPath("$.equipment[0]").value("PROJECTOR"));
    }

    @Test
    void getMissingRoomReturns404ProblemDetail() throws Exception {
        when(roomService.get(99L)).thenThrow(new ResourceNotFoundException("Room 99 not found"));

        mvc.perform(get("/rooms/99"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Resource not found"))
                .andExpect(jsonPath("$.detail").value("Room 99 not found"))
                .andExpect(jsonPath("$.timestamp").value(FixedClockTestConfig.NOW.toString()));
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void unexpectedExceptionReturnsGeneric500AndLogsStackTrace(CapturedOutput output) throws Exception {
        when(roomService.get(1L)).thenThrow(new IllegalStateException("secret internal detail"));

        mvc.perform(get("/rooms/1"))
                .andExpect(status().isInternalServerError())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.title").value("Internal Server Error"))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred. Please try again later."))
                .andExpect(jsonPath("$.timestamp").value(FixedClockTestConfig.NOW.toString()))
                .andExpect(content().string(not(containsString("secret internal detail"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));

        assertThat(output).contains("Unhandled exception")
                .contains("java.lang.IllegalStateException: secret internal detail")
                .contains("at com.sacumen.roombook"); // stack trace frames were logged
    }

    @Test
    void availableReturnsRoomsAndDefaultsCapacityTo1() throws Exception {
        when(roomService.findAvailable(AVAIL_START, AVAIL_END, 1)).thenReturn(List.of(EVEREST));

        mvc.perform(get("/rooms/available")
                        .param("start", "2030-01-07T10:00:00").param("end", "2030-01-07T11:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].name").value("Everest"));

        verify(roomService).findAvailable(AVAIL_START, AVAIL_END, 1);
        verify(roomService, never()).get(any()); // "/available" is not mistaken for /rooms/{id}
    }

    @Test
    void availablePassesCapacity() throws Exception {
        when(roomService.findAvailable(AVAIL_START, AVAIL_END, 6)).thenReturn(List.of());

        mvc.perform(get("/rooms/available")
                        .param("start", "2030-01-07T10:00:00").param("end", "2030-01-07T11:00:00")
                        .param("capacity", "6"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        verify(roomService).findAvailable(AVAIL_START, AVAIL_END, 6);
    }

    @ParameterizedTest(name = "[{index}] {0} -> 400")
    @CsvSource(delimiter = '|', value = {
            "capacity 0         | start=2030-01-07T10:00:00&end=2030-01-07T11:00:00&capacity=0",
            "capacity negative  | start=2030-01-07T10:00:00&end=2030-01-07T11:00:00&capacity=-3",
            "capacity not a number | start=2030-01-07T10:00:00&end=2030-01-07T11:00:00&capacity=many",
            "start missing      | end=2030-01-07T11:00:00",
            "end missing        | start=2030-01-07T10:00:00",
            "start malformed    | start=07-01-2030 10:00&end=2030-01-07T11:00:00",
    })
    void availableWithBadParametersReturns400ProblemDetail(String caseName, String query) throws Exception {
        mvc.perform(get("/rooms/available?" + query))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(roomService);
    }

    @Test
    void availableWithIntervalBreakingBookingRuleReturns400() throws Exception {
        when(roomService.findAvailable(AVAIL_START, AVAIL_END, 1))
                .thenThrow(new BookingRuleViolationException("Booking must be within business hours 09:00–19:00"));

        mvc.perform(get("/rooms/available")
                        .param("start", "2030-01-07T10:00:00").param("end", "2030-01-07T11:00:00"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.title").value("Booking rule violated"))
                .andExpect(jsonPath("$.detail").value("Booking must be within business hours 09:00–19:00"));
    }

    @Test
    void getWithNonNumericIdReturns400() throws Exception {
        mvc.perform(get("/rooms/abc")).andExpect(status().isBadRequest());

        verifyNoInteractions(roomService);
    }

    @Test
    void updateReturns200() throws Exception {
        RoomResponse updated = new RoomResponse(1L, "Everest II", 12, null, Set.of(), true);
        when(roomService.update(eq(1L), any())).thenReturn(updated);

        mvc.perform(put("/rooms/1").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Everest II","capacity":12}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Everest II"))
                .andExpect(jsonPath("$.capacity").value(12));

        verify(roomService).update(1L, new UpdateRoomRequest("Everest II", 12, null, null));
    }

    @Test
    void updateWithInvalidBodyReturns400() throws Exception {
        mvc.perform(put("/rooms/1").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Everest","capacity":-5}"""))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(roomService);
    }

    @Test
    void deactivateReturns200WithInactiveRoom() throws Exception {
        when(roomService.deactivate(1L)).thenReturn(new RoomResponse(1L, "Everest", 8, 3, Set.of(), false));

        mvc.perform(patch("/rooms/1/deactivate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }
}
