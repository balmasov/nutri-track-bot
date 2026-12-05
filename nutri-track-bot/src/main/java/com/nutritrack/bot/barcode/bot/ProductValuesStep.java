package com.nutritrack.bot.barcode.bot;

import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/** Add a product from the label, step 3: Calories, Fat, Carbohydrate, Protein → Atwater check → saved. */
@Component
public class ProductValuesStep implements StepService {

    private final ProductEntryBotService entry;
    private final DialogSteps dialog;

    public ProductValuesStep(ProductEntryBotService entry, DialogSteps dialog) {
        this.entry = entry;
        this.dialog = dialog;
    }

    @Override
    public UserStep step() {
        return UserStep.PRODUCT_VALUES;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        if (dialog.leavesDialog(update, update.getLocale())) {
            return dialog.finishAndRoute(user, update);
        }
        ProductEntryBotService.StepResult result =
                entry.values(update.getTelegramUser().getId(), update.getLocale(), update.getUserMsg());
        switch (result.transition()) {
            case NEXT -> dialog.go(user, UserStep.PRODUCT_VALUES);
            case DONE -> dialog.finish(user);
            case STAY -> {
            }
        }
        return result.screen().send(update.getChatId());
    }
}
