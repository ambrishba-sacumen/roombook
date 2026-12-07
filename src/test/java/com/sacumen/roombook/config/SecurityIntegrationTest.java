package com.sacumen.roombook.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.sacumen.roombook.TestUsers;
import com.sacumen.roombook.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

/** Full stack over real HTTP: what is public and what needs a login. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class SecurityIntegrationTest {

    @Autowired
    TestRestTemplate anonymous;

    @Test
    void healthIsPublicButHidesDetails() {
        ResponseEntity<String> health = anonymous.getForEntity("/actuator/health", String.class);

        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody()).contains("\"status\":\"UP\"").doesNotContain("components");
    }

    @Test
    void healthShowsDetailsToALoggedInUser() {
        ResponseEntity<String> health = anonymous.withBasicAuth(TestUsers.USER, TestUsers.USER_PASSWORD)
                .getForEntity("/actuator/health", String.class);

        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody()).contains("\"db\"");
    }

    @Test
    void infoNeedsALogin() {
        assertThat(anonymous.getForEntity("/actuator/info", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(anonymous.withBasicAuth(TestUsers.USER, TestUsers.USER_PASSWORD)
                .getForEntity("/actuator/info", String.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void apiDocsArePublic() {
        assertThat(anonymous.getForEntity("/v3/api-docs", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void apiNeedsALogin() {
        ResponseEntity<String> rooms = anonymous.getForEntity("/rooms", String.class);

        assertThat(rooms.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(rooms.getHeaders().getFirst("WWW-Authenticate")).isEqualTo("Basic realm=\"RoomBook\"");
        assertThat(rooms.getBody()).contains("\"title\":\"Unauthorized\"");
    }
}
