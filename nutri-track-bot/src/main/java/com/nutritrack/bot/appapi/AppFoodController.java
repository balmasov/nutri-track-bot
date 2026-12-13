package com.nutritrack.bot.appapi;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

/** {@code /api/app/v1/foods}: search and one food. See {@code docs/api/app-food-api.yaml}. */
@RestController
@RequestMapping(AppApiWebConfig.API + "/foods")
public class AppFoodController {

    private static final Set<String> LANGUAGES = Set.of("en", "ru");

    private final AppFoodService foods;

    public AppFoodController(AppFoodService foods) {
        this.foods = foods;
    }

    /**
     * @param q     food name in English or Russian, 2–100 characters
     * @param lang  language of the user interface ({@code en} or {@code ru}). Names and aliases of both
     *              languages are always searched; the parameter is part of the contract for later use.
     * @param limit 1–50 results, default 20
     */
    @GetMapping("/search")
    public AppDto.SearchResponse search(@RequestParam("q") String q,
                                        @RequestParam(name = "lang", defaultValue = "en") String lang,
                                        @RequestParam(name = "limit", required = false) Integer limit) {
        String text = q.strip();
        int length = text.codePointCount(0, text.length());
        if (length < AppFoodService.MIN_QUERY_LENGTH || length > AppFoodService.MAX_QUERY_LENGTH) {
            throw AppApiException.badRequest("bad_query");
        }
        if (!LANGUAGES.contains(lang)) {
            throw AppApiException.badRequest("bad_lang");
        }
        int results = limit == null ? AppFoodService.DEFAULT_LIMIT : limit;
        if (results < 1 || results > AppFoodService.MAX_LIMIT) {
            throw AppApiException.badRequest("bad_limit");
        }
        return foods.search(text, results);
    }

    /** One reference food with its portions, label serving, aliases, barcodes and raw ↔ cooked pairs. */
    @GetMapping("/{id}")
    public AppDto.FoodDetail food(@PathVariable("id") long id) {
        return foods.food(id).orElseThrow(AppApiException::notFound);
    }
}
