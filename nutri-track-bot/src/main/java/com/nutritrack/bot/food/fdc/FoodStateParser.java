package com.nutritrack.bot.food.fdc;

import com.nutritrack.bot.food.model.PrepState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Derives the preparation state from an FDC description ("Rice, white, long-grain, regular, raw,
 * enriched" → raw; "Chicken breast, baked, broiled, or roasted, skin eaten, from raw" → cooked).
 * <p>
 * Precedence: a cooking method wins over "raw" (FNDDS "…, from raw" means cooked from raw); then
 * "NS as to cooking method" (cooked), "unprepared" (as sold), "prepared", "raw", "dry", "uncooked".
 * Anything else is {@link PrepState#UNKNOWN}.
 */
public final class FoodStateParser {

    /** Cooking methods, most specific first; "cooked" is the generic fallback. */
    private static final List<String> METHODS = List.of(
            "pan-fried", "stir-fried", "deep-fried", "fried", "boiled", "roasted", "baked", "broiled", "grilled",
            "steamed", "stewed", "braised", "simmered", "poached", "microwaved", "sauteed", "scrambled",
            "toasted", "cooked");

    private static final Pattern WORD = Pattern.compile("[a-z]+(?:-[a-z]+)?");
    private static final Pattern DRY_ROASTED = Pattern.compile("\\bdry[ -]roasted\\b");
    private static final Pattern NS_COOKING_METHOD = Pattern.compile("\\bns as to cooking method\\b");
    private static final Pattern SALT_SEGMENT = Pattern.compile("(with|without)( added)? salt|no salt added");
    private static final Set<String> STATE_WORDS = Set.of("raw", "dry", "uncooked", "unprepared", "prepared");

    private FoodStateParser() {
    }

    public record Parsed(PrepState state, String method) {
    }

    public static Parsed parse(String description) {
        if (description == null || description.isBlank()) {
            return new Parsed(PrepState.UNKNOWN, null);
        }
        String text = description.toLowerCase(Locale.ROOT);
        List<String> words = words(text);

        String method = null;
        for (String candidate : METHODS) {
            if (words.contains(candidate)) {
                method = candidate;
                break;
            }
        }
        if (method == null) {
            // "dry-roasted" etc.: the hyphenated word contains a method
            for (String word : words) {
                for (String candidate : METHODS) {
                    if (word.endsWith("-" + candidate)) {
                        method = candidate;
                        break;
                    }
                }
                if (method != null) {
                    break;
                }
            }
        }
        if (method != null) {
            // "Buckwheat groats, roasted, dry": roasting is part of making the dry product; it is
            // still cooked later. "dry roasted"/"dry-roasted" (nuts) on the other hand is ready to eat.
            boolean roastedProduct = (method.equals("roasted") || method.equals("toasted"))
                    && !DRY_ROASTED.matcher(text).find();
            if (roastedProduct && words.contains("dry")) {
                return new Parsed(PrepState.DRY, null);
            }
            return new Parsed(PrepState.COOKED, method);
        }
        if (NS_COOKING_METHOD.matcher(text).find()) {
            return new Parsed(PrepState.COOKED, null);
        }
        if (words.contains("unprepared")) {
            return new Parsed(PrepState.AS_SOLD, null);
        }
        if (words.contains("prepared")) {
            return new Parsed(PrepState.PREPARED, null);
        }
        if (words.contains("raw")) {
            return new Parsed(PrepState.RAW, null);
        }
        if (words.contains("dry")) {
            return new Parsed(PrepState.DRY, null);
        }
        if (words.contains("uncooked")) {
            return new Parsed(PrepState.RAW, null);
        }
        return new Parsed(PrepState.UNKNOWN, null);
    }

    /**
     * Identity of the food without its state, used to pair raw and cooked variants of one source:
     * the comma-separated segments with state/method words and salt remarks removed, sorted.
     * "Rice, white, long-grain, regular, raw, enriched" and "Rice, white, long-grain, regular,
     * enriched, cooked" have the same base key.
     */
    public static String baseKey(String description) {
        Set<String> segments = new TreeSet<>();
        for (String segment : description.toLowerCase(Locale.ROOT).split(",")) {
            String trimmed = segment.strip();
            if (trimmed.isEmpty() || SALT_SEGMENT.matcher(trimmed).matches()) {
                continue;
            }
            List<String> kept = new ArrayList<>();
            for (String word : trimmed.split("\\s+")) {
                if (!STATE_WORDS.contains(word) && !METHODS.contains(word)) {
                    kept.add(word);
                }
            }
            if (!kept.isEmpty()) {
                segments.add(String.join(" ", kept));
            }
        }
        return String.join("|", segments);
    }

    private static List<String> words(String text) {
        List<String> words = new ArrayList<>();
        Matcher matcher = WORD.matcher(text);
        while (matcher.find()) {
            words.add(matcher.group());
        }
        return words;
    }
}
