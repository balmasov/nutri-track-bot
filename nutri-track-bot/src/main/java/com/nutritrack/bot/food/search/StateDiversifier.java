package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.model.PrepState;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * When the query names no state, the first page should show both an uncooked (raw/dry) and a cooked
 * variant if the candidates have them: "chicken breast" must offer raw and cooked breast.
 */
public final class StateDiversifier {

    private StateDiversifier() {
    }

    public static List<FoodHit> diversify(List<FoodHit> ranked, int limit, PrepState desiredState) {
        if (desiredState != null || ranked.size() <= limit) {
            return ranked;
        }
        List<FoodHit> page = new ArrayList<>(ranked.subList(0, limit));
        List<FoodHit> rest = new ArrayList<>(ranked.subList(limit, ranked.size()));
        int protectedSlots = 0;
        for (Predicate<FoodHit> wanted : List.<Predicate<FoodHit>>of(
                hit -> hit.food().state().uncooked(),
                hit -> hit.food().state() == PrepState.COOKED)) {
            if (page.stream().anyMatch(wanted)) {
                continue;
            }
            FoodHit candidate = rest.stream().filter(wanted).findFirst().orElse(null);
            if (candidate == null) {
                continue;
            }
            int replaceAt = page.size() - 1 - protectedSlots;
            if (replaceAt < 0) {
                break;
            }
            rest.add(0, page.get(replaceAt));
            rest.remove(candidate);
            page.set(replaceAt, candidate);
            protectedSlots++;
        }
        List<FoodHit> result = new ArrayList<>(page);
        result.addAll(rest);
        return result;
    }
}
