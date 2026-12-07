package com.sacumen.roombook.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.sacumen.roombook.TestUsers;
import com.sacumen.roombook.TestcontainersConfiguration;
import com.sacumen.roombook.booking.dto.CreateBookingRequest;
import com.sacumen.roombook.room.dto.CreateRoomRequest;
import com.sacumen.roombook.room.dto.RoomResponse;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Real HTTP + real PostgreSQL: 20 clients try to book the same slot at the same moment.
 * Deliberately NOT @Transactional, so every request commits (or fails) on its own, as in production.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class BookingConcurrencyTest {

    private static final int THREADS = 20;
    // Far-future Monday, inside business hours (09:00–19:00), 1 hour long.
    private static final LocalDateTime START = LocalDateTime.of(2030, 1, 7, 10, 0);
    private static final LocalDateTime END = START.plusHours(1);

    @Autowired
    TestRestTemplate anonymous;

    @Test
    void exactlyOneOfTwentyConcurrentRequestsForTheSameSlotSucceeds() throws Exception {
        TestRestTemplate rest = anonymous.withBasicAuth(TestUsers.ADMIN, TestUsers.ADMIN_PASSWORD);
        ResponseEntity<RoomResponse> roomCreated = rest.postForEntity("/rooms",
                new CreateRoomRequest("Concurrency-" + UUID.randomUUID(), 10, 1, Set.of()), RoomResponse.class);
        assertThat(roomCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        long roomId = roomCreated.getBody().id();

        CreateBookingRequest sameSlot = new CreateBookingRequest(roomId, "alice", "Race", START, END);
        CountDownLatch ready = new CountDownLatch(THREADS);   // every thread is waiting at the gate
        CountDownLatch startGate = new CountDownLatch(1);     // opened once to release them all together

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    startGate.await();
                    return rest.postForEntity("/bookings", sameSlot, String.class).getStatusCode().value();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).as("all threads ready").isTrue();
            startGate.countDown();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(30, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }

        Map<Integer, Long> countsByStatus = statuses.stream()
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        System.out.println("Concurrent booking status counts: " + countsByStatus);

        assertThat(countsByStatus.getOrDefault(201, 0L)).as("201 Created").isEqualTo(1);
        assertThat(countsByStatus.getOrDefault(409, 0L)).as("409 Conflict").isEqualTo(THREADS - 1);
    }
}
