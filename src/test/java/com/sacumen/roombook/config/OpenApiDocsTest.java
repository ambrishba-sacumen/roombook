package com.sacumen.roombook.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.sacumen.roombook.TestUsers;
import com.sacumen.roombook.TestcontainersConfiguration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** The generated OpenAPI document, as Swagger UI reads it. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class OpenApiDocsTest {

    @Autowired
    TestRestTemplate anonymous;

    String docs;

    @BeforeEach
    void loadDocs() {
        docs = anonymous.getForObject("/v3/api-docs", String.class);
    }

    /** Paging has defaults, so Swagger UI must not force page/size/sort (or a "pageable" object) on the user. */
    @ParameterizedTest
    @ValueSource(strings = {"/rooms", "/bookings"})
    void listParametersAreSeparateAndOptional(String path) {
        List<Map<String, Object>> parameters = JsonPath.read(docs, "$.paths['" + path + "'].get.parameters");

        assertThat(parameters).extracting(p -> p.get("name")).contains("page", "size", "sort").doesNotContain("pageable");
        assertThat(parameters).allSatisfy(p -> assertThat(p.get("required")).isNotEqualTo(true));
    }

    @Test
    void everyOperationDocuments401And500AsProblemJson() {
        List<Map<String, Object>> operations = JsonPath.read(docs, "$.paths.*.*");

        assertThat(operations).isNotEmpty().allSatisfy(operation -> {
            Map<String, Object> responses = JsonPath.read(operation, "$.responses");
            assertThat(responses).containsKeys("401", "500");
            assertThat(JsonPath.<Map<String, Object>>read(operation, "$.responses.401.content"))
                    .containsKey("application/problem+json");
        });
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "post,  /rooms",
            "put,   /rooms/{id}",
            "patch, /rooms/{id}/deactivate",
    })
    void adminOnlyOperationsDocument403(String method, String path) {
        Map<String, Object> responses = JsonPath.read(docs, "$.paths['" + path + "']." + method + ".responses");

        assertThat(responses).containsKey("403");
    }

    @Test
    void problemDetailSchemaMatchesTheJsonClientsReceive() {
        Map<String, Object> properties = JsonPath.read(docs, "$.components.schemas.ProblemDetail.properties");

        assertThat(properties).containsKeys("title", "status", "detail", "timestamp", "errors")
                .doesNotContainKey("properties");
    }

    @Test
    void successResponsesAreJson() {
        Map<String, Object> content = JsonPath.read(docs, "$.paths['/rooms/{id}'].get.responses.200.content");

        assertThat(content).containsOnlyKeys("application/json");
    }

    /** What Swagger UI pre-fills in "Try it out" must pass validation, not come back as 400. */
    @Test
    void roomRequestExampleIsValid() {
        Map<String, Object> properties = JsonPath.read(docs, "$.components.schemas.CreateRoomRequest.properties");
        Map<String, Object> example = new LinkedHashMap<>();
        properties.forEach((name, schema) -> example.put(name, JsonPath.read(schema, "$.example")));

        int status = anonymous.withBasicAuth(TestUsers.ADMIN, TestUsers.ADMIN_PASSWORD)
                .postForEntity("/rooms", example, String.class).getStatusCode().value();

        // 409 is fine: another test in this shared database may already have created the example room.
        assertThat(status).isIn(201, 409);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CreateBookingRequest", "RecurringBookingRequest"})
    void bookingRequestExamplesFollowTheRules(String schema) {
        String start = JsonPath.read(docs, "$.components.schemas." + schema + ".properties.start.example");
        String end = JsonPath.read(docs, "$.components.schemas." + schema + ".properties.end.example");

        // Local date-times (no offset), end after start: Swagger UI's default would be "now" with a Z, start == end.
        assertThat(start).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}");
        assertThat(end).isGreaterThan(start);
    }
}
