package com.nutritrack.bot.core;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatOrderedExecutorTest {

    private final ChatOrderedExecutor executor = new ChatOrderedExecutor(4, Duration.ofSeconds(5));

    @AfterEach
    void tearDown() {
        executor.destroy();
    }

    @Test
    void tasksOfOneChatRunSequentiallyInSubmissionOrder() throws Exception {
        List<Integer> order = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger running = new AtomicInteger();
        AtomicBoolean overlapped = new AtomicBoolean();

        List<CompletableFuture<Void>> futures = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            int n = i;
            futures.add(executor.execute(42L, () -> {
                if (running.incrementAndGet() > 1) {
                    overlapped.set(true);
                }
                order.add(n);
                running.decrementAndGet();
            }));
        }
        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get(10, TimeUnit.SECONDS);

        assertThat(overlapped).isFalse();
        assertThat(order).isSorted().hasSize(200);
    }

    @Test
    void differentChatsRunInParallel() throws Exception {
        // chat 1 and chat 2 map to different lanes; chat 1 blocks until chat 2 has run.
        assertThat(executor.laneOf(1)).isNotEqualTo(executor.laneOf(2));
        CountDownLatch chat2Ran = new CountDownLatch(1);

        CompletableFuture<Void> chat1 = executor.execute(1L, () -> {
            try {
                if (!chat2Ran.await(5, TimeUnit.SECONDS)) {
                    throw new AssertionError("chat 2 was blocked by chat 1");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        executor.execute(2L, chat2Ran::countDown).get(5, TimeUnit.SECONDS);

        chat1.get(5, TimeUnit.SECONDS);
    }

    @Test
    void aFailingTaskDoesNotStopTheLane() throws Exception {
        CompletableFuture<Void> failed = executor.execute(7L, () -> {
            throw new IllegalStateException("boom");
        });
        CompletableFuture<Void> next = executor.execute(7L, () -> {
        });

        next.get(5, TimeUnit.SECONDS);
        assertThat(failed).isCompletedExceptionally();
    }

    @Test
    void negativeChatIdsAreSupported() throws Exception {
        // Group chats have negative ids.
        assertThat(executor.laneOf(-1001234567890L)).isBetween(0, executor.laneCount() - 1);
        executor.execute(-1001234567890L, () -> {
        }).get(5, TimeUnit.SECONDS);
    }

    @Test
    void shutdownFinishesQueuedTasksThenRejectsNewOnes() {
        AtomicInteger done = new AtomicInteger();
        for (int i = 0; i < 20; i++) {
            executor.execute(i, () -> {
                sleep(20);
                done.incrementAndGet();
            });
        }

        executor.destroy();

        assertThat(done).hasValue(20);
        assertThatThrownBy(() -> executor.execute(1L, () -> {
        })).isInstanceOf(RejectedExecutionException.class);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
