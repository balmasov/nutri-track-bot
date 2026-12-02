package com.nutritrack.bot.barcode.bot;

import com.nutritrack.bot.barcode.BarcodePending;
import com.nutritrack.bot.barcode.BarcodeRepository;
import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.model.Units;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.product.Product;
import com.nutritrack.bot.food.product.ProductCatalog;
import com.nutritrack.bot.food.product.ProductRef;
import com.nutritrack.bot.recipe.WeightInput;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Enter g / oz" on a product card: {@code 45 g}, {@code 1.5 oz}, {@code 45} (in the display unit),
 * {@code 250 ml}, {@code 8 fl oz} → the draft card. Millilitres of a product per 100 g count as grams
 * (shown with "approx.").
 */
@Component
public class BarcodeAmountStep implements StepService {

    private static final Pattern VOLUME = Pattern.compile("(\\d{1,5}(?:[.,]\\d{1,2})?)\\s*(fl\\.?\\s*oz|ml|мл)\\.?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final BarcodeRepository repository;
    private final ProductCatalog catalog;
    private final BarcodeBotService barcodeBot;
    private final UserProfileService profiles;
    private final DialogSteps dialog;
    private final DiaryTexts t;

    public BarcodeAmountStep(BarcodeRepository repository, ProductCatalog catalog, BarcodeBotService barcodeBot,
                             UserProfileService profiles, DialogSteps dialog, DiaryTexts t) {
        this.repository = repository;
        this.catalog = catalog;
        this.barcodeBot = barcodeBot;
        this.profiles = profiles;
        this.dialog = dialog;
        this.t = t;
    }

    @Override
    public UserStep step() {
        return UserStep.BARCODE_AMOUNT;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        Locale locale = update.getLocale();
        long userId = update.getTelegramUser().getId();
        Optional<Product> product = repository.pending(userId).map(BarcodePending::productRef)
                .flatMap(ProductRef::decode).flatMap(catalog::find);
        if (dialog.leavesDialog(update, locale) || product.isEmpty()) {
            return dialog.finishAndRoute(user, update);
        }
        UserProfile profile = profiles.getOrCreate(userId);
        String text = update.getUserMsg().strip();
        Matcher volume = VOLUME.matcher(text);
        Double grams;
        boolean approx = false;
        if (volume.matches()) {
            double value = Double.parseDouble(volume.group(1).replace(',', '.'));
            grams = volume.group(2).toLowerCase(Locale.ROOT).startsWith("fl") ? Units.fluidOuncesToMl(value) : value;
            approx = !"ml".equals(product.get().basisUnit());
        } else {
            grams = WeightInput.grams(text, profile.displayUnit()).orElse(null);
        }
        if (grams == null || grams <= 0 || grams > 100_000) {
            return Screen.text(t.msg(MessageKey.BARCODE_AMOUNT_INVALID, locale)).send(update.getChatId());
        }
        dialog.finish(user);
        repository.clear(userId);
        return barcodeBot.amountDraft(profile, locale, product.get(), grams, approx).send(update.getChatId());
    }
}
