package com.nutritrack.bot.core;

import com.nutritrack.bot.telegram.BotProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs tasks so that all tasks for the same chat execute sequentially, in submission order, while
 * different chats run in parallel.
 * <p>
 * Implementation: {@code N} single-thread "lanes"; a chat always maps to lane {@code chatId mod N}.
 * The user dialog state machine ({@code users.step}) is read-modify-written by every update, so two
 * updates of one chat must never run concurrently. <b>Anything that messages a user or touches their
 * state</b> (update processing, and later scheduled jobs such as reminders) must go through
 * {@link #execute(long, Runnable)} with that chat's id.
 * <p>
 * A failing task is logged and never affects other tasks. On shutdown, queued and in-flight tasks are
 * finished (up to {@code bot.executor.shutdown-timeout}): as a {@link SmartLifecycle} it stops after
 * long polling has stopped and before beans such as the connection pool are destroyed.
 */
@Component
public class ChatOrderedExecutor implements SmartLifecycle, DisposableBean {

    /** Stops after the update sources (phase {@link SmartLifecycle#DEFAULT_PHASE}) and before the database pool. */
    public static final int PHASE = SmartLifecycle.DEFAULT_PHASE - 1024;

    private static final Logger logger = LoggerFactory.getLogger(ChatOrderedExecutor.class);

    private final ExecutorService[] lanes;
    private final Duration shutdownTimeout;
    private final AtomicBoolean shutdown = new AtomicBoolean(false);

    @Autowired
    public ChatOrderedExecutor(BotProperties properties) {
        this(properties.executor().threads(), properties.executor().shutdownTimeout());
    }

    public ChatOrderedExecutor(int threads, Duration shutdownTimeout) {
        if (threads < 1) {
            throw new IllegalArgumentException("bot.executor.threads must be >= 1, was " + threads);
        }
        this.shutdownTimeout = shutdownTimeout;
        this.lanes = new ExecutorService[threads];
        for (int i = 0; i < threads; i++) {
            lanes[i] = Executors.newSingleThreadExecutor(laneThreadFactory(i));
        }
    }

    /**
     * Queues {@code task} on the lane of {@code chatId}.
     *
     * @return a future completed when the task has finished (exceptionally if it threw).
     * @throws RejectedExecutionException if the executor is shutting down.
     */
    public CompletableFuture<Void> execute(long chatId, Runnable task) {
        if (shutdown.get()) {
            throw new RejectedExecutionException("ChatOrderedExecutor is shutting down");
        }
        CompletableFuture<Void> result = new CompletableFuture<>();
        lanes[laneOf(chatId)].execute(() -> {
            try {
                task.run();
                result.complete(null);
            } catch (Throwable t) {
                logger.error("Task for chat {} failed", chatId, t);
                result.completeExceptionally(t);
            }
        });
        return result;
    }

    int laneOf(long chatId) {
        return (int) Math.floorMod(chatId, (long) lanes.length);
    }

    public int laneCount() {
        return lanes.length;
    }

    @Override
    public void start() {
        // Lanes are ready from construction; nothing to do.
    }

    @Override
    public boolean isRunning() {
        return !shutdown.get();
    }

    @Override
    public int getPhase() {
        return PHASE;
    }

    @Override
    public void stop() {
        shutdownAndDrain();
    }

    @Override
    public void destroy() {
        shutdownAndDrain();
    }

    /** Stops accepting tasks and waits for queued and in-flight tasks to finish. */
    public void shutdownAndDrain() {
        if (!shutdown.compareAndSet(false, true)) {
            return;
        }
        logger.info("Shutting down chat executor, waiting up to {} for in-flight updates", shutdownTimeout);
        for (ExecutorService lane : lanes) {
            lane.shutdown();
        }
        long deadline = System.nanoTime() + shutdownTimeout.toNanos();
        for (ExecutorService lane : lanes) {
            try {
                long remaining = deadline - System.nanoTime();
                if (!lane.awaitTermination(Math.max(remaining, 0), TimeUnit.NANOSECONDS)) {
                    logger.warn("Chat executor lane did not finish in time; interrupting remaining tasks");
                    lane.shutdownNow();
                }
            } catch (InterruptedException e) {
                lane.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
        logger.info("Chat executor stopped");
    }

    private static ThreadFactory laneThreadFactory(int index) {
        return runnable -> {
            Thread thread = new Thread(runnable, "chat-lane-" + index);
            thread.setDaemon(false);
            return thread;
        };
    }
}
