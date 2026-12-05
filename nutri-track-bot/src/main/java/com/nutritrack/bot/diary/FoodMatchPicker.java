package com.nutritrack.bot.diary;

import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.food.search.FoodHit;

import java.util.List;
import java.util.Optional;

/**
 * Decides whether a typed food name has one confident match (draft card right away) or is ambiguous
 * (result buttons). Deterministic, on the ranked reference hits of {@code FoodSearchService}.
 */
public final class FoodMatchPicker {

    private FoodMatchPicker() {
    }

    /**
     * Confident when there is only one hit, when the top hit is in a better match bucket than the
     * second (e.g. an exact alias), or when the query names a state ("cooked", "варёная") and exactly
     * one hit of the best bucket has that state.
     */
    public static Optional<FoodHit> pick(List<FoodHit> ranked, PrepState desiredState) {
        if (ranked.isEmpty()) {
            return Optional.empty();
        }
        FoodHit top = ranked.get(0);
        if (ranked.size() == 1 || top.match() > ranked.get(1).match()) {
            return Optional.of(top);
        }
        if (desiredState != null) {
            List<FoodHit> sameState = ranked.stream()
                    .filter(hit -> hit.match() == top.match())
                    .filter(hit -> matches(hit.food().state(), desiredState))
                    .toList();
            if (sameState.size() == 1 && sameState.get(0) == top) {
                return Optional.of(top);
            }
        }
        return Optional.empty();
    }

    private static boolean matches(PrepState state, PrepState desired) {
        return desired.uncooked() ? state.uncooked() : state == desired;
    }
}
