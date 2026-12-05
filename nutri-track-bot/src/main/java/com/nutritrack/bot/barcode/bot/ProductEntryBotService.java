package com.nutritrack.bot.barcode.bot;

import com.nutritrack.bot.barcode.BarcodePending;
import com.nutritrack.bot.barcode.BarcodeRepository;
import com.nutritrack.bot.barcode.label.AtwaterCheck;
import com.nutritrack.bot.barcode.label.LabelInput;
import com.nutritrack.bot.barcode.label.ServingInput;
import com.nutritrack.bot.barcode.label.UserProductService;
import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.bot.FoodBotService;
import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.Gtin;
import com.nutritrack.bot.food.product.ProductCatalog;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;

/**
 * Screens of "add a product from the label": name → serving size → Calories, Fat, Carbohydrate, Protein
 * (per serving as on the US label, or per 100 g) → Atwater check → saved, shown as a product card with
 * the amount buttons.
 */
@Service
public class ProductEntryBotService {

    static final int NAME_MIN = 2;
    static final int NAME_MAX = 100;

    private final BarcodeRepository repository;
    private final UserProductService userProducts;
    private final FoodRepository foods;
    private final ProductCatalog catalog;
    private final FoodBotService foodBot;
    private final BarcodeBotService barcodeBot;
    private final UserProfileService profiles;
    private final DiaryTexts t;

    public ProductEntryBotService(BarcodeRepository repository, UserProductService userProducts, FoodRepository foods,
                                  ProductCatalog catalog, FoodBotService foodBot, BarcodeBotService barcodeBot,
                                  UserProfileService profiles, DiaryTexts t) {
        this.repository = repository;
        this.userProducts = userProducts;
        this.foods = foods;
        this.catalog = catalog;
        this.foodBot = foodBot;
        this.barcodeBot = barcodeBot;
        this.profiles = profiles;
        this.t = t;
    }

    /** "Add from the label" pressed: remembers the barcode, asks for the name. */
    public Screen start(long userId, Locale locale, String gtin) {
        repository.startProduct(userId, gtin);
        return Screen.text(t.msg(MessageKey.PRODUCT_ASK_NAME, locale, Gtin.toEan13(gtin)));
    }

    /** @return the next prompt, or empty when the name is not acceptable (the error screen is in the result) */
    public StepResult name(long userId, Locale locale, String text) {
        String name = text.strip().replaceAll("\\s+", " ");
        if (name.length() < NAME_MIN || name.length() > NAME_MAX) {
            return StepResult.stay(Screen.text(t.msg(MessageKey.PRODUCT_NAME_INVALID, locale, NAME_MIN, NAME_MAX)));
        }
        repository.setName(userId, name);
        return StepResult.next(Screen.text(t.msg(MessageKey.PRODUCT_ASK_SERVING, locale)));
    }

    public StepResult serving(long userId, Locale locale, String text) {
        Optional<ServingInput.Serving> serving = ServingInput.parse(text);
        if (serving.isEmpty()) {
            return StepResult.stay(Screen.text(t.msg(MessageKey.PRODUCT_SERVING_INVALID, locale)));
        }
        repository.setServing(userId, serving.get().size(), serving.get().unit(), serving.get().text());
        return repository.pending(userId).map(p -> StepResult.next(valuesPrompt(locale, p)))
                .orElseGet(() -> StepResult.done(Screen.text(t.msg(MessageKey.PRODUCT_EXPIRED, locale))));
    }

