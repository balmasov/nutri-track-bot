package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.model.FoodItem;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Food search: (1) the user's own foods and recipes ({@link UserFoodSearchProvider}, prompts 03/04),
 * (2) generic FDC foods, near-duplicates collapsed, raw and cooked variants on the first page,
 * (3) branded foods only when the query contains a brand word or asks for packaged products.
 */
@Service
public class FoodSearchService {

    /** Candidates fetched per requested result, so collapsing and diversifying have material. */
    private static final int CANDIDATE_FACTOR = 5;

    private final FoodSearchRepository repository;
    private final List<UserFoodSearchProvider> userProviders;

    public FoodSearchService(FoodSearchRepository repository, ObjectProvider<UserFoodSearchProvider> userProviders) {
        this.repository = repository;
        this.userProviders = userProviders.orderedStream().toList();
    }

    public List<FoodSearchResult> search(long userId, String query, Locale lang, int limit) {
        return search(userId, SearchQuery.parse(query), lang, limit);
    }

    public List<FoodSearchResult> search(long userId, SearchQuery query, Locale lang, int limit) {
        if (query.isEmpty() || limit <= 0) {
            return List.of();
        }
        List<FoodSearchResult> results = new ArrayList<>();
        for (UserFoodSearchProvider provider : userProviders) {
            results.addAll(provider.search(userId, query, lang, limit));
        }

        for (FoodItem food : searchReference(query, limit)) {
            results.add(toResult(food));
        }
        return results.size() > limit ? List.copyOf(results.subList(0, limit)) : results;
    }

    /**
     * Reference foods only, for callers without a user (the mobile app API): branded foods first when
     * the query contains a brand word or asks for packaged products, then the generic foods of
     * {@link #referenceFoods}. Never the foods, products or recipes of a bot user.
     */
    public List<FoodItem> searchReference(SearchQuery query, int limit) {
        if (query.isEmpty() || limit <= 0) {
            return List.of();
        }
        boolean brandFirst = query.packaged() || repository.containsBrandWord(query.tokens());
        List<FoodHit> branded = brandFirst ? repository.searchBranded(query, limit) : List.of();
        List<FoodHit> generic = referenceFoods(query, limit);

        List<FoodItem> reference = new ArrayList<>();
        branded.forEach(hit -> reference.add(hit.food()));
        generic.forEach(hit -> reference.add(hit.food()));
        return reference.size() > limit ? List.copyOf(reference.subList(0, limit)) : reference;
    }

    /** Generic reference foods, ranked, collapsed and diversified. */
    public List<FoodHit> referenceFoods(SearchQuery query, int limit) {
        int candidates = limit * CANDIDATE_FACTOR;
        Map<Long, FoodHit> hits = new LinkedHashMap<>();
        repository.searchGeneric(query, candidates).forEach(hit -> hits.putIfAbsent(hit.food().id(), hit));
        if (hits.isEmpty()) {
            repository.searchFuzzy(query, candidates).forEach(hit -> hits.putIfAbsent(hit.food().id(), hit));
        }
        List<FoodHit> collapsed = NearDuplicateCollapser.collapse(new ArrayList<>(hits.values()));
        List<FoodHit> diversified = StateDiversifier.diversify(collapsed, limit, query.desiredState());
        return diversified.size() > limit ? List.copyOf(diversified.subList(0, limit)) : diversified;
    }

    private static FoodSearchResult toResult(FoodItem food) {
        return new FoodSearchResult(FoodSearchResult.Type.REFERENCE_FOOD, food.id(), food.name(), food.brand(),
                food.state(), food.basisUnit(), food.source(), food.per100());
    }
}
