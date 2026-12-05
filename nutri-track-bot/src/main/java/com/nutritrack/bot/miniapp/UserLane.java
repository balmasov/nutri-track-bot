package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.core.ChatOrderedExecutor;
import org.springframework.stereotype.Component;

import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Runs a Mini App change of a user's state on that user's {@link ChatOrderedExecutor} lane (lane = user id =
 * private chat id), so it never interleaves with the user's chat updates or scheduled jobs, and waits for it.
 */
@Component
public class UserLane {

    static final long TIMEOUT_SECONDS = 30;

    private final ChatOrderedExecutor executor;

    public UserLane(ChatOrderedExecutor executor) {
        this.executor = executor;
    }

    public <T> T call(long userId, Supplier<T> task) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<RuntimeException> failure = new AtomicReference<>();
        try {
            // Expected failures (404, 409) are passed back instead of being logged as failed lane tasks.
            executor.execute(userId, () -> {
                try {
                    result.set(task.get());
                } catch (RuntimeException e) {
                    failure.set(e);
                }
            }).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (failure.get() != null) {
                throw failure.get();
            }
            return result.get();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted", e);
        } catch (TimeoutException | CancellationException e) {
            throw new IllegalStateException("User lane busy", e);
        }
    }

    public void run(long userId, Runnable task) {
        call(userId, () -> {
            task.run();
            return null;
        });
    }
}
