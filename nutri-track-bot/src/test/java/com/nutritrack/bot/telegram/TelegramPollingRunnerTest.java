package com.nutritrack.bot.telegram;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.core.UpdateDispatcher;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.telegram.telegrambots.meta.api.methods.GetMe;
import org.telegram.telegrambots.meta.api.methods.commands.SetMyCommands;
import org.telegram.telegrambots.meta.api.methods.menubutton.SetChatMenuButton;
import org.telegram.telegrambots.meta.api.objects.menubutton.MenuButtonWebApp;
import org.telegram.telegrambots.meta.api.objects.webapp.WebAppInfo;
import org.telegram.telegrambots.meta.api.methods.updates.DeleteWebhook;
import org.telegram.telegrambots.meta.api.objects.ApiResponse;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.commands.BotCommand;
import org.telegram.telegrambots.meta.bots.AbsSender;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TelegramPollingRunnerTest {

    private final AbsSender sender = mock(AbsSender.class);
    private final BotProperties properties = new BotProperties("123:abc", "", BotProperties.Mode.POLLING,
            new BotProperties.Executor(1, Duration.ofSeconds(1)));
    private final TelegramPollingRunner runner =
            new TelegramPollingRunner(properties, sender, mock(UpdateDispatcher.class), new ObjectMapper());

    @Test
    void deletesWebhookKeepingPendingUpdatesThenRegistersCommands() throws Exception {
        User me = new User();
        me.setUserName("NutriTrackBot");
        when(sender.execute(any(GetMe.class))).thenReturn(me);
        when(sender.execute(any(DeleteWebhook.class))).thenReturn(true);
        when(sender.execute(any(SetMyCommands.class))).thenReturn(true);

        String username = runner.prepare();

        assertThat(username).isEqualTo("NutriTrackBot");
        InOrder order = inOrder(sender);
        order.verify(sender).execute(any(GetMe.class));
        ArgumentCaptor<DeleteWebhook> deleteWebhook = ArgumentCaptor.forClass(DeleteWebhook.class);
        order.verify(sender).execute(deleteWebhook.capture());
        assertThat(deleteWebhook.getValue().getDropPendingUpdates()).isFalse();
        ArgumentCaptor<SetMyCommands> commands = ArgumentCaptor.forClass(SetMyCommands.class);
        order.verify(sender).execute(commands.capture());
        assertThat(commands.getValue().getCommands()).extracting(BotCommand::getCommand)
                .containsExactly("start", "today", "food", "settings", "reminders", "week", "export", "cookware", "cancel", "help",
                        "delete");
    }

    @Test
    void setsTheMiniAppMenuButtonOnlyWhenConfigured() throws Exception {
        User me = new User();
        me.setUserName("NutriTrackBot");
        when(sender.execute(any(GetMe.class))).thenReturn(me);
        MenuButtonWebApp button = MenuButtonWebApp.builder().text("Open app")
                .webAppInfo(new WebAppInfo("https://bot.example.com/app/")).build();
        TelegramPollingRunner withMiniApp =
                new TelegramPollingRunner(properties, sender, mock(UpdateDispatcher.class), new ObjectMapper(), button);

        withMiniApp.prepare();

        ArgumentCaptor<SetChatMenuButton> set = ArgumentCaptor.forClass(SetChatMenuButton.class);
        verify(sender).execute(set.capture());
        assertThat(set.getValue().getChatId()).isNull();
        assertThat(set.getValue().getMenuButton()).isSameAs(button);

        runner.prepare(); // without MINIAPP_URL: the menu button is left alone
        verify(sender, times(1)).execute(any(SetChatMenuButton.class));
    }

    @Test
    void rejectedTokenIsAConfigurationError() throws Exception {
        ApiResponse<?> response = new ObjectMapper().readValue(
                "{\"ok\":false,\"error_code\":401,\"description\":\"Unauthorized\"}", ApiResponse.class);
        when(sender.execute(any(GetMe.class))).thenThrow(new TelegramApiRequestException("Error", response));

        assertThatThrownBy(runner::prepare)
                .isInstanceOf(BotConfigurationException.class)
                .hasMessageContaining("rejected BOT_TOKEN");
    }
}
