package com.sacumen.roombook.config;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sacumen.roombook.TestUsers;
import com.sacumen.roombook.booking.controller.BookingController;
import com.sacumen.roombook.booking.dto.BookingResponse;
import com.sacumen.roombook.booking.entity.BookingStatus;
import com.sacumen.roombook.booking.service.BookingService;
import com.sacumen.roombook.common.error.FixedClockTestConfig;
import com.sacumen.roombook.room.controller.RoomController;
import com.sacumen.roombook.room.dto.RoomResponse;
import com.sacumen.roombook.room.service.RoomService;
import java.time.LocalDateTime;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** The access rules of SecurityConfig, with the real accounts from application-test.yml. */
@WebMvcTest({RoomController.class, BookingController.class})
@Import({FixedClockTestConfig.class, SecurityConfig.class, UserAccountsConfig.class})
@ActiveProfiles("test")
class ApiSecurityTest {

    private static final String ROOM_JSON = """
            {"name":"Everest","capacity":8,"floor":3,"equipment":[]}""";
    private static final RoomResponse EVEREST = new RoomResponse(1L, "Everest", 8, 3, Set.of(), true);
    private static final LocalDateTime START = LocalDateTime.of(2030, 1, 7, 10, 0);
    private static final BookingResponse STANDUP = new BookingResponse(
            10L, 1L, "Everest", "alice", "Standup", START, START.plusHours(1), BookingStatus.CONFIRMED, null);

    @Autowired
    MockMvc mvc;

    @MockitoBean
    RoomService roomService;

    @MockitoBean
    BookingService bookingService;

    @Test
    void noCredentialsIs401ProblemDetailWithBasicChallenge() throws Exception {
        mvc.perform(get("/rooms/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"RoomBook\""))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.timestamp").value(FixedClockTestConfig.NOW.toString()));

        verifyNoInteractions(roomService);
    }

    @ParameterizedTest(name = "{0} / {1}")
    @CsvSource({
            "test-user,  wrong-password",   // known user, wrong password
            "nobody,     user-secret",      // unknown user
    })
    void badCredentialsAre401WithTheSameBody(String username, String password) throws Exception {
        mvc.perform(get("/rooms/1").with(httpBasic(username, password)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, containsString("Basic")))
                .andExpect(jsonPath("$.detail").value("Valid credentials are required to access this resource"));

        verifyNoInteractions(roomService);
    }

    @Test
    void userCanReadRooms() throws Exception {
        when(roomService.get(1L)).thenReturn(EVEREST);

        mvc.perform(get("/rooms/1").with(asUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Everest"));
    }

    @Test
    void userCanCreateAndCancelBookings() throws Exception {
        when(bookingService.create(any())).thenReturn(STANDUP);
        when(bookingService.cancel(10L)).thenReturn(STANDUP);

        mvc.perform(post("/bookings").with(asUser()).contentType(MediaType.APPLICATION_JSON).content("""
                        {"roomId":1,"organiser":"alice","title":"Standup",
                         "start":"2030-01-07T10:00:00","end":"2030-01-07T11:00:00"}"""))
                .andExpect(status().isCreated());
        mvc.perform(post("/bookings/10/cancel").with(asUser()))
                .andExpect(status().isOk());
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "POST,  /rooms",
            "PUT,   /rooms/1",
            "PATCH, /rooms/1/deactivate",
    })
    void userCannotManageRooms(String method, String path) throws Exception {
        MockHttpServletRequestBuilder request = request(HttpMethod.valueOf(method), path)
                .with(asUser()).contentType(MediaType.APPLICATION_JSON).content(ROOM_JSON);

        mvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.title").value("Forbidden"));

        verifyNoInteractions(roomService);
    }

    @Test
    void adminCanManageRooms() throws Exception {
        when(roomService.create(any())).thenReturn(EVEREST);
        when(roomService.update(eq(1L), any())).thenReturn(EVEREST);
        when(roomService.deactivate(1L)).thenReturn(EVEREST);

        mvc.perform(post("/rooms").with(asAdmin()).contentType(MediaType.APPLICATION_JSON).content(ROOM_JSON))
                .andExpect(status().isCreated());
        mvc.perform(put("/rooms/1").with(asAdmin()).contentType(MediaType.APPLICATION_JSON).content(ROOM_JSON))
                .andExpect(status().isOk());
        mvc.perform(patch("/rooms/1/deactivate").with(asAdmin()))
                .andExpect(status().isOk());
    }

    @Test
    void adminCanDoWhatAUserCan() throws Exception {
        when(bookingService.getById(10L)).thenReturn(STANDUP);

        mvc.perform(get("/bookings/10").with(asAdmin()))
                .andExpect(status().isOk());
    }

    @Test
    void noSessionIsCreated() throws Exception {
        when(roomService.get(1L)).thenReturn(EVEREST);

        mvc.perform(get("/rooms/1").with(asUser()))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    private static RequestPostProcessor asUser() {
        return httpBasic(TestUsers.USER, TestUsers.USER_PASSWORD);
    }

    private static RequestPostProcessor asAdmin() {
        return httpBasic(TestUsers.ADMIN, TestUsers.ADMIN_PASSWORD);
    }
}
