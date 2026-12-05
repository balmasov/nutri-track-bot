package com.nutritrack.bot.barcode.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.regex.Pattern;

/** "Type the digits": 8, 12, 13 or 14 digits (spaces and dashes allowed) → the same lookup as a scan. */
@Component
public class BarcodeDigitsStep implements StepService {

    static final Pattern DIGITS = Pattern.compile("\\d{8}|\\d{12,14}");

    private final BarcodeBotService barcodeBot;
    private final DialogSteps dialog;
    private final DiaryTexts t;

    public BarcodeDigitsStep(BarcodeBotService barcodeBot, DialogSteps dialog, DiaryTexts t) {
        this.barcodeBot = barcodeBot;
        this.dialog = dialog;
        this.t = t;
    }

    @Override
    public UserStep step() {
        return UserStep.BARCODE_DIGITS;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        Locale locale = update.getLocale();
        if (dialog.leavesDialog(update, locale)) {
            return dialog.finishAndRoute(user, update);
        }
        String digits = update.getUserMsg().strip().replaceAll("[\\s-]", "");
        if (!DIGITS.matcher(digits).matches() || digits.chars().allMatch(c -> c == '0')) {
            return Screen.text(t.msg(MessageKey.BARCODE_DIGITS_INVALID, locale)).send(update.getChatId());
        }
        dialog.finish(user);
        return barcodeBot.typed(update.getTelegramUser().getId(), locale, digits).send(update.getChatId());
    }
}
