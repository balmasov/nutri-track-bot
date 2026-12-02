package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.food.search.FoodHit;
import com.nutritrack.bot.food.search.FoodSearchService;
import com.nutritrack.bot.food.search.SearchQuery;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.recipe.model.Recipe;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Optional;

/**
 * Recipe editor on top of {@link RecipeService}: versions are listed read-only; "Edit" creates a new draft version
 * with the latest ingredients (the same unfinished version the chat dialog uses, one per user), whose ingredients
 * can be added, changed and removed; entering the cooked weight computes it and marks it ready. A ready version is
 * never changed (the draft endpoints only reach the unfinished version; the database trigger enforces it too).
 */
@RestController
@RequestMapping(MiniAppWebConfig.API + "/recipes")
public class MiniAppRecipeController {

    static final double MAX_GRAMS = 100_000;
    static final int SEARCH_LIMIT = 10;

    private final RecipeService recipes;
    private final FoodRepository foods;
    private final FoodSearchService search;
    private final UserLane lane;

    public MiniAppRecipeController(RecipeService recipes, FoodRepository foods, FoodSearchService search, UserLane lane) {
        this.recipes = recipes;
        this.foods = foods;
        this.search = search;
        this.lane = lane;
    }

    @GetMapping
    public MiniAppDto.Recipes list(InitDataValidator.WebAppUser user) {
        List<MiniAppDto.RecipeSummary> list = recipes.recipes(user.id()).stream()
                .map(l -> new MiniAppDto.RecipeSummary(l.recipe().id(), l.recipe().name(),
                        MiniAppDto.Version.of(l.latest(), null)))
                .toList();
        return new MiniAppDto.Recipes(list, recipes.current(user.id()).map(this::withIngredients).orElse(null));
    }

    /** A new recipe: an empty draft version 1 (replaces any unfinished version, as in the chat). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MiniAppDto.Version create(InitDataValidator.WebAppUser user, @RequestBody MiniAppDto.NewRecipe request) {
        String name = request.name() == null ? "" : request.name().strip();
        if (name.isEmpty() || name.length() > RecipeService.NAME_MAX) {
            throw MiniAppException.badRequest("bad_name");
        }
        return withIngredients(lane.call(user.id(), () -> recipes.start(user.id(), name)));
    }

    @GetMapping("/{id}")
    public MiniAppDto.RecipeDetail recipe(InitDataValidator.WebAppUser user, @PathVariable long id) {
        Recipe recipe = recipes.recipe(user.id(), id).orElseThrow(MiniAppException::notFound);
        List<MiniAppDto.Version> versions = recipes.versions(user.id(), id).stream()
                .filter(RecipeVersion::ready)
                .map(v -> MiniAppDto.Version.of(v, null)).toList();
        MiniAppDto.Version draft = recipes.current(user.id()).filter(v -> v.recipeId() == id)
                .map(this::withIngredients).orElse(null);
        return new MiniAppDto.RecipeDetail(recipe.id(), recipe.name(), recipe.archived(), versions, draft);
    }

    @GetMapping("/{id}/versions/{versionId}")
    public MiniAppDto.Version version(InitDataValidator.WebAppUser user, @PathVariable long id,
                                     @PathVariable long versionId) {
        return recipes.version(user.id(), versionId).filter(v -> v.recipeId() == id)
                .map(this::withIngredients).orElseThrow(MiniAppException::notFound);
    }

    /** "Edit": a new draft version with the latest ready version's ingredients (that version stays as it is). */
    @PostMapping("/{id}/edit")
    @ResponseStatus(HttpStatus.CREATED)
    public MiniAppDto.Version edit(InitDataValidator.WebAppUser user, @PathVariable long id) {
        recipes.recipe(user.id(), id).orElseThrow(MiniAppException::notFound);
        return lane.call(user.id(), () -> recipes.edit(user.id(), id))
                .map(this::withIngredients)
                .orElseThrow(() -> MiniAppException.conflict("no_ready_version"));
    }

    // --- the unfinished version ----------------------------------------------------------------------

