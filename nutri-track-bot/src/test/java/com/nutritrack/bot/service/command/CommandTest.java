package com.nutritrack.bot.service.command;

import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.AbstractStepTest;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import static com.nutritrack.bot.support.Replies.inlineButtons;
import static com.nutritrack.bot.support.Replies.replyKeyboardButtons;
import static com.nutritrack.bot.support.TestUpdates.text;
import static org.assertj.core.api.Assertions.assertThat;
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
    void cancelDuringRecipeDialogReturnsToMainMenu() {
        givenUserStep(UserStep.RECIPE_WEIGHT);

        SendMessage reply = send(text("/cancel"));

        assertThat(reply.getText()).isEqualTo("You can start over now!");
        verifyUserStepSaved(UserStep.STEEPLES);
    }

    @Test
    void cancelInMainMenuOnlyShowsKeyboard() {
        givenUserStep(UserStep.STEEPLES);

        SendMessage reply = send(text("/cancel"));

        assertThat(reply.getText()).isEqualTo("You can start over now!");
        verify(userSql, never()).execute(anyString(), anyList());
    }

    @Test
    void deleteExplainsHowToArchiveRecipes() {
        givenUserStep(UserStep.STEEPLES);

        SendMessage reply = send(text("/delete"));

        assertThat(reply.getText()).startsWith("To remove a recipe, open it and tap 🗄 Archive.");
        assertThat(inlineButtons(reply)).extracting(InlineKeyboardButton::getText)
                .containsExactly("➕ New recipe", "🍳 Cookware");
        verify(userSql, never()).execute(anyString(), anyList());
    }

    @Test
    void unknownCommandIsReportedToUser() {
        SendMessage reply = send(text("/foo"));

        assertThat(reply.getText()).isEqualTo("I'm sorry, but it seems you made a mistake. Please try to correct this:\n"
                + "Command /foo does not exist");
    }
}
