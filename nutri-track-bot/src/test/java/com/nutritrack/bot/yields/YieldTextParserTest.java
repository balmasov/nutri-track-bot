package com.nutritrack.bot.yields;

import com.nutritrack.bot.food.model.PrepState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class YieldTextParserTest {

    @Test
    void dryToCooked() {
        assertThat(YieldTextParser.parse("70 g dry rice → cooked")).contains(
                new YieldRequest.Convert("dry rice", 70, false, PrepState.RAW, PrepState.COOKED));
        assertThat(YieldTextParser.parse("70g buckwheat -> cooked?")).contains(
                new YieldRequest.Convert("buckwheat", 70, false, PrepState.RAW, PrepState.COOKED));
        assertThat(YieldTextParser.parse("2.5 oz dry pasta to cooked")).contains(
                new YieldRequest.Convert("dry pasta", 2.5, true, PrepState.RAW, PrepState.COOKED));
    }

    @Test
    void cookedToDryInRussianWithTheAmountInTheMiddle() {
        assertThat(YieldTextParser.parse("рис 200 варёный в сухой")).contains(
                new YieldRequest.Convert("рис варёный", 200, null, PrepState.COOKED, PrepState.RAW));
        assertThat(YieldTextParser.parse("гречка 70 г в готовую")).contains(
                new YieldRequest.Convert("гречка", 70, false, PrepState.RAW, PrepState.COOKED));
        assertThat(YieldTextParser.parse("200 g cooked rice => raw")).contains(
                new YieldRequest.Convert("cooked rice", 200, false, PrepState.COOKED, PrepState.RAW));
    }

    @Test
    void ownFactor() {
        assertThat(YieldTextParser.parse("my rice ×2.8")).contains(new YieldRequest.SetFactor("rice", 2.8));
        assertThat(YieldTextParser.parse("My brown rice x 2.5")).contains(new YieldRequest.SetFactor("brown rice", 2.5));
        assertThat(YieldTextParser.parse("мой рис х2,8")).contains(new YieldRequest.SetFactor("рис", 2.8));
        assertThat(YieldTextParser.parse("buckwheat × 2.7")).contains(new YieldRequest.SetFactor("buckwheat", 2.7));
    }

    @ParameterizedTest
    @ValueSource(strings = {"oatmeal 60 g", "рис 200 в масле", "chicken 200 g to go", "rice → cooked", "+350",
            "/food rice", "2 eggs", "rice x2", ""})
    void otherTextIsNotAYieldRequest(String text) {
        assertThat(YieldTextParser.parse(text)).isEmpty();
    }
}
