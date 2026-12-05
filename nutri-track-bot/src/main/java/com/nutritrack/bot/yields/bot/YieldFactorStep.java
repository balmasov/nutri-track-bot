package com.nutritrack.bot.yields.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.exception.WrongInputException;
import com.nutritrack.bot.food.rawcooked.UserYieldRepository;
import com.nutritrack.bot.food.rawcooked.YieldConversionService;
import com.nutritrack.bot.food.rawcooked.YieldFactors;
import com.nutritrack.bot.food.rawcooked.YieldMath;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** "My factor": the user types the factor ({@code 2.8}, {@code ×2,8}) of the food in {@code yield_pending}. */
@Component
public class YieldFactorStep implements StepService {

    private static final Pattern FACTOR = Pattern.compile("[×xх*]?\\s*(\\d{1,2}(?:[.,]\\d{1,3})?)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final YieldBotService screens;
    private final YieldConversionService conversions;
    private final UserYieldRepository yields;
    private final UserProfileService profiles;
    private final DialogSteps dialog;
    private final DiaryTexts t;

    public YieldFactorStep(YieldBotService screens, YieldConversionService conversions, UserYieldRepository yields,
                           UserProfileService profiles, DialogSteps dialog, DiaryTexts t) {
        this.screens = screens;
        this.conversions = conversions;
        this.yields = yields;
        this.profiles = profiles;
        this.dialog = dialog;
        this.t = t;
    }

    @Override
    public UserStep step() {
        return UserStep.YIELD_FACTOR;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        Locale locale = update.getLocale();
        long userId = update.getTelegramUser().getId();
        Optional<YieldConversionService.Target> target = yields.pending(userId).flatMap(conversions::target);
        if (dialog.leavesDialog(update, locale) || target.isEmpty()) {
            return dialog.finishAndRoute(user, update);
        }
        Optional<Double> factor = parse(update.getUserMsg()).filter(YieldFactors::plausible);
        if (factor.isEmpty()) {
            throw new WrongInputException(t.msg(MessageKey.YIELD_FACTOR_INVALID, locale,
                    DiaryTexts.number(YieldMath.MIN_YIELD, 1), DiaryTexts.number(YieldMath.MAX_YIELD, 1)).replace("%", "%%"));
        }
        dialog.finish(user);
        yields.clearPending(userId);
        return screens.saveFactor(profiles.getOrCreate(userId), locale, target.get(), factor.get())
                .send(update.getChatId());
    }

    static Optional<Double> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher m = FACTOR.matcher(text.strip());
        return m.matches() ? Optional.of(Double.parseDouble(m.group(1).replace(',', '.'))) : Optional.empty();
    }
}
