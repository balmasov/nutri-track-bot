package com.nutritrack.bot.inline;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.model.Units;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.bot.FoodBotService;
import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.search.FoodSearchResult;
import com.nutritrack.bot.food.search.FoodSearchService;
import com.nutritrack.bot.service.message.MessageService;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.methods.AnswerInlineQuery;
import org.telegram.telegrambots.meta.api.objects.inlinequery.InlineQuery;
import org.telegram.telegrambots.meta.api.objects.inlinequery.inputmessagecontent.InputTextMessageContent;
import org.telegram.telegrambots.meta.api.objects.inlinequery.result.InlineQueryResult;
import org.telegram.telegrambots.meta.api.objects.inlinequery.result.InlineQueryResultArticle;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Inline mode ({@code @bot rice cooked} in any chat): up to {@link #MAX_RESULTS} foods of
 * {@link FoodSearchService} (the user's own recipes first, then reference foods) as article results with
 * kcal and macros per 100 g; choosing one posts a short nutrition card. Nothing is stored and no user or
 * profile is created: the language and display unit come from the user's profile if they have one, else
 * from the Telegram client language. Answers are personal (own recipes) and cached briefly.
 */
@Service
public class InlineSearchService {

    public static final int MAX_RESULTS = 10;
    /** Shorter queries are answered without searching (typing the first letter). */
    public static final int MIN_QUERY_LENGTH = 2;
    private static final int TITLE_MAX = 100;

    private final FoodSearchService search;
    private final UserProfileService profiles;
    private final FoodBotService foodTexts;
    private final MessageService messages;
    private final InlineProperties properties;

    public InlineSearchService(FoodSearchService search, UserProfileService profiles, FoodBotService foodTexts,
                               MessageService messages, InlineProperties properties) {
        this.search = search;
        this.profiles = profiles;
        this.foodTexts = foodTexts;
        this.messages = messages;
        this.properties = properties;
    }

    public AnswerInlineQuery answer(InlineQuery query) {
        String text = query.getQuery() == null ? "" : query.getQuery().strip();
        List<InlineQueryResult> results = new ArrayList<>();
        if (text.length() >= MIN_QUERY_LENGTH) {
            long userId = query.getFrom().getId();
            UserProfile profile = profiles.find(userId).orElseGet(() -> UserProfile.defaults(userId));
            Locale locale = profile.locale(telegramLocale(query.getFrom().getLanguageCode()));
            for (FoodSearchResult result : search.search(userId, text, locale, MAX_RESULTS)) {
                if (result.per100() != null) {
                    results.add(article(result, locale, profile.displayUnit()));
                }
            }
        }
        AnswerInlineQuery answer = new AnswerInlineQuery();
        answer.setInlineQueryId(query.getId());
        answer.setResults(results);
        answer.setIsPersonal(true);
        answer.setCacheTime(properties.cacheSeconds());
        return answer;
    }

    private InlineQueryResultArticle article(FoodSearchResult result, Locale locale, DisplayUnit unit) {
        InlineQueryResultArticle article = new InlineQueryResultArticle();
        article.setId(resultId(result));
        article.setTitle(truncate(title(result), TITLE_MAX));
        article.setDescription(description(result, locale));
        InputTextMessageContent content = new InputTextMessageContent();
        content.setMessageText(card(result, locale, unit));
        content.setDisableWebPagePreview(true);
        article.setInputMessageContent(content);
        return article;
    }

    /** Unique per answer: {@code r<recipeId>}, {@code f<foodId>}, {@code u<id>}. */
    static String resultId(FoodSearchResult result) {
        return switch (result.type()) {
            case USER_RECIPE -> "r" + result.id();
            case REFERENCE_FOOD -> "f" + result.id();
            case USER_FOOD -> "u" + result.id();
        };
    }

    private static String title(FoodSearchResult result) {
        if (result.type() == FoodSearchResult.Type.USER_RECIPE) {
            return "🍲 " + result.name();
        }
        return result.brand() != null && result.source() == FoodSource.FDC_BRANDED
                && !result.name().toLowerCase(Locale.ROOT).contains(result.brand().toLowerCase(Locale.ROOT))
                ? result.brand() + " " + result.name() : result.name();
    }

    /** "130 kcal · P 2.7 g · F 0.3 g · C 28.2 g per 100 g · cooked". */
    String description(FoodSearchResult result, Locale locale) {
        Nutrients n = result.per100();
        String line = msg(MessageKey.INLINE_DESCRIPTION, locale, number(n.kcal(), 0), number(n.protein(), 1),
                number(n.fat(), 1), number(n.carbs(), 1), basis(result.basisUnit(), locale));
        String tag = tag(result, locale);
        return tag == null ? line : line + " · " + tag;
    }

    /** The message posted to the chat when the result is chosen. */
    String card(FoodSearchResult result, Locale locale, DisplayUnit unit) {
        List<String> lines = new ArrayList<>();
        String tag = tag(result, locale);
        lines.add(tag == null ? title(result) : title(result) + " · " + tag);
        String nutrients = msg(MessageKey.FOOD_CARD_NUTRIENTS, locale, number(result.per100().kcal(), 0),
                number(result.per100().protein(), 1), number(result.per100().fat(), 1),
                number(result.per100().carbs(), 1));
        boolean recipe = result.type() == FoodSearchResult.Type.USER_RECIPE;
        lines.add(msg(recipe ? MessageKey.INLINE_CARD_PER_100_COOKED : MessageKey.FOOD_CARD_PER_100, locale,
                basis(result.basisUnit(), locale), nutrients));
        if (unit == DisplayUnit.OZ && "g".equals(result.basisUnit())) {
            Nutrients perOz = result.per100().forGrams(Units.GRAMS_PER_OUNCE);
            lines.add(msg(MessageKey.FOOD_CARD_PER_OZ, locale, number(Units.GRAMS_PER_OUNCE, 2),
                    msg(MessageKey.FOOD_CARD_NUTRIENTS, locale, number(perOz.kcal(), 0), number(perOz.protein(), 1),
                            number(perOz.fat(), 1), number(perOz.carbs(), 1))));
        }
        lines.add(msg(MessageKey.INLINE_CARD_SOURCE, locale, source(result, locale)));
        if (result.source() == FoodSource.OFF) {
            lines.add(msg(MessageKey.FOOD_OFF_ATTRIBUTION, locale));
        }
        return String.join("\n", lines);
    }

    private String tag(FoodSearchResult result, Locale locale) {
        if (result.type() == FoodSearchResult.Type.USER_RECIPE) {
            return msg(MessageKey.INLINE_RECIPE_TAG, locale);
        }
        return foodTexts.stateTag(result.state(), result.source(), locale);
    }

    private String source(FoodSearchResult result, Locale locale) {
        if (result.type() == FoodSearchResult.Type.USER_RECIPE) {
            return msg(MessageKey.INLINE_SOURCE_RECIPE, locale);
        }
        if (result.source() == FoodSource.USER) {
            return msg(MessageKey.INLINE_SOURCE_USER_PRODUCT, locale);
        }
        return foodTexts.sourceName(result.source(), locale);
    }

    private String basis(String basisUnit, Locale locale) {
        return msg("ml".equals(basisUnit) ? MessageKey.FOOD_UNIT_ML : MessageKey.FOOD_UNIT_G, locale);
    }

    /** Lenient like the chat updates: a missing or odd language code is "no preference" (English). */
    static Locale telegramLocale(String languageCode) {
        return languageCode == null || languageCode.isBlank() ? null : Locale.forLanguageTag(languageCode);
    }

    private static String number(Double value, int decimals) {
        return FoodBotService.number(value, decimals);
    }

    private static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1).strip() + "…";
    }

    private String msg(MessageKey key, Locale locale, Object... args) {
        String template = messages.getMessage(key, locale);
        return args.length == 0 ? template : String.format(template, args);
    }
}
