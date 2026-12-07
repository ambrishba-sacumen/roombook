package com.sacumen.roombook.room.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sacumen.roombook.TestcontainersConfiguration;
import com.sacumen.roombook.room.entity.Room;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * findByIdForUpdate against real PostgreSQL. Not wrapped in a test transaction: each step runs in
 * its own committed transaction so that two transactions can really compete for the row lock.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RoomRepositoryLockTest {

    @Autowired
    RoomRepository rooms;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    void secondLockerGivesUpAfterAboutThreeSecondsWhileRowIsLocked() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        Long roomId = tx.execute(s -> rooms.save(new Room("Lock-" + UUID.randomUUID(), 4, 1, Set.of())).getId());

        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> tx.executeWithoutResult(s -> {
            rooms.findByIdForUpdate(roomId).orElseThrow();   // takes the row lock
            locked.countDown();
            try {
                release.await(20, TimeUnit.SECONDS);         // holds it until the test is done
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));

        try {
            assertThat(locked.await(10, TimeUnit.SECONDS)).as("first transaction holds the lock").isTrue();

            long startNanos = System.nanoTime();
            assertThatThrownBy(() -> tx.executeWithoutResult(s -> rooms.findByIdForUpdate(roomId)))
                    .isInstanceOf(PessimisticLockingFailureException.class);
            Duration waited = Duration.ofNanos(System.nanoTime() - startNanos);

            assertThat(waited).as("waited for the 3 s lock timeout, then gave up")
                    .isBetween(Duration.ofMillis(2500), Duration.ofSeconds(10));
        } finally {
            release.countDown();
            holder.get(20, TimeUnit.SECONDS);
        }
    }

    @Test
    void lockIsFreeAgainOnceTheHolderCommits() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        Long roomId = tx.execute(s -> rooms.save(new Room("Lock-" + UUID.randomUUID(), 4, 1, Set.of())).getId());

        tx.executeWithoutResult(s -> rooms.findByIdForUpdate(roomId).orElseThrow());

        Optional<Room> relocked = tx.execute(s -> rooms.findByIdForUpdate(roomId));
        assertThat(relocked).isPresent();
    }
}
