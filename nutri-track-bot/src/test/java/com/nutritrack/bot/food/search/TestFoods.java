package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;

final class TestFoods {

    private TestFoods() {
    }

    static FoodHit hit(long id, String name, FoodSource source, PrepState state, Double kcal) {
        return new FoodHit(new FoodItem(id, source, String.valueOf(id), name, null, state, null, "g",
                new Nutrients(kcal, null, null, null, null, null, null), 1008, source.confidence(), source.generic()),
                FoodHit.NAME);
    }
}
