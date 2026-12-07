package com.sacumen.roombook.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.DateTimeSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * API metadata for springdoc (/v3/api-docs, /swagger-ui.html). The business rules in the description are
 * read from {@link BookingProperties}, so the docs always match the configured limits.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    private static final String BASIC_AUTH = "basicAuth";
    private static final String PROBLEM_DETAIL = "ProblemDetail";

    @Bean
    public OpenAPI roomBookOpenApi(BookingProperties rules,
                                   // Implementation-Version from the jar manifest; "dev" when run from the IDE
                                   @Value("${spring.application.version:dev}") String version) {
        String description = """
                Book meeting rooms without double-booking.

                Rules for a booking:
                - Intervals are half-open [start, end): back-to-back bookings are allowed.
                - Duration %d–%d minutes, within business hours %s–%s (%s), same day, not in the past.
                - Inactive rooms cannot be booked. Cancelled bookings never block a slot.

                Authentication: HTTP Basic on every operation (click Authorize).
                - USER: read rooms; create, view, search and cancel bookings.
                - ADMIN: everything USER can, plus create, update and deactivate rooms.

                Date-times are local, without an offset, in the business time zone above.
                Errors are returned as RFC 9457 ProblemDetail (application/problem+json).
                """.formatted(rules.minDuration().toMinutes(), rules.maxDuration().toMinutes(),
                rules.openTime(), rules.closeTime(), rules.zone());

        return new OpenAPI()
                .info(new Info()
                        .title("RoomBook API")
                        .version(version)
                        .description(description))
                // Every operation needs HTTP Basic credentials; Swagger UI shows an "Authorize" button for them.
                .components(new Components().addSecuritySchemes(BASIC_AUTH,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic")))
                .addSecurityItem(new SecurityRequirement().addList(BASIC_AUTH));
    }

    /**
     * Completes what annotations cannot: the real ProblemDetail shape, and the responses every operation can give.
     * Without the 401/500 entries Swagger UI labels them "Undocumented".
     */
    @Bean
    public OpenApiCustomizer problemDetailResponses() {
        return openApi -> {
            openApi.getComponents().addSchemas(PROBLEM_DETAIL, problemDetailSchema());
            openApi.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
                ApiResponses responses = operation.getResponses();
                responses.putIfAbsent("401", problemResponse("Missing or wrong credentials"));
                responses.putIfAbsent("500", problemResponse("Unexpected server error; details are only in the server log"));
            }));
        };
    }

    /**
     * Spring's ProblemDetail class has a nested "properties" map, but it is written flat: extra members such as
     * timestamp and errors sit next to title and status. Describe the JSON as clients receive it.
     */
    private static Schema<?> problemDetailSchema() {
        Schema<?> fieldError = new ObjectSchema()
                .addProperty("field", new StringSchema().example("capacity"))
                .addProperty("message", new StringSchema().example("must be greater than 0"));
        return new ObjectSchema()
                .description("RFC 9457 problem details")
                .addProperty("type", new StringSchema().format("uri").example("about:blank"))
                .addProperty("title", new StringSchema().example("Conflict"))
                .addProperty("status", new IntegerSchema().example(409))
                .addProperty("detail", new StringSchema().example("Room 1 is already booked between 2030-01-07T10:00 and 2030-01-07T11:00"))
                .addProperty("instance", new StringSchema().format("uri").example("/bookings"))
                .addProperty("timestamp", new DateTimeSchema().description("When the error occurred (UTC)"))
                .addProperty("errors", new ArraySchema().items(fieldError)
                        .description("Invalid fields; only on 400 for an invalid request body"));
    }

    private static ApiResponse problemResponse(String description) {
        return new ApiResponse().description(description).content(new Content().addMediaType(
                "application/problem+json",
                new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM_DETAIL))));
    }
}
