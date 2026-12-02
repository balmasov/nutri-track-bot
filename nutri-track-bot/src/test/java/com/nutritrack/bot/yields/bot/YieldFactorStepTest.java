package com.nutritrack.bot.yields.bot;

import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.food.bot.FoodBotService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class YieldFactorStepTest {

    @Test
    void typedFactors() {
        assertThat(YieldFactorStep.parse("2.8")).contains(2.8);
        assertThat(YieldFactorStep.parse(" ×2,75 ")).contains(2.75);
        assertThat(YieldFactorStep.parse("x 3")).contains(3.0);
        assertThat(YieldFactorStep.parse("about 3")).isEmpty();
        assertThat(YieldFactorStep.parse(null)).isEmpty();
    }

    @Test
    void logCallbackFitsAndRoundTrips() {
        CallbackData data = CallbackData.of(YieldBotService.FEATURE, YieldBotService.LOG, "9223372036854775807_99999.9");
        assertThat(CallbackData.parse(data.encode())).contains(data);
        assertThat(YieldBotService.LogId.parse("42_70.5")).contains(new YieldBotService.LogId(42, 70.5));
        assertThat(YieldBotService.LogId.parse("42")).isEmpty();
        assertThat(FoodBotService.YIELD_FEATURE).isEqualTo(YieldBotService.FEATURE);
        assertThat(FoodBotService.YIELD_CONVERT).isEqualTo(YieldBotService.CONVERT);
    }
}