    @GetMapping("/draft")
    public ResponseEntity<MiniAppDto.Version> draft(InitDataValidator.WebAppUser user) {
        return recipes.current(user.id()).map(this::withIngredients).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @DeleteMapping("/draft")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(InitDataValidator.WebAppUser user) {
        lane.run(user.id(), () -> recipes.cancel(user.id()));
    }

    @PostMapping("/draft/ingredients")
    public MiniAppDto.Version addIngredient(InitDataValidator.WebAppUser user,
                                            @RequestBody MiniAppDto.AddIngredient request) {
        double grams = grams(request.grams());
        if (request.foodId() == null || foods.findById(request.foodId()).isEmpty()) {
            throw MiniAppException.badRequest("bad_food");
        }
        return lane.call(user.id(), () -> {
            recipes.addIngredient(user.id(), request.foodId(), grams).orElseThrow(MiniAppRecipeController::noDraft);
            return currentDraft(user.id());
        });
    }

    @PutMapping("/draft/ingredients/{ingredientId}")
    public MiniAppDto.Version setIngredient(InitDataValidator.WebAppUser user, @PathVariable long ingredientId,
                                            @RequestBody MiniAppDto.SetGrams request) {
        double grams = grams(request.grams());
        return lane.call(user.id(), () -> {
            recipes.current(user.id()).orElseThrow(MiniAppRecipeController::noDraft);
            recipes.setIngredientGrams(user.id(), ingredientId, grams).orElseThrow(MiniAppException::notFound);
            return currentDraft(user.id());
        });
    }

    @DeleteMapping("/draft/ingredients/{ingredientId}")
    public MiniAppDto.Version removeIngredient(InitDataValidator.WebAppUser user, @PathVariable long ingredientId) {
        return lane.call(user.id(), () -> {
            recipes.current(user.id()).orElseThrow(MiniAppRecipeController::noDraft);
            recipes.removeIngredient(user.id(), ingredientId);
            return currentDraft(user.id());
        });
    }

    /**
     * The cooked weight: gross in the chosen cookware (its tare is subtracted) or net without one. The version is
     * computed with {@code RecipeMath} and becomes ready (immutable). A version without ingredients needs
     * {@code rawGrams} (weight-only recipe).
     */
    @PostMapping("/draft/cook")
    public MiniAppDto.Version cook(InitDataValidator.WebAppUser user, @RequestBody MiniAppDto.Cook request) {
        double weight = grams(request.weightGrams());
        Long cookwareId = request.cookwareId();
        if (cookwareId != null && recipes.cookware(user.id(), cookwareId).isEmpty()) {
            throw MiniAppException.badRequest("bad_cookware");
        }
        return lane.call(user.id(), () -> {
            RecipeVersion v = recipes.current(user.id()).orElseThrow(MiniAppRecipeController::noDraft);
            if (recipes.ingredients(v.id()).isEmpty()) {
                if (v.rawTotalGrams() == null) {
                    recipes.setRawWeight(user.id(), grams(request.rawGrams()));
                }
            } else {
                recipes.finishIngredients(user.id());
            }
            recipes.chooseCookware(user.id(), cookwareId);
            Optional<RecipeVersion> ready;
            try {
                ready = recipes.finishCooking(user.id(), weight, cookwareId == null);
            } catch (IllegalArgumentException e) {
                throw MiniAppException.badRequest("weight_not_above_tare");
            }
            return ready.map(this::withIngredients).orElseThrow(MiniAppRecipeController::noDraft);
        });
    }

    @GetMapping("/cookware")
    public List<MiniAppDto.CookwareItem> cookware(InitDataValidator.WebAppUser user) {
        return recipes.cookware(user.id()).stream().map(MiniAppDto.CookwareItem::of).toList();
    }

    /** Ingredient search: reference foods, raw/dry variants preferred unless the query names a state (as in the chat). */
    @GetMapping("/foods")
    public List<MiniAppDto.Food> foods(InitDataValidator.WebAppUser user, @RequestParam("q") String q) {
        SearchQuery query = SearchQuery.parse(q == null ? "" : q.strip());
        if (query.isEmpty() || q.strip().length() < 2) {
            return List.of();
        }
        SearchQuery preferRaw = query.desiredState() != null ? query
                : new SearchQuery(query.text(), query.tokens(), query.head(), PrepState.RAW, "raw", query.packaged());
        return search.referenceFoods(preferRaw, SEARCH_LIMIT).stream().map(FoodHit::food)
                .map(MiniAppDto.Food::of).toList();
    }

    private MiniAppDto.Version currentDraft(long userId) {
        return recipes.current(userId).map(this::withIngredients).orElseThrow(MiniAppRecipeController::noDraft);
    }

    private MiniAppDto.Version withIngredients(RecipeVersion v) {
        return MiniAppDto.Version.of(v, recipes.ingredients(v.id()));
    }

    private static double grams(Double grams) {
        if (grams == null || !(grams > 0 && grams <= MAX_GRAMS)) {
            throw MiniAppException.badRequest("bad_amount");
        }
        return grams;
    }

    private static MiniAppException noDraft() {
        return MiniAppException.conflict("no_draft");
    }
}
