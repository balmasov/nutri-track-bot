package com.nutritrack.bot.appapi;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppStatusPropertiesTest {

    @Test
    void withoutSettingsEveryVersionIsSupportedAndThereIsNoNotice() {
        AppStatusProperties status = new AppStatusProperties(null, null, "");

        assertThat(status.minSupportedVersionCode()).isEqualTo(1);
        assertThat(status.latestVersionCode()).isEqualTo(1);
        assertThat(status.noticeKey()).isNull();
    }

    @Test
    void theLatestVersionIsAtLeastTheMinimumWhenOnlyTheMinimumIsSet() {
        assertThat(new AppStatusProperties(4, null, null).latestVersionCode()).isEqualTo(4);
    }

    @Test
    void aLatestVersionBelowTheMinimumWouldLockEveryoneOut() {
        assertThatThrownBy(() -> new AppStatusProperties(5, 4, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("APP_LATEST_VERSION_CODE (4)")
                .hasMessageContaining("APP_MIN_SUPPORTED_VERSION_CODE (5)");
        assertThatThrownBy(() -> new AppStatusProperties(0, 4, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theNoticeIsAKeyAndNotAText() {
        assertThat(new AppStatusProperties(1, 1, " maintenance ").noticeKey()).isEqualTo("maintenance");
        for (String text : new String[]{"Back at 5 pm", "Maintenance", "a".repeat(41), "a-b"}) {
            assertThatThrownBy(() -> new AppStatusProperties(1, 1, text)).as(text)
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("APP_NOTICE_KEY");
        }
    }
}
