package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.model.RepeatCandidate;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.food.product.Product;
import com.nutritrack.bot.food.product.ProductCatalog;
import com.nutritrack.bot.food.product.ProductRef;
import com.nutritrack.bot.food.search.FoodSearchResult;
import com.nutritrack.bot.food.search.FoodSearchService;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * "Add food" of the Mini App calendar: live food search (the user's recipes first, then reference foods and branded
 * products, as the chat search), the recently logged foods while the query is empty, and the card of a chosen product
 * (its label serving, if any). Read-only; logging goes through {@code POST /diary/entries}.
 */
@RestController
@RequestMapping(MiniAppWebConfig.API + "/foods")
public class MiniAppFoodController {

    static final int SEARCH_LIMIT = 20;
    static final int MIN_QUERY_LENGTH = 2;
    static final int MAX_QUERY_LENGTH = 100;

    private final FoodSearchService search;
    private final DiaryService diary;
    private final RecipeService recipes;
    private final ProductCatalog catalog;
    private final MiniAppSession session;
    private final DiaryTexts t;

    public MiniAppFoodController(FoodSearchService search, DiaryService diary, RecipeService recipes,
                                 ProductCatalog catalog, MiniAppSession session, DiaryTexts t) {
        this.search = search;
        this.diary = diary;
        this.recipes = recipes;
        this.catalog = catalog;
        this.session = session;
        this.t = t;
    }

    /** Foods and recipes matching {@code q}; empty below {@value #MIN_QUERY_LENGTH} characters. */
    @GetMapping("/search")
    public List<MiniAppDto.SearchItem> search(InitDataValidator.WebAppUser user,
                                              @RequestParam(value = "q", required = false) String q) {
        String text = q == null ? "" : q.strip();
        if (text.length() < MIN_QUERY_LENGTH) {
            return List.of();
        }
        if (text.length() > MAX_QUERY_LENGTH) {
            text = text.substring(0, MAX_QUERY_LENGTH);
        }
        Locale locale = session.locale(user);
        return search.search(user.id(), text, locale, SEARCH_LIMIT).stream()
                // A weight-only recipe has no calories to log.
                .filter(r -> r.type() != FoodSearchResult.Type.USER_RECIPE || r.kcalPer100() != null)
                .map(MiniAppFoodController::item)
                .toList();
    }

    /** What the user logged recently (newest first), with the last amount; lite mode: energy-dense ones. */
    @GetMapping("/recent")
    public List<MiniAppDto.SearchItem> recent(InitDataValidator.WebAppUser user) {
        UserProfile profile = session.profile(user);
        List<MiniAppDto.SearchItem> items = new ArrayList<>();
        for (RepeatCandidate c : diary.recent(user.id(), profile.lite())) {
            recentItem(user.id(), c).ifPresent(items::add);
        }
        return items;
    }

    /** The card of a product chosen from the search: per 100 g and the label serving. */
    @GetMapping("/product")
    public MiniAppDto.ProductCard product(InitDataValidator.WebAppUser user, @RequestParam("ref") String ref) {
        ProductRef productRef = ProductRef.decode(ref).orElseThrow(() -> MiniAppException.badRequest("bad_product"));
        Product product = catalog.find(productRef).orElseThrow(MiniAppException::notFound);
        return MiniAppDto.ProductCard.of(product, t.msg(MessageKey.FOOD_OFF_ATTRIBUTION, session.locale(user)));
    }

    static MiniAppDto.SearchItem item(FoodSearchResult r) {
        boolean recipe = r.type() == FoodSearchResult.Type.USER_RECIPE;
        return new MiniAppDto.SearchItem(recipe ? "recipe" : "food", recipe ? null : String.valueOf(r.id()),
                recipe ? r.id() : null, r.name(), r.brand(), r.state() == null ? null : r.state().dbValue(),
                r.basisUnit(), r.source() == null ? null : r.source().dbValue(), MiniAppDto.NutrientValues.of(r.per100()),
                null);
    }

    private Optional<MiniAppDto.SearchItem> recentItem(long userId, RepeatCandidate c) {
        if (c.recipeId() != null) {
            return recipes.latest(userId, c.recipeId()).filter(RecipeVersion::loggable)
                    .map(v -> new MiniAppDto.SearchItem("recipe", null, v.recipeId(), v.recipeName(), null, "cooked",
                            "g", "user", MiniAppDto.NutrientValues.of(v.per100Cooked()), c.grams()));
        }
        ProductRef ref = c.foodId() != null ? ProductRef.food(c.foodId()) : ProductRef.decode("o" + c.offCode()).orElse(null);
        if (ref == null) {
            return Optional.empty();
        }
        return catalog.find(ref).map(p -> new MiniAppDto.SearchItem("food", ref.encode(), null, p.name(), p.brand(),
                p.state() == null ? null : p.state().dbValue(), p.basisUnit(), p.source().dbValue(),
                MiniAppDto.NutrientValues.of(p.per100()), c.grams()));
    }
}
