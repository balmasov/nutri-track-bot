package com.nutritrack.bot.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.Update;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;

/**
 * Hands updates from any transport (long polling today, a webhook controller later) to
 * {@link UpdateProcessor} on the chat's ordered lane. Returns immediately and never throws,
 * so one bad update can't stop the polling loop.
 */
@Component
public class UpdateDispatcher {

    private static final Logger logger = LoggerFactory.getLogger(UpdateDispatcher.class);

    private final ChatOrderedExecutor executor;
    private final UpdateProcessor processor;

    public UpdateDispatcher(ChatOrderedExecutor executor, UpdateProcessor processor) {
        this.executor = executor;
        this.processor = processor;
    }

    public CompletableFuture<Void> dispatch(Update update) {
        try {
            return executor.execute(UpdateKeys.orderingKey(update), () -> processor.process(update));
        } catch (RejectedExecutionException e) {
            logger.warn("Dropping update {}: application is shutting down", update.getUpdateId());
            return CompletableFuture.failedFuture(e);
        } catch (Exception e) {
            logger.error("Failed to dispatch update {}", update.getUpdateId(), e);
            return CompletableFuture.failedFuture(e);
        }
    }
}
