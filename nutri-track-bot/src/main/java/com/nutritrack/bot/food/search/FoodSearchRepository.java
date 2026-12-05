package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.model.FoodItem;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Text search over reference foods: English full text on FDC names, Russian/English full text on
 * aliases, trigram similarity as a fuzzy fallback. Ranking: match bucket (alias exact, alias, name
 * "headed" by the query, name), requested state, the state/method word in the name, no processing
 * qualifier the query did not ask for ("dried", "canned", "chips"...), confidence tier, then the
 * simpler name (fewer comma-separated qualifiers, shorter).
 */
@Repository
public class FoodSearchRepository {

    /**
     * FDC names often start with a category ("Fish, salmon, ..."); then the second segment is the
     * food's head. Plain words, not nutrition data.
     */
    static final List<String> CATEGORY_PREFIXES = List.of("fish", "crustaceans", "mollusks", "nuts", "seeds",
            "spices", "beverages", "cereals", "candies", "snacks", "soup", "game meat", "cheese",
            "alcoholic beverage", "cereals ready-to-eat");

    /** Qualifiers that make a food a less likely match unless the query names them. */
    static final List<String> QUALIFIERS = List.of("dried", "dehydrated", "powder", "powdered", "frozen", "canned",
            "juice", "nectar", "flour", "babyfood", "baby", "toddler", "infant", "puffed", "imitation", "mix",
            "substitute", "dessert", "pudding", "chips", "sauce", "soup", "salad", "sandwich", "split", "pickled",
            "smoked", "syrup", "candied", "fried", "breaded", "batter", "dip", "spread", "bar", "drink", "beverage",
            "stuffed", "casserole", "pie", "cake", "restaurant", "fast foods", "with");

    private static final String ORDER_BY = """
            ORDER BY best.m DESC,
                     (f.state = CAST(:state AS text)) DESC NULLS LAST,
                     (CAST(:hint AS text) IS NOT NULL AND f.name_en ~* ('\\m' || CAST(:hint AS text) || '\\M')) DESC,
                     (CAST(:qualifiers AS text) IS NOT NULL AND f.name_en ~* CAST(:qualifiers AS text)) ASC,
                     f.confidence DESC,
                     length(f.name_en) - length(replace(f.name_en, ',', '')),
                     length(f.name_en),
                     f.id
            """;

    private static final String GENERIC = """
            WITH cand AS (
                SELECT f.id,
                       CASE WHEN plainto_tsquery('english', :text) @> plainto_tsquery('english', split_part(f.name_en, ',', 1))
                              OR (lower(split_part(f.name_en, ',', 1)) IN (:categories)
                                  AND plainto_tsquery('english', :text)
                                      @> plainto_tsquery('english', split_part(f.name_en, ',', 2)))
                            THEN 3 ELSE 2 END AS m
                FROM nutri_bot.food f
                WHERE f.is_generic AND to_tsvector('english', f.name_en) @@ plainto_tsquery('english', :text)
                UNION ALL
                SELECT a.food_id, CASE WHEN a.alias = :text THEN 5 ELSE 4 END
                FROM nutri_bot.food_alias a
                WHERE a.alias = :text
                   OR to_tsvector('russian', a.alias) @@ plainto_tsquery('russian', :text)
                   OR to_tsvector('english', a.alias) @@ plainto_tsquery('english', :text)
            ), best AS (
                SELECT id, max(m) AS m FROM cand GROUP BY id
            )
            SELECT best.m, %s
            FROM best JOIN nutri_bot.food f ON f.id = best.id
            WHERE f.active AND f.is_generic AND f.superseded_by IS NULL
            %s
            LIMIT :limit
            """.formatted(FoodRepository.FOOD_COLUMNS, ORDER_BY);

    private static final String FUZZY = """
            WITH cand AS (
                SELECT a.food_id AS id, 1 AS m FROM nutri_bot.food_alias a WHERE a.alias %% :text
                UNION ALL
                SELECT f.id, 1 FROM nutri_bot.food f WHERE f.is_generic AND :text <%% f.name_en
            ), best AS (
                SELECT id, max(m) AS m FROM cand GROUP BY id
            )
            SELECT best.m, %s
            FROM best JOIN nutri_bot.food f ON f.id = best.id
            WHERE f.active AND f.is_generic AND f.superseded_by IS NULL
            %s
            LIMIT :limit
            """.formatted(FoodRepository.FOOD_COLUMNS, ORDER_BY);

    private static final String BRANDED = """
            SELECT 2 AS m, %s
            FROM nutri_bot.food f
            WHERE f.source = 'fdc_branded' AND f.active
              AND to_tsvector('english', coalesce(f.brand, '') || ' ' || f.name_en) @@ plainto_tsquery('english', :text)
            ORDER BY ts_rank(to_tsvector('english', coalesce(f.brand, '') || ' ' || f.name_en),
                             plainto_tsquery('english', :text)) DESC,
                     length(f.name_en), f.id
            LIMIT :limit
            """.formatted(FoodRepository.FOOD_COLUMNS);

    private static final RowMapper<FoodHit> HIT_MAPPER = (rs, i) -> {
        FoodItem food = FoodRepository.FOOD_MAPPER.mapRow(rs, i);
        return new FoodHit(food, rs.getInt("m"));
    };

    private final NamedParameterJdbcTemplate jdbc;

    public FoodSearchRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<FoodHit> searchGeneric(SearchQuery query, int limit) {
        return jdbc.query(GENERIC, params(query, limit), HIT_MAPPER);
    }

    /** Trigram similarity on aliases and names, for misspellings. Slower; use when the main search finds little. */
    public List<FoodHit> searchFuzzy(SearchQuery query, int limit) {
        return jdbc.query(FUZZY, params(query, limit), HIT_MAPPER);
    }

    public List<FoodHit> searchBranded(SearchQuery query, int limit) {
        return jdbc.query(BRANDED, params(query, limit), HIT_MAPPER);
    }

    /** Regex of the qualifiers the query does not mention, e.g. {@code \m(dried|canned|...)\M}. */
    static String qualifierRegex(SearchQuery query) {
        List<String> words = QUALIFIERS.stream()
                .filter(q -> query.tokens().stream().noneMatch(t -> t.startsWith(q) || (t.length() >= 3 && q.startsWith(t))))
                .toList();
        return words.isEmpty() ? null : "\\m(" + String.join("|", words) + ")\\M";
    }

    /** True if a word or a run of up to 4 words of the query is a brand (see {@code brand_word}). */
    public boolean containsBrandWord(List<String> tokens) {
        List<String> phrases = new java.util.ArrayList<>();
        for (int start = 0; start < tokens.size(); start++) {
            for (int end = start + 1; end <= Math.min(tokens.size(), start + 4); end++) {
                phrases.add(String.join(" ", tokens.subList(start, end)));
            }
        }
        if (phrases.isEmpty()) {
            return false;
        }
        Boolean found = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM nutri_bot.brand_word WHERE word IN (:phrases))",
                new MapSqlParameterSource("phrases", phrases), Boolean.class);
        return Boolean.TRUE.equals(found);
    }

    private static MapSqlParameterSource params(SearchQuery query, int limit) {
        return new MapSqlParameterSource()
                .addValue("text", query.text())
                .addValue("state", query.desiredState() == null ? null : query.desiredState().dbValue())
                .addValue("hint", query.nameHint())
                .addValue("qualifiers", qualifierRegex(query))
                .addValue("categories", CATEGORY_PREFIXES)
                .addValue("limit", limit);
    }
}