    /** The values prompt for the chosen basis, with the button that switches per serving ↔ per 100 g. */
    public Screen valuesPrompt(Locale locale, BarcodePending p) {
        String unit = "ml".equals(p.servingUnit()) ? t.msg(MessageKey.FOOD_UNIT_ML, locale) : t.msg(MessageKey.FOOD_UNIT_G, locale);
        boolean per100 = p.basis() == BarcodePending.Basis.PER_100;
        String serving = DiaryTexts.number(p.servingSize(), 1) + " " + unit;
        String text = per100
                ? t.msg(MessageKey.PRODUCT_ASK_VALUES_100, locale, unit)
                : t.msg(MessageKey.PRODUCT_ASK_VALUES_SERVING, locale, serving);
        CallbackData toggle = CallbackData.of(BarcodeBotService.FEATURE, BarcodeBotService.BASIS,
                (per100 ? BarcodePending.Basis.SERVING : BarcodePending.Basis.PER_100).code());
        String button = per100 ? t.msg(MessageKey.PRODUCT_BUTTON_PER_SERVING, locale)
                : t.msg(MessageKey.PRODUCT_BUTTON_PER_100, locale, unit);
        return new Screen(text, new Screen.Rows().row(Screen.button(button, toggle)).build());
    }

    /** The basis button: switches and returns the new prompt (empty when the dialog is over). */
    public Optional<Screen> basis(long userId, Locale locale, BarcodePending.Basis basis) {
        if (repository.pending(userId).filter(p -> p.gtin() != null && p.servingSize() != null).isEmpty()) {
            return Optional.empty();
        }
        repository.setBasis(userId, basis);
        return repository.pending(userId).map(p -> valuesPrompt(locale, p));
    }

    public StepResult values(long userId, Locale locale, String text) {
        Optional<LabelInput.Values> values = LabelInput.parse(text);
        if (values.isEmpty()) {
            return StepResult.stay(Screen.text(t.msg(MessageKey.PRODUCT_VALUES_INVALID, locale)));
        }
        return outcome(userId, locale, userProducts.submit(userId, values.get()));
    }

    /** "Save as typed" after a failed check. */
    public StepResult saveAnyway(long userId, Locale locale) {
        return outcome(userId, locale, userProducts.saveAnyway(userId));
    }

    private StepResult outcome(long userId, Locale locale, UserProductService.Outcome outcome) {
        return switch (outcome) {
            case UserProductService.Saved saved -> StepResult.done(savedCard(userId, locale, saved));
            case UserProductService.NeedsCheck check -> StepResult.stay(checkScreen(locale, check));
            case UserProductService.Expired expired -> StepResult.done(Screen.text(t.msg(MessageKey.PRODUCT_EXPIRED, locale)));
        };
    }

    private Screen checkScreen(Locale locale, UserProductService.NeedsCheck needsCheck) {
        AtwaterCheck.Result check = needsCheck.check();
        LabelInput.Values v = needsCheck.values();
        String text = t.msg(MessageKey.PRODUCT_ATWATER_FAILED, locale, DiaryTexts.number(v.kcal(), 0),
                DiaryTexts.number(v.fat(), 1), DiaryTexts.number(v.carbs(), 1), DiaryTexts.number(v.protein(), 1),
                DiaryTexts.number(check.computedKcal(), 0));
        return new Screen(text, new Screen.Rows()
                .row(Screen.button(t.msg(MessageKey.PRODUCT_BUTTON_SAVE_ANYWAY, locale),
                        CallbackData.of(BarcodeBotService.FEATURE, BarcodeBotService.SAVE_ANYWAY)))
                .build());
    }

    private Screen savedCard(long userId, Locale locale, UserProductService.Saved saved) {
        Optional<FoodItem> food = foods.findById(saved.foodId());
        if (food.isEmpty()) {
            return Screen.text(t.msg(MessageKey.PRODUCT_EXPIRED, locale));
        }
        UserProfile profile = profiles.getOrCreate(userId);
        return barcodeBot.productCard(profile, locale, catalog.of(food.get()),
                foodBot.card(food.get(), saved.gtin(), locale, profile.displayUnit()),
                t.msg(MessageKey.PRODUCT_SAVED, locale));
    }

    /** What a dialog step answers and whether the dialog goes on. */
    public record StepResult(Screen screen, Transition transition) {

        public enum Transition { STAY, NEXT, DONE }

        static StepResult stay(Screen screen) {
            return new StepResult(screen, Transition.STAY);
        }

        static StepResult next(Screen screen) {
            return new StepResult(screen, Transition.NEXT);
        }

        static StepResult done(Screen screen) {
            return new StepResult(screen, Transition.DONE);
        }
    }
}
