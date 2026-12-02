package com.nutritrack.bot.diary.input;

import com.nutritrack.bot.diary.input.ParsedInput.FoodRequest;
import com.nutritrack.bot.diary.input.ParsedInput.QuickAdd;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class DiaryInputParserTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "oatmeal 60               | oatmeal          | 60   | GRAM",
            "oatmeal 60g              | oatmeal          | 60   | GRAM",
            "Oatmeal 60 g.            | Oatmeal          | 60   | GRAM",
            "овсянка 60 г             | овсянка          | 60   | GRAM",
            "овсянка 60 грамм         | овсянка          | 60   | GRAM",
            "гречка варёная 200       | гречка варёная   | 200  | GRAM",
            "chicken breast 5 oz      | chicken breast   | 5    | OUNCE",
            "chicken breast 5oz       | chicken breast   | 5    | OUNCE",
            "chicken breast 1.5 ounces| chicken breast   | 1.5  | OUNCE",
            "курица 3 унции           | курица           | 3    | OUNCE",
            "milk 250 ml              | milk             | 250  | ML",
            "кефир 200 мл             | кефир            | 200  | ML",
            "orange juice 8 fl oz     | orange juice     | 8    | FLUID_OUNCE",
            "banana 1                 | banana           | 1    | COUNT",
            "банан 1,5                | банан            | 1.5  | COUNT",
            "2 eggs                   | eggs             | 2    | COUNT",
            "2 яйца                   | яйца             | 2    | COUNT",
            "eggs 3 pcs               | eggs             | 3    | COUNT",
            "яйца 12 шт               | яйца             | 12   | COUNT",
            "150 g rice               | rice             | 150  | GRAM",
            "150g rice                | rice             | 150  | GRAM",
            "5 oz salmon              | salmon           | 5    | OUNCE",
            "2 grapefruits            | grapefruits      | 2    | COUNT",
            "200 гречка               | гречка           | 200  | GRAM",
            "Rice, white, cooked 158 g| Rice, white, cooked | 158 | GRAM",
            "Oatmeal, 60 g            | Oatmeal          | 60   | GRAM",
            "2% milk 250 ml           | 2% milk          | 250  | ML",
    })
    void foodWithAmount(String input, String query, double amount, AmountUnit unit) {
        assertThat(DiaryInputParser.parse(input)).hasValue(new FoodRequest(query, amount, unit));
    }

    @Test
    void foodWithoutAmount() {
        assertThat(DiaryInputParser.parse("  chicken   breast ")).hasValue(FoodRequest.withoutAmount("chicken breast"));
        assertThat(DiaryInputParser.parse("7-grain bread")).hasValue(FoodRequest.withoutAmount("7-grain bread"));
    }

    @Test
    void quickAdd() {
        assertThat(DiaryInputParser.parse("+350")).hasValue(new QuickAdd(350, null, null, null));
        assertThat(DiaryInputParser.parse("+ 350 kcal")).hasValue(new QuickAdd(350, null, null, null));
        assertThat(DiaryInputParser.parse("+420 ккал")).hasValue(new QuickAdd(420, null, null, null));
        assertThat(DiaryInputParser.parse("+350 p20 f10 c40.5")).hasValue(new QuickAdd(350, 20.0, 10.0, 40.5));
        assertThat(DiaryInputParser.parse("+350 б20 у30")).hasValue(new QuickAdd(350, 20.0, null, 30.0));
    }

    @Test
    void nothingToLog() {
        assertThat(DiaryInputParser.parse("")).isEmpty();
        assertThat(DiaryInputParser.parse(null)).isEmpty();
        assertThat(DiaryInputParser.parse("123")).isEmpty();
        assertThat(DiaryInputParser.parse("+0")).isEmpty();
        assertThat(DiaryInputParser.parse("/today")).isEmpty();
    }

    @Test
    void unitlessNumberIsACountUpToTen() {
        assertThat(DiaryInputParser.unit(null, 10)).isEqualTo(AmountUnit.COUNT);
        assertThat(DiaryInputParser.unit(null, 11)).isEqualTo(AmountUnit.GRAM);
    }
}
