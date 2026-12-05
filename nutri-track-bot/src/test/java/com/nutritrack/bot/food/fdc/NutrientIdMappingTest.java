package com.nutritrack.bot.food.fdc;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class NutrientIdMappingTest {

    @Test
    void acceptsNutrientIdsAndLegacyNutrientNumbersForKeptNutrientsOnly() {
        Map<String, Integer> mapping = FdcImporter.nutrientIdMapping(List.of(
                new String[]{"1008", "208"},
                new String[]{"1003", "203"},
                new String[]{"2048", "958"},
                new String[]{"1050", "205.2"},
                new String[]{"1062", "268"}));

        assertThat(mapping)
                .containsEntry("1008", 1008)
                .containsEntry("208", 1008)   // FNDDS food_nutrient.csv uses nutrient_nbr
                .containsEntry("1003", 1003)
                .containsEntry("203", 1003)
                .containsEntry("2048", 2048)
                .doesNotContainKey("1050")
                .doesNotContainKey("268");
    }

    @Test
    void aNutrientNumberThatIsAlsoAnIdIsNotRemapped() {
        Map<String, Integer> mapping = FdcImporter.nutrientIdMapping(List.of(
                new String[]{"1008", "1003"},
                new String[]{"1003", "203"}));
        assertThat(mapping).containsEntry("1003", 1003).containsEntry("1008", 1008);
    }
}
