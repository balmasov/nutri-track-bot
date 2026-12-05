package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.DiaryRepository;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.exception.WrongInputException;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.keyboard.KeyboardService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

/** "Save meal" on the today screen: the user types the name of the saved meal. */
@Component
public class SavedMealNamingStep implements StepService {

    static final int NAME_MAX = 64;

    private final DiaryService diary;
    private final DiaryRepository repository;
    private final DialogSteps dialog;
    private final KeyboardService keyboards;
    private final DiaryTexts t;

    public SavedMealNamingStep(DiaryService diary, DiaryRepository repository, DialogSteps dialog,
                               KeyboardService keyboards, DiaryTexts t) {
        this.diary = diary;
        this.repository = repository;
        this.dialog = dialog;
        this.keyboards = keyboards;
        this.t = t;
    }

    @Override
    public UserStep step() {
        return UserStep.SAVED_MEAL_NAMING;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        Locale locale = update.getLocale();
        if (dialog.leavesDialog(update, locale)) {
            return dialog.finishAndRoute(user, update);
        }
        String name = update.getUserMsg().strip();
        if (name.isEmpty() || name.length() > NAME_MAX) {
            throw new WrongInputException(t.msg(MessageKey.SAVE_MEAL_BAD_NAME, locale, NAME_MAX));
        }
        long userId = update.getTelegramUser().getId();
        Optional<DiaryRepository.Pending> pending = repository.pending(userId)
                .filter(p -> p.saveDate() != null && p.saveMeal() != null);
        dialog.finish(user);
        if (pending.isEmpty()) {
            return keyboards.createMainMenuKeyboard(update, MessageKey.SAVE_MEAL_EMPTY);
        }
        int items = diary.saveMeal(userId, pending.get().saveDate(), pending.get().saveMeal(), name);
        repository.setPendingSave(userId, null, null);
        return items == 0
                ? keyboards.createMainMenuKeyboard(update, MessageKey.SAVE_MEAL_EMPTY)
                : keyboards.createMainMenuKeyboard(update, MessageKey.SAVE_MEAL_DONE, name, items);
    }
}
