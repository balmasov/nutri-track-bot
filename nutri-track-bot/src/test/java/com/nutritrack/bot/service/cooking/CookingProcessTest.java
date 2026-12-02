package com.nutritrack.bot.service.cooking;

import com.nutritrack.bot.repository.SqlQuery;
import com.nutritrack.bot.repository.model.FoodState;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.AbstractStepTest;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Arrays;

import static com.nutritrack.bot.support.Replies.replyKeyboardButtons;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

class CookingProcessTest extends AbstractStepTest {

    @Test
    void preparingButtonAsksForFoodName() {
        givenUserStep(UserStep.STEEPLES);

        SendMessage reply = send(text("Preparing"));

        assertThat(reply.getText()).isEqualTo("What is the name of the food you are preparing?");
        assertThat(reply.getChatId()).isEqualTo("1984");
        verifyUserStepSaved(UserStep.RAW_FOOD_WEIGHING);
    }

    @Test
    void unknownTextInMainMenuIsSearchedAsFoodToLog() {
        givenUserStep(UserStep.STEEPLES);

        // Free text in the main menu is a food to log; the (mocked) food database finds nothing.
        SendMessage reply = send(text("hello"));

        assertThat(reply.getText()).startsWith("Nothing found for \"hello\".");
    }

    @Test
    void recipesButtonOffersThePreparingAndEatingFlows() {
        givenUserStep(UserStep.STEEPLES);

        SendMessage reply = send(text("Recipes"));

        assertThat(reply.getText()).startsWith("Raw → cooked weight of your home-cooked dishes");
        assertThat(replyKeyboardButtons(reply)).containsExactly("Preparing", "Eating", "⬅ Menu");
    }

    @Test
    void foodNameIsSavedAndRawWeightRequested() {
        givenUserStep(UserStep.RAW_FOOD_WEIGHING);

        SendMessage reply = send(text("Rice"));

        assertThat(reply.getText()).isEqualTo("How many grams of raw food did you prepare?");
        verify(foodSql).execute(sql(SqlQuery.SAVE_FOOD),
                Arrays.asList(null, "Rice", null, FoodState.COOKING, USER_ID));
        verifyUserStepSaved(UserStep.COOKED_FOOD_WEIGHING);
    }

    @Test
    void rawWeightIsSavedAndCookedWeightRequested() {
        givenUserStep(UserStep.COOKED_FOOD_WEIGHING);
        givenFoods(SqlQuery.GET_COOKING_FOOD, food(FoodState.COOKING, null, null));

        SendMessage reply = send(text("200"));

        assertThat(reply.getText()).isEqualTo("How many grams does the prepared food weigh?");
        verify(foodSql).execute(sql(SqlQuery.UPDATE_FOOD),
                Arrays.asList(null, FOOD_NAME, 200.0, FoodState.COOKING, USER_ID, FOOD_ID));
        verifyUserStepSaved(UserStep.COOKING_CALCULATION);
    }

    @Test
    void cookedWeightCompletesTheDish() {
        givenUserStep(UserStep.COOKING_CALCULATION);
        givenFoods(SqlQuery.GET_COOKING_FOOD, food(FoodState.COOKING, 200.0, null));

        SendMessage reply = send(text("430"));

        assertThat(reply.getText())
                .isEqualTo("Your food info:\nName: rice\nRaw weight: 200.0 gr\nPrepared weight: 430.0 gr");
        assertThat(replyKeyboardButtons(reply)).containsExactly("Today", "Log", "Recent", "Recipes");
        verify(foodSql).execute(sql(SqlQuery.UPDATE_FOOD),
                Arrays.asList(430.0, FOOD_NAME, 200.0, FoodState.COOKED, USER_ID, FOOD_ID));
        verifyUserStepSaved(UserStep.STEEPLES);
    }

    @Test
    void wrongNumberGetsAFriendlyHint() {
        givenUserStep(UserStep.COOKED_FOOD_WEIGHING);
        givenFoods(SqlQuery.GET_COOKING_FOOD, food(FoodState.COOKING, null, null));

        SendMessage reply = send(text("12a"));

        assertThat(reply.getText()).isEqualTo("I'm sorry, but it seems you made a mistake. Please try to correct this:\n"
                + "It looks like you wanted to type 12. If so, please send me a message containing only these digits.");
    }

    @Test
    void russianUserGetsRussianReplies() {
        givenUserStep(UserStep.STEEPLES);

        SendMessage reply = send(text(1984L, "Приготовление", "ru"));

        assertThat(reply.getText()).isEqualTo("Что вы готовите?");
        verifyUserStepSaved(UserStep.RAW_FOOD_WEIGHING);
    }

}
