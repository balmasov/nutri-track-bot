package com.nutritrack.bot.core;

import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.exception.UnknownMessageType;
import com.nutritrack.bot.inline.InlineSearchService;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.entity_service.user_service.UserService;
import com.nutritrack.bot.service.exception.ExceptionService;
import com.nutritrack.bot.service.factory.StepFactory;
import com.nutritrack.bot.service.parser.UpdateParser;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Transport-agnostic entry point for one Telegram update: parse → resolve user and profile (language)
 * → run the step
 * (or a namespaced {@link CallbackHandler}) → send the reply. Inline queries skip all of that and go to
 * {@link InlineSearchService}.
 * <p>
 * Callers must not run two updates of the same chat concurrently; use {@link UpdateDispatcher},
 * which goes through {@link ChatOrderedExecutor}. This method never throws.
 */
@Component
public class UpdateProcessor {

    private static final Logger logger = LoggerFactory.getLogger(UpdateProcessor.class);

    public static final String MDC_UPDATE_ID = "update_id";
    public static final String MDC_USER_ID = "user_id";

    private final UpdateParser updateParser;
    private final UserService userService;
    private final StepFactory stepFactory;
    private final ExceptionService exceptionService;
    private final CountCaloriesBot bot;
    private final UserProfileService profiles;
    private final InlineSearchService inlineSearch;
    private final Map<String, CallbackHandler> callbackHandlers = new HashMap<>();

    public UpdateProcessor(UpdateParser updateParser,
                           UserService userService,
                           StepFactory stepFactory,
                           ExceptionService exceptionService,
                           CountCaloriesBot bot,
                           UserProfileService profiles,
                           InlineSearchService inlineSearch,
                           ObjectProvider<CallbackHandler> callbackHandlers) {
        this.inlineSearch = inlineSearch;
        this.updateParser = updateParser;
        this.userService = userService;
        this.stepFactory = stepFactory;
        this.exceptionService = exceptionService;
        this.bot = bot;
        this.profiles = profiles;
        callbackHandlers.orderedStream().forEach(handler -> {
            CallbackHandler previous = this.callbackHandlers.put(handler.feature(), handler);
            if (previous != null) {
                throw new IllegalStateException("Two CallbackHandler beans for feature " + handler.feature());
            }
        });
    }

    public void process(Update update) {
        putMdc(MDC_UPDATE_ID, update.getUpdateId());
        putMdc(MDC_USER_ID, UpdateKeys.userId(update).orElse(null));
        try {
            if (update.hasInlineQuery()) {
                answerInlineQuery(update);
            } else if (update.hasChosenInlineQuery()) {
                // Only delivered when inline feedback is enabled in BotFather; nothing to do.
                logger.debug("Chosen inline result {}", update.getChosenInlineQuery().getResultId());
            } else {
                doProcess(update);
            }
        } catch (Exception e) {
            // Last line of defence: nothing may escape into the polling loop or the executor.
            logger.error("Unhandled exception while processing update", e);
        } finally {
            MDC.remove(MDC_UPDATE_ID);
            MDC.remove(MDC_USER_ID);
        }
    }

    private static void putMdc(String key, Object value) {
        if (value != null) {
            MDC.put(key, String.valueOf(value));
        }
    }

    private void doProcess(Update rawUpdate) {
        CustomUpdate update = null;

        try {
            update = updateParser.parse(rawUpdate);

            User user = userService.get(update);
            // The profile (created on the first interaction) may override the Telegram language.
            long userId = update.getTelegramUser().getId();
            UserProfile profile = profiles.getOrCreate(userId);
            profiles.rememberTelegramLanguage(userId, update.getLocale());
            update.setLocale(profile.locale(update.getLocale()));

            Optional<RoutedCallback> callback = namespacedCallback(update);
            SendMessage sendMessage = callback.isPresent()
                    ? callback.get().handler().handle(user, update, callback.get().data()).orElse(null)
                    : stepFactory.getService(user.getStep()).doStep(user, update);

            if (sendMessage != null) {
                logger.info("Message to user: {}", sendMessage.getText());
                bot.execute(sendMessage);
            }
            answerCallback(rawUpdate);
        } catch (UnknownMessageType e) {
            logger.error("handleRequest exception: {}", e.getMessage());
        } catch (Exception e) {
            logger.error("handleRequest exception:", e);
            answerCallback(rawUpdate);
            SendMessage sendMessage = exceptionService.handleException(e, update);
            bot.execute(sendMessage);
        }
    }

    /**
     * Inline mode ({@code @bot rice}): answered outside the dialog state machine, so typing in another chat
     * never changes the user's step, creates a user or sends a chat message. A failed answer (e.g. the query
     * expired) is only logged; the client simply shows no results.
     */
    private void answerInlineQuery(Update update) {
        try {
            bot.execute(inlineSearch.answer(update.getInlineQuery()));
        } catch (Exception e) {
            logger.warn("Could not answer inline query {}: {}", update.getInlineQuery().getId(), e.getMessage(), e);
        }
    }

    private void answerCallback(Update rawUpdate) {
        if (rawUpdate.hasCallbackQuery() && rawUpdate.getCallbackQuery().getId() != null) {
            bot.answerCallback(rawUpdate.getCallbackQuery().getId());
        }
    }

    /**
     * Finds the {@link CallbackHandler} owning namespaced callback data ({@code feature:action:id}).
     * Empty when the update is not a callback or no handler owns it; the step machine handles it then.
     */
    private Optional<RoutedCallback> namespacedCallback(CustomUpdate update) {
        if (!update.hasCallbackQuery() || callbackHandlers.isEmpty()) {
            return Optional.empty();
        }
        return CallbackData.parse(update.getCallbackQueryData())
                .flatMap(data -> Optional.ofNullable(callbackHandlers.get(data.feature()))
                        .map(handler -> new RoutedCallback(handler, data)));
    }

    private record RoutedCallback(CallbackHandler handler, CallbackData data) {
    }
}
