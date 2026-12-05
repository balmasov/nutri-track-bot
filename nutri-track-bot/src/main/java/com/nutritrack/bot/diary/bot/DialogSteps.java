package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.entity_service.user_service.UserService;
import com.nutritrack.bot.service.factory.StepFactory;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;

/**
 * Shared exit of the diary's text-input steps: a main-menu button (or a button press) instead of the
 * expected text leaves the dialog and is handled by the main menu.
 */
@Component
public class DialogSteps {

    // StepFactory depends on all StepService beans, so it is resolved lazily.
    private final ObjectProvider<StepFactory> factory;
    private final UserService users;
    private final MainMenuKeyboard menu;

    public DialogSteps(ObjectProvider<StepFactory> factory, UserService users, MainMenuKeyboard menu) {
        this.factory = factory;
        this.users = users;
        this.menu = menu;
    }

    public boolean leavesDialog(CustomUpdate update, Locale locale) {
        String text = update.getUserMsg();
        return text == null || menu.match(text, locale).isPresent()
                || text.startsWith(MainMenuKeyboard.QUICK_PREFIX.strip());
    }

    /** Moves the user to a dialog step (the next text message goes to that step's service). */
    public void go(User user, UserStep step) {
        users.setStep(user, step);
        users.update(user);
    }

    public void finish(User user) {
        users.setStep(user, UserStep.STEEPLES);
        users.update(user);
    }

    public SendMessage finishAndRoute(User user, CustomUpdate update) {
        finish(user);
        return factory.getObject().getService(UserStep.STEEPLES).doStep(user, update);
    }
}
