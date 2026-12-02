package com.nutritrack.bot.core;

import com.nutritrack.bot.support.TestUpdates;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.Update;

import static org.assertj.core.api.Assertions.assertThat;

class UpdateKeysTest {

    @Test
    void messageUpdate() {
        Update update = TestUpdates.text(5L, "hi", "en");

        assertThat(UpdateKeys.userId(update)).contains(5L);
        assertThat(UpdateKeys.chatId(update)).contains(5L);
        assertThat(UpdateKeys.orderingKey(update)).isEqualTo(5L);
    }

    @Test
    void callbackUpdate() {
        Update update = TestUpdates.callback(6L, "1", 10, "en");

        assertThat(UpdateKeys.userId(update)).contains(6L);
        assertThat(UpdateKeys.orderingKey(update)).isEqualTo(6L);
    }

    @Test
    void emptyUpdate() {
        Update update = new Update();

        assertThat(UpdateKeys.userId(update)).isEmpty();
        assertThat(UpdateKeys.orderingKey(update)).isZero();
    }
}
