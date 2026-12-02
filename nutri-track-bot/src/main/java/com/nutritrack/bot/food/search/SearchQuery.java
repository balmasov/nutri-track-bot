package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.model.PrepState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A parsed search query. State words ("raw", "cooked", "boiled", "сырая", "варёная") are taken out of
 * the text and become a ranking preference, so "rice cooked" finds every rice and ranks cooked rice
 * first, and "гречка варёная" matches the alias "гречка".
 *
 * @param text         normalized text used for matching (lower case, ё → е, state/packaged words removed)
 * @param tokens       words of {@code text}
 * @param head         first word of {@code text}; a food whose name starts with it ranks higher
 * @param desiredState requested state or null
 * @param nameHint     word an FDC name of the requested state/method contains ("cooked", "boiled", "raw") or null
 * @param packaged     the user asked for packaged (branded) products
 */
public record SearchQuery(String text, List<String> tokens, String head, PrepState desiredState, String nameHint,
                          boolean packaged) {

    private static final Pattern NON_WORD = Pattern.compile("[^\\p{L}\\p{N}]+");

    private record StateWord(PrepState state, String nameHint) {
    }

    private static final Map<String, StateWord> STATE_WORDS = stateWords();
    private static final Set<String> PACKAGED_WORDS = Set.of("packaged", "branded", "упаковка", "упаковке",
            "упакованный", "упакованная", "магазинный", "магазинная");

    public static SearchQuery parse(String raw) {
        String normalized = normalize(raw);
        List<String> tokens = new ArrayList<>();
        PrepState state = null;
        String method = null;
        boolean packaged = false;
        for (String word : normalized.split(" ")) {
            if (word.isEmpty()) {
                continue;
            }
            StateWord stateWord = STATE_WORDS.get(word);
            if (stateWord != null) {
                state = state == null ? stateWord.state() : state;
                method = method == null ? stateWord.nameHint() : method;
            } else if (PACKAGED_WORDS.contains(word)) {
                packaged = true;
            } else {
                tokens.add(word);
            }
        }
        if (tokens.isEmpty() && !normalized.isEmpty() && !packaged) {
            // The query is only a state word ("raw"): search for it literally.
            tokens = List.of(normalized.split(" "));
            state = null;
            method = null;
        }
        String text = String.join(" ", tokens);
        return new SearchQuery(text, List.copyOf(tokens), tokens.isEmpty() ? "" : tokens.get(0), state, method, packaged);
    }

    public boolean isEmpty() {
        return text.isBlank();
    }

    /** Lower case, ё → е, punctuation → spaces, single spaces. Also used for aliases. */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String lower = raw.toLowerCase(Locale.ROOT).replace('ё', 'е');
        return NON_WORD.matcher(lower).replaceAll(" ").strip().replaceAll("\\s+", " ");
    }

    private static Map<String, StateWord> stateWords() {
        java.util.HashMap<String, StateWord> words = new java.util.HashMap<>();
        StateWord raw = new StateWord(PrepState.RAW, "raw");
        StateWord dry = new StateWord(PrepState.DRY, "dry");
        for (String w : List.of("raw", "uncooked")) {
            words.put(w, raw);
        }
        words.put("dry", dry);
        words.put("cooked", new StateWord(PrepState.COOKED, "cooked"));
        for (String m : List.of("boiled", "roasted", "baked", "fried", "grilled", "steamed", "stewed", "braised",
                "broiled", "poached", "microwaved", "sauteed")) {
            words.put(m, new StateWord(PrepState.COOKED, m));
        }
        addRussian(words, raw, "сыр", "ой", "ая", "ое", "ые", "ую", "ого", "ом");
        addRussian(words, dry, "сух", "ой", "ая", "ое", "ие", "ую");
        StateWord boiled = new StateWord(PrepState.COOKED, "boiled");
        addRussian(words, boiled, "варен", "ый", "ая", "ое", "ые", "ую", "ого");
        addRussian(words, boiled, "отварн", "ой", "ая", "ое", "ые", "ую", "ого");
        addRussian(words, new StateWord(PrepState.COOKED, "cooked"), "приготовленн", "ый", "ая", "ое", "ые", "ую");
        addRussian(words, new StateWord(PrepState.COOKED, "fried"), "жарен", "ый", "ая", "ое", "ые", "ую", "ого");
        addRussian(words, new StateWord(PrepState.COOKED, "baked"), "запеченн", "ый", "ая", "ое", "ые", "ую");
        addRussian(words, new StateWord(PrepState.COOKED, "stewed"), "тушен", "ый", "ая", "ое", "ые", "ую");
        words.put("гриль", new StateWord(PrepState.COOKED, "grilled"));
        return Map.copyOf(words);
    }

    private static void addRussian(Map<String, StateWord> words, StateWord value, String stem, String... endings) {
        for (String ending : endings) {
            words.put(stem + ending, value);
        }
    }
}
