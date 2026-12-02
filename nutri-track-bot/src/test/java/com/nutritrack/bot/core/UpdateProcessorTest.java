package com.nutritrack.bot.core;

import com.nutritrack.bot.repository.SqlQuery;
import com.nutritrack.bot.repository.model.FoodState;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.AbstractStepTest;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.support.TestUpdates;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class UpdateProcessorTest extends AbstractStepTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class PingCallbackConfig {
        @Bean
        CallbackHandler pingCallbackHandler() {
            return new CallbackHandler() {
                @Override
                public String feature() {
                    return "ping";
                }

                @Override
                public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
                    return Optional.of(new SendMessage(update.getChatId().toString(),
                            "pong " + data.action() + " " + data.id()));
                }
            };
        }
    }

    @Test
    void realTelegramJsonIsProcessed() throws Exception {
        givenUserStep(UserStep.STEEPLES);

        SendMessage reply = send(TestUpdates.fromJsonFixture("Preparing"));

        assertThat(reply.getText()).isEqualTo("What is the name of the food you are preparing?");
    }

    @Test
    void unsupportedUpdateTypeIsOnlyLogged() {
        assertThatCode(() -> processor.process(new Update())).doesNotThrowAnyException();
        assertThat(bot.sent()).isEmpty();
    }

    @Test
    void databaseFailureSendsServerErrorMessage() {
        when(userSql.select(anyString(), anyList())).thenThrow(new RuntimeException("connection refused"));

        SendMessage reply = send(TestUpdates.text("Preparing"));

        assertThat(reply.getText()).startsWith("Unfortunately, there was a server error.");
    }

    @Test
    void failureWhileReportingAnErrorNeverEscapes() {
        Update update = TestUpdates.text("Preparing");
        Message message = update.getMessage();
        message.setFrom(null); // parsing fails before a chat id is known, so the error can't be reported

        assertThatCode(() -> processor.process(update)).doesNotThrowAnyException();
        assertThat(bot.sent()).isEmpty();
    }

    @Test
    void namespacedCallbackGoesToItsHandler() {
        givenUserStep(UserStep.EATING_NAMING);

        SendMessage reply = send(TestUpdates.callback("ping:now:5", 3));

        assertThat(reply.getText()).isEqualTo("pong now 5");
    }

    @Test
    void legacyCallbackStillGoesToStepMachine() {
        givenUserStep(UserStep.EATING_NAMING);
        givenFoods(SqlQuery.GET_FOOD_BY_ID, food(FoodState.COOKED, 200.0, 430.0));

        SendMessage reply = send(TestUpdates.callback("1", 3));

        assertThat(reply.getText()).isEqualTo("How many grams of raw rice do you want to eat?");
        assertThat(bot.edited()).extracting(e -> e.getText()).containsExactly("Your choice was: rice");
    }
}
