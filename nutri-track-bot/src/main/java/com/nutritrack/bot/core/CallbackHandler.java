package com.nutritrack.bot.core;

import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Optional;

/**
 * Handles inline-keyboard button presses whose callback data is namespaced with {@link #feature()}
 * (see {@link CallbackData}). Register an implementation as a Spring bean; {@link UpdateProcessor}
 * routes matching callbacks to it before the step state machine. Runs on the chat's ordered lane.
 */
public interface CallbackHandler {

    /** The {@code <feature>} prefix this handler owns, e.g. {@code "diary"}. */
    String feature();

    /**
     * @return a message to send, or empty if the handler already did everything (e.g. edited a message).
     */
    Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data);
}
