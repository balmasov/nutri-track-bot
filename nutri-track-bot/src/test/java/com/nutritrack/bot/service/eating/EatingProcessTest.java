package com.nutritrack.bot.service.eating;

import com.nutritrack.bot.repository.SqlQuery;
import com.nutritrack.bot.repository.model.FoodState;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.AbstractStepTest;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.util.Arrays;
import java.util.List;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.Replies.replyKeyboardButtons;
import static com.nutritrack.bot.support.TestUpdates.callback;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

class EatingProcessTest extends AbstractStepTest {

    @Test
    void eatingButtonListsCookedFood() {
        givenUserStep(UserStep.STEEPLES);
        givenFoods(SqlQuery.GET_USER_COOKED_FOOD, food(null, 200.0, 430.0));

        SendMessage reply = send(text("Eating"));

        assertThat(reply.getText()).isEqualTo("Select a food item:");
        List<InlineKeyboardButton> buttons = inlineButtons(reply);
        assertThat(buttons).singleElement().satisfies(button -> {
            assertThat(button.getText()).isEqualTo("rice; raw: 200.0; prepared: 430.0");
            assertThat(button.getCallbackData()).isEqualTo("1");
        });
        verifyUserStepSaved(UserStep.EATING_NAMING);
    }

    @Test
    void eatingWithoutSavedFoodExplainsWhatToDo() {
        givenUserStep(UserStep.STEEPLES);
        givenFoods(SqlQuery.GET_USER_COOKED_FOOD);

        SendMessage reply = send(text("Eating"));

        assertThat(reply.getText()).isEqualTo("You do not have any food saved yet.\n"
                + "Record the prepared food first using the \"Preparing\" button.");
        assertThat(replyKeyboardButtons(reply)).containsExactly("Today", "Log", "Recent", "Recipes");
    }

    @Test
    void choosingFoodAsksForRawPortion() {
        givenUserStep(UserStep.EATING_NAMING);
        givenFoods(SqlQuery.GET_FOOD_BY_ID, food(FoodState.COOKED, 200.0, 430.0));

        SendMessage reply = send(callback("1", 77));

        assertThat(reply.getText()).isEqualTo("How many grams of raw rice do you want to eat?");
        List<EditMessageText> edits = bot.edited();
        assertThat(edits).singleElement().satisfies(edit -> {
            assertThat(edit.getMessageId()).isEqualTo(77);
            assertThat(edit.getText()).isEqualTo("Your choice was: rice");
        });
        verify(foodSql).execute(sql(SqlQuery.UPDATE_FOOD),
                Arrays.asList(430.0, FOOD_NAME, 200.0, FoodState.CALCULATING, USER_ID, FOOD_ID));
        verifyUserStepSaved(UserStep.EATING_CALCULATION);
    }

    @Test
    void typingInsteadOfChoosingFoodAsksToUseButtons() {
        givenUserStep(UserStep.EATING_NAMING);

        SendMessage reply = send(text("rice"));

        assertThat(reply.getText()).isEqualTo("I'm sorry, but it seems you made a mistake. Please try to correct this:\n"
                + "Please choose an option from the buttons that were provided");
    }

    @Test
    void rawPortionIsConvertedToPreparedWeight() {
        givenUserStep(UserStep.EATING_CALCULATION);
        givenFoods(SqlQuery.GET_CALCULATION_FOOD, food(FoodState.CALCULATING, 200.0, 430.0));

        SendMessage reply = send(text("35"));

        // 35 g raw / 200 g raw * 430 g cooked
        assertThat(reply.getText()).isEqualTo("You need 75.25 grams of prepared rice");
        assertThat(replyKeyboardButtons(reply)).containsExactly("Today", "Log", "Recent", "Recipes");
        verify(foodSql).execute(sql(SqlQuery.UPDATE_FOOD),
                Arrays.asList(430.0, FOOD_NAME, 200.0, FoodState.COOKED, USER_ID, FOOD_ID));
        verifyUserStepSaved(UserStep.STEEPLES);
    }
}
