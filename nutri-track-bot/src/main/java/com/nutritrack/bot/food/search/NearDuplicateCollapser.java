package com.nutritrack.bot.food.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Collapses near-duplicates (typically the same food in SR Legacy and FNDDS): same normalized name
 * and energy within 3%. The higher-confidence food stays, at the position of the better-ranked one.
 */
public final class NearDuplicateCollapser {

    static final double KCAL_TOLERANCE = 0.03;

    private NearDuplicateCollapser() {
    }

    public static List<FoodHit> collapse(List<FoodHit> hits) {
        List<FoodHit> kept = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        outer:
        for (FoodHit hit : hits) {
            String key = normalizedName(hit.food().name());
            for (int i = 0; i < kept.size(); i++) {
                FoodHit existing = kept.get(i);
                if (keys.get(i).equals(key) && kcalClose(existing.food().per100().kcal(), hit.food().per100().kcal())) {
                    if (hit.food().confidence() > existing.food().confidence()) {
                        kept.set(i, hit);
                    }
                    continue outer;
                }
            }
            kept.add(hit);
            keys.add(key);
        }
        return kept;
    }

    /** Lower-case words, singularized, sorted and de-duplicated: "Bananas, raw" = "Banana, raw". */
    static String normalizedName(String name) {
        TreeSet<String> words = new TreeSet<>();
        for (String word : name.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (!word.isEmpty()) {
                words.add(singular(word));
            }
        }
        return String.join(" ", words);
    }

    static boolean kcalClose(Double a, Double b) {
        if (a == null || b == null) {
            return a == null && b == null;
        }
        double max = Math.max(Math.abs(a), Math.abs(b));
        return max == 0 || Math.abs(a - b) <= KCAL_TOLERANCE * max;
    }

    private static String singular(String word) {
        if (word.length() > 4 && word.endsWith("ies")) {
            return word.substring(0, word.length() - 3) + "y";
        }
        if (word.length() > 4 && word.endsWith("oes")) {
            return word.substring(0, word.length() - 2);
        }
        if (word.length() > 3 && word.endsWith("s") && !word.endsWith("ss")) {
            return word.substring(0, word.length() - 1);
        }
        return word;
    }
}
