package com.nutritrack.bot.yields.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.core.CallbackHandler;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.food.rawcooked.UserYieldRepository;
import com.nutritrack.bot.food.rawcooked.YieldConversionService;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

/** Buttons of the raw ↔ cooked conversion ({@code yld:*}, see {@link YieldBotService}); each answers with a new message. */
@Component
public class YieldCallbackHandler implements CallbackHandler {

    private final YieldBotService screens;
    private final YieldConversionService conversions;
    private final UserYieldRepository yields;
    private final DialogSteps dialog;
    private final DiaryTexts t;

    public YieldCallbackHandler(YieldBotService screens, YieldConversionService conversions, UserYieldRepository yields,
                                DialogSteps dialog, DiaryTexts t) {
        this.screens = screens;
        this.conversions = conversions;
        this.yields = yields;
        this.dialog = dialog;
        this.t = t;
    }

    @Override
    public String feature() {
        return YieldBotService.FEATURE;
    }

    @Override
    public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
        long userId = update.getTelegramUser().getId();
        long chatId = update.getChatId();
        Locale locale = update.getLocale();
        return switch (data.action()) {
            case YieldBotService.CONVERT -> data.idAsLong().map(id -> screens.convertCard(userId, locale, id).send(chatId));
            case YieldBotService.LOG -> YieldBotService.LogId.parse(data.id())
                    .map(id -> screens.log(userId, locale, id.rawFoodId(), id.rawGrams()).send(chatId));
            case YieldBotService.SET -> ask(user, userId, data, UserStep.YIELD_FACTOR, MessageKey.YIELD_ASK_FACTOR, locale, chatId);
            case YieldBotService.WEIGH -> ask(user, userId, data, UserStep.YIELD_RAW_WEIGHT, MessageKey.YIELD_ASK_WEIGH, locale, chatId);
            default -> Optional.empty();
        };
    }

    private Optional<SendMessage> ask(User user, long userId, CallbackData data, UserStep step, MessageKey question,
                                      Locale locale, long chatId) {
        return data.idAsLong().flatMap(conversions::target).map(target -> {
            yields.setPending(userId, target.rawFoodId());
            dialog.go(user, step);
            return Screen.text(t.msg(question, locale, target.raw().name())).send(chatId);
        });
    }
}
