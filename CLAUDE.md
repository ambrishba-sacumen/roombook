# RoomBook – Meeting Room Booking API

## Stack
Java 21, Spring Boot 3, Spring Data JPA, PostgreSQL 16 (Docker Compose),JUnit5,Testcontainers,Maven.

## Conventions                                                                                                                                                                  
- Package by feature, then by layer: room/ and booking/ each contain controller/, service/, repository/, entity/, dto/. Shared code in common/error/ and config/.
- Controllers use request/response DTOs as Java records. Never expose entities.
- All errors return Spring ProblemDetail via one @RestControllerAdvice.
- Inject java.time.Clock; never call LocalDateTime.now() directly.
- Business rules read from BookingProperties (@ConfigurationProperties), never hard-coded.

## Business rules
- Intervals are half-open [start, end). Back-to-back bookings are allowed.
- Overlap: existing.start < new.end AND existing.end > new.start, CONFIRMED only.
- Duration 15 min – 4 h; within business hours; not in the past.
- Inactive rooms cannot be booked.
- Cancel = status CANCELLED (soft). Cancelled bookings never block a slot.

## HTTP status mapping
400 validation · 404 not found · 409 overlap / concurrent conflict / inactive room / already cancelled · 201 + Location on create.

## Concurrency (do not change without asking)
createBooking is @Transactional and locks the Room row with PESSIMISTIC_WRITE
before the overlap check. Two concurrent requests for the same slot: exactly one 201.

## Testing
- Overlap matrix as @ParameterizedTest.
- Controller tests: @WebMvcTest + MockMvc. Repository tests: @DataJpaTest.
- Concurrency test: @SpringBootTest(RANDOM_PORT), ExecutorService + CountDownLatch, NO @Transactional on the test class.