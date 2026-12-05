package com.nutritrack.bot.recipe.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.core.CallbackHandler;
import com.nutritrack.bot.diary.DiaryRepository;
import com.nutritrack.bot.diary.bot.CallbackIds;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.input.AmountUnit;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.search.SearchQuery;
import com.nutritrack.bot.recipe.RecipeRepository;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.recipe.model.PortionMode;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import com.nutritrack.bot.recipe.model.VersionStatus;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

/**
 * Buttons of the recipe screens ({@code rcp:<action>[:<id>]}). Screens are edited in place; starting a
 * dialog (new recipe, cook again, edit, typed portion) and logging a part of the pot send a new message
 * so the card stays.
 */
@Component
public class RecipeCallbackHandler implements CallbackHandler {

    private final RecipeBotService screens;
    private final RecipeService recipes;
    private final RecipeRepository repository;
    private final DiaryRepository diaryRepository;
    private final UserProfileService profiles;
    private final DialogSteps dialog;
    private final DiaryTexts t;
    private final CountCaloriesBot bot;

    public RecipeCallbackHandler(RecipeBotService screens, RecipeService recipes, RecipeRepository repository,
                                 DiaryRepository diaryRepository, UserProfileService profiles, DialogSteps dialog,
                                 DiaryTexts t, CountCaloriesBot bot) {
        this.screens = screens;
        this.recipes = recipes;
        this.repository = repository;
        this.diaryRepository = diaryRepository;
        this.profiles = profiles;
        this.dialog = dialog;
        this.t = t;
        this.bot = bot;
    }

    @Override
    public String feature() {
        return RecipeBotService.FEATURE;
    }

    @Override
    public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
        long userId = update.getTelegramUser().getId();
        UserProfile profile = profiles.getOrCreate(userId);
        Locale locale = update.getLocale();
        long chatId = update.getChatId();
        Optional<Long> id = data.idAsLong();
        Screen edit = null;
        Screen send = null;
        switch (data.action()) {
            case RecipeBotService.LIST -> edit = screens.list(profile, locale, null);
            case RecipeBotService.NEW -> {
                dialog.go(user, UserStep.RECIPE_NAMING);
                send = Screen.text(t.msg(MessageKey.RECIPE_ASK_NAME, locale));
            }
            case RecipeBotService.CARD -> edit = id.map(r -> screens.card(profile, locale, r)).orElse(null);
            case RecipeBotService.LOG -> edit = id.map(r -> screens.logMenu(profile, locale, r)).orElse(null);
            case RecipeBotService.FRACTION -> send = CallbackIds.idAnd(data.id())
                    .map(p -> screens.logFraction(profile, locale, p.id(), p.suffix())).orElse(null);
            case RecipeBotService.PORTION_COOKED, RecipeBotService.PORTION_RAW -> send = id
                    .map(r -> askPortion(user, profile, locale, r, RecipeBotService.PORTION_RAW.equals(data.action())))
                    .orElse(null);
            case RecipeBotService.COOK_AGAIN -> send = id.map(r -> recipes.cookAgain(userId, r)
                    .map(v -> v.status() == VersionStatus.DRAFT
                            ? goTo(user, UserStep.RECIPE_RAW_WEIGHT, screens.rawWeightPrompt(profile, locale, v))
                            : goTo(user, UserStep.RECIPE_WEIGHT, screens.cookAgain(profile, locale, v)))
                    .orElseGet(() -> notAvailable(locale))).orElse(null);
            case RecipeBotService.EDIT -> send = id.map(r -> recipes.edit(userId, r)
                    .map(v -> goTo(user, UserStep.RECIPE_INGREDIENTS, screens.ingredients(profile, locale, v,
                            t.msg(MessageKey.RECIPE_EDIT_NOTE, locale, v.recipeName(), v.versionNo()))))
                    .orElseGet(() -> notAvailable(locale))).orElse(null);
            case RecipeBotService.ARCHIVE -> edit = id.map(r -> {
                recipes.archive(userId, r);
                return screens.card(profile, locale, r);
            }).orElse(null);
            case RecipeBotService.INGREDIENT_PICK -> edit = CallbackIds.idAnd(data.id())
                    .filter(p -> parse(p.suffix()) > 0)
                    .map(p -> screens.added(profile, locale, p.id(), parse(p.suffix()))).orElse(null);
            case RecipeBotService.INGREDIENTS -> edit = recipes.current(userId)
                    .map(v -> goTo(user, UserStep.RECIPE_INGREDIENTS, screens.ingredients(profile, locale, v, null)))
                    .orElseGet(() -> notAvailable(locale));
            case RecipeBotService.INGREDIENT -> edit = recipes.current(userId)
                    .flatMap(v -> id.flatMap(i -> repository.ingredient(v.id(), i)))
                    .map(i -> screens.ingredientEditor(profile, locale, i))
                    .orElseGet(() -> notAvailable(locale));
            case RecipeBotService.INGREDIENT_ADJUST -> edit = CallbackIds.idAnd(data.id())
                    .flatMap(p -> recipes.adjustIngredient(userId, p.id(), parse(p.suffix())))
                    .map(i -> screens.ingredientEditor(profile, locale, i))
                    .orElseGet(() -> notAvailable(locale));
            case RecipeBotService.INGREDIENT_SWITCH -> edit = id.flatMap(i -> recipes.switchState(userId, i))
                    .map(i -> screens.ingredientEditor(profile, locale, i))
                    .orElseGet(() -> notAvailable(locale));
            case RecipeBotService.INGREDIENT_REMOVE -> {
                id.ifPresent(i -> recipes.removeIngredient(userId, i));
                edit = recipes.current(userId).map(v -> screens.ingredients(profile, locale, v, null))
                        .orElseGet(() -> notAvailable(locale));
            }
            case RecipeBotService.DONE -> edit = recipes.finishIngredients(userId).map(next -> {
                RecipeVersion v = recipes.current(userId).orElseThrow();
                return next == RecipeService.Next.RAW_WEIGHT
                        ? goTo(user, UserStep.RECIPE_RAW_WEIGHT, screens.rawWeightPrompt(profile, locale, v))
                        : goTo(user, UserStep.RECIPE_WEIGHT, screens.weighing(profile, locale, v, null));
            }).orElseGet(() -> notAvailable(locale));
            case RecipeBotService.POT -> edit = recipes.current(userId).map(v -> {
                recipes.chooseCookware(userId, id.filter(c -> c > 0).orElse(null));
                return goTo(user, UserStep.RECIPE_WEIGHT, screens.weighing(profile, locale, v, null));
            }).orElseGet(() -> notAvailable(locale));
            case RecipeBotService.NEW_POT -> {
                if (recipes.current(userId).isEmpty()) {
                    edit = notAvailable(locale);
                } else {
                    dialog.go(user, UserStep.RECIPE_COOKWARE_INPUT);
                    send = Screen.text(t.msg(MessageKey.COOKWARE_ASK, locale));
                }
            }
            case RecipeBotService.SAME_WEIGHT -> edit = recipes.current(userId)
                    .filter(v -> id.isPresent() && v.id() == id.get())
                    .flatMap(v -> recipes.latest(userId, v.recipeId()))
                    .map(previous -> {
                        Screen card = screens.finishCooking(profile, locale, previous.cookedWeightGrams(), true);
                        dialog.finish(user);
                        return card;
                    })
                    .orElseGet(() -> notAvailable(locale));
            case RecipeBotService.CANCEL -> {
                recipes.cancel(userId);
                dialog.finish(user);
                edit = Screen.text(t.msg(MessageKey.RECIPE_CANCELLED, locale));
            }
            case RecipeBotService.DRAFT -> edit = RecipeDraft.decode(data.id())
                    .map(d -> screens.draft(profile, locale, d)).orElse(null);
            case RecipeBotService.CONFIRM -> edit = RecipeDraft.decode(data.id())
                    .map(d -> screens.confirm(profile, locale, d)).orElse(null);
            case RecipeBotService.PICK -> edit = id.map(r -> picked(profile, locale, r)).orElse(null);
            default -> {
                return Optional.empty();
            }
        }
        if (edit != null) {
            bot.execute(edit.edit(chatId, update.getCallbackQuery().getMessage().getMessageId()));
        }
        return Optional.ofNullable(send).map(s -> s.send(chatId));
    }

    /** "Cooked grams…" / "Raw-equivalent grams…" (or "Raw → cooked" of a weight-only dish): ask for the amount. */
    private Screen askPortion(User user, UserProfile profile, Locale locale, long recipeId, boolean raw) {
        Optional<RecipeVersion> latest = recipes.latest(profile.userId(), recipeId);
        if (latest.isEmpty()) {
            return notAvailable(locale);
        }
        RecipeVersion v = latest.get();
        PortionMode mode = !v.loggable() ? PortionMode.RAW_ANSWER : raw ? PortionMode.RAW : PortionMode.COOKED;
        repository.setPendingPortion(profile.userId(), recipeId, mode);
        dialog.go(user, UserStep.RECIPE_PORTION);
        return Screen.text(t.msg(mode == PortionMode.COOKED ? MessageKey.RECIPE_PORTION_ASK_COOKED
                : MessageKey.RECIPE_PORTION_ASK_RAW, locale, v.recipeName()));
    }

    /** A recipe chosen from the result list of a typed food: the amount typed with it. */
    private Screen picked(UserProfile profile, Locale locale, long recipeId) {
        Optional<DiaryRepository.Pending> pending = diaryRepository.pending(profile.userId()).filter(p -> p.logQuery() != null);
        AmountUnit unit = pending.map(p -> p.logUnit() == null ? AmountUnit.NONE : AmountUnit.valueOf(p.logUnit()))
                .orElse(AmountUnit.NONE);
        Double amount = pending.map(DiaryRepository.Pending::logAmount).orElse(null);
        com.nutritrack.bot.food.model.PrepState state = pending.map(p -> SearchQuery.parse(p.logQuery()).desiredState()).orElse(null);
        return screens.fromSearch(profile, locale, recipeId, amount, unit, state);
    }

    private Screen goTo(User user, UserStep step, Screen screen) {
        dialog.go(user, step);
        return screen;
    }

    private Screen notAvailable(Locale locale) {
        return Screen.text(t.msg(MessageKey.RECIPE_NOT_AVAILABLE, locale));
    }

    private static double parse(String text) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
