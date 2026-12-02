package com.nutritrack.bot.core;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CallbackDataTest {

    @Test
    void encodesAndParsesNamespacedData() {
        CallbackData data = CallbackData.of("diary", "edit", 123L);

        assertThat(data.encode()).isEqualTo("diary:edit:123");
        assertThat(CallbackData.parse("diary:edit:123")).contains(data);
        assertThat(data.idAsLong()).contains(123L);
        assertThat(CallbackData.parse("diary:today")).contains(CallbackData.of("diary", "today"));
    }

    @Test
    void legacyCallbackDataIsNotNamespaced() {
        // Keyboards sent before the migration must keep reaching the step machine.
        assertThat(CallbackData.parse("17")).isEmpty();
        assertThat(CallbackData.parse("delete all:1984")).isEmpty();
        assertThat(CallbackData.parse(null)).isEmpty();
        assertThat(CallbackData.parse("a:b:c:d")).isEmpty();
    }

    @Test
    void rejectsDataOverTelegramLimit() {
        String id = "x".repeat(CallbackData.MAX_BYTES);

        assertThatThrownBy(() -> CallbackData.of("diary", "edit", id))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("64");
    }

    @Test
    void countsBytesNotCharacters() {
        // "ж" is 2 bytes in UTF-8: "f:a:" (4) + 30 * 2 = 64 bytes is fine, one more is not.
        assertThat(CallbackData.of("f", "a", "ж".repeat(30)).encode()).hasSize(34);
        assertThatThrownBy(() -> CallbackData.of("f", "a", "ж".repeat(31)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsMalformedNames() {
        assertThatThrownBy(() -> CallbackData.of("Diary", "edit")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CallbackData.of("diary", "edit", "1:2")).isInstanceOf(IllegalArgumentException.class);
    }
}
