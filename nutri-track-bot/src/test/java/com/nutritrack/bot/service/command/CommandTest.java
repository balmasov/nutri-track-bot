package com.nutritrack.bot.service.command;

import com.nutritrack.bot.repository.SqlQuery;
import com.nutritrack.bot.repository.model.FoodState;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.AbstractStepTest;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.util.Collections;
import java.util.List;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.Replies.replyKeyboardButtons;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class CommandTest extends AbstractStepTest {

    @Test
    void startSendsGreetingWithMainKeyboard() {
        SendMessage reply = send(text("/start"));

        assertThat(reply.getText()).startsWith("Hello! This bot will help you with your daily calorie counting.");
        assertThat(replyKeyboardButtons(reply)).containsExactly("Today", "Log", "Recent", "Recipes");
        // Commands never create or change the stored user.
        verify(userSql, never()).execute(anyString(), anyList());
    }

    @Test
    void helpDescribesCommands() {
        SendMessage reply = send(text("/help"));

        assertThat(reply.getText()).startsWith("It seems you need help navigating this bot.")
                .contains("/cancel", "/delete");
    }

    @Test
    void cancelDuringCookingDropsUnfinishedFood() {
        givenUserStep(UserStep.COOKED_FOOD_WEIGHING);
        givenFoods(SqlQuery.GET_PROCESSED_FOOD_BY_USER_ID, food(FoodState.COOKING, null, null));

        SendMessage reply = send(text("/cancel"));

        assertThat(reply.getText()).isEqualTo("You can start over now!");
        verifyUserStepSaved(UserStep.STEEPLES);
        verify(foodSql).execute(sql(SqlQuery.DELETE_PROCESSED_FOOD), Collections.singletonList(USER_ID));
    }

    @Test
    void cancelInMainMenuOnlyShowsKeyboard() {
        givenUserStep(UserStep.STEEPLES);

        SendMessage reply = send(text("/cancel"));

        assertThat(reply.getText()).isEqualTo("You can start over now!");
        verify(userSql, never()).execute(anyString(), anyList());
    }

    @Test
    void deleteListsFoodWithDeleteAllButton() {
        givenUserStep(UserStep.STEEPLES);
        givenFoods(SqlQuery.GET_ALL_USERS_FOOD, food(null, 200.0, 430.0));

        SendMessage reply = send(text("/delete"));

        assertThat(reply.getText()).isEqualTo(
                "Choose the food you want to delete or delete all. Select /cancel to return to the start menu.");
        List<InlineKeyboardButton> buttons = inlineButtons(reply);
        assertThat(buttons).extracting(InlineKeyboardButton::getCallbackData)
                .containsExactly("1", "delete all:1984");
        verifyUserStepSaved(UserStep.DELETION);
    }

    @Test
    void unknownCommandIsReportedToUser() {
        SendMessage reply = send(text("/foo"));

        assertThat(reply.getText()).isEqualTo("I'm sorry, but it seems you made a mistake. Please try to correct this:\n"
                + "Command /foo does not exist");
        verify(foodSql, never()).select(anyString(), any(Object.class));
    }
}
