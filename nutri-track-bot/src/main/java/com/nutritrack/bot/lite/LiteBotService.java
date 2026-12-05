package com.nutritrack.bot.lite;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.Screen;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Texts and buttons of the lite-mode offer (callback feature {@code lite}). Neutral wording. */
@Service
public class LiteBotService {

    public static final String FEATURE = "lite";
    public static final String ON = "on";
    public static final String NO = "no";

    private final DiaryTexts t;
    private final LiteModeService lite;

    public LiteBotService(DiaryTexts t, LiteModeService lite) {
        this.t = t;
        this.lite = lite;
    }

    /** {@code screen}, with the one-time offer appended if it is due for the user now (then it is never due again). */
    public Screen offerIfDue(long userId, Screen screen, Locale locale) {
        return lite.claimOffer(userId) ? withOffer(screen, locale) : screen;
    }

    /** {@code screen} with the offer appended (text and a row of two buttons). */
    public Screen withOffer(Screen screen, Locale locale) {
        List<List<InlineKeyboardButton>> rows = new ArrayList<>(screen.rows());
        rows.add(List.of(
                Screen.button(t.msg(MessageKey.LITE_BUTTON_TRY, locale), CallbackData.of(FEATURE, ON)),
                Screen.button(t.msg(MessageKey.LITE_BUTTON_NO, locale), CallbackData.of(FEATURE, NO))));
        return new Screen(screen.text() + "\n\n" + t.msg(MessageKey.LITE_OFFER, locale), List.copyOf(rows));
    }
}
