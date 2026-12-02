package com.nutritrack.bot.barcode.bot;

import com.nutritrack.bot.barcode.BarcodeImageDecoder;
import com.nutritrack.bot.barcode.TelegramFileDownloader;
import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.DiaryRepository;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.Draft;
import com.nutritrack.bot.diary.bot.LogBotService;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.Units;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.bot.FoodBotService;
import com.nutritrack.bot.food.model.Gtin;
import com.nutritrack.bot.food.product.Product;
import com.nutritrack.bot.food.product.ProductCatalog;
import com.nutritrack.bot.food.search.BarcodeLookupService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.Document;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.PhotoSize;

import java.io.IOException;
import java.util.Comparator;
import java.util.Locale;
import java.util.Optional;

/**
 * Barcode screens: a photo (or an image sent as a document) is downloaded into memory, decoded and looked
 * up; typed digits are looked up directly. A found product shows its card with amount buttons that open
 * the diary draft card ({@code log:d:...}), so a scan is logged in two taps: "1 serving" → ✅ Log.
 */
@Service
public class BarcodeBotService {

    private static final Logger logger = LoggerFactory.getLogger(BarcodeBotService.class);

    public static final String FEATURE = "bc";
    /** "Type the digits" (after a photo without a readable barcode). */
    public static final String TYPE = "type";
    /** "Enter g / oz" on a product card: {@code bc:g:<productRef>}. */
    public static final String AMOUNT = "g";
    /** "Add from the label": {@code bc:add:<gtin>}. */
    public static final String ADD = "add";
    /** Basis of the typed label values: {@code bc:basis:serving|100}. */
    public static final String BASIS = "basis";
    /** Save label values that failed the Atwater check. */
    public static final String SAVE_ANYWAY = "save";

    /** Telegram's getFile limit. */
    static final long MAX_IMAGE_BYTES = 20L * 1024 * 1024;

    private final TelegramFileDownloader files;
    private final BarcodeImageDecoder decoder;
    private final BarcodeLookupService lookup;
    private final ProductCatalog catalog;
    private final FoodBotService foodBot;
    private final UserProfileService profiles;
    private final DiaryService diary;
    private final DiaryRepository diaryRepository;
    private final LogBotService logBot;
    private final DiaryTexts t;

    public BarcodeBotService(TelegramFileDownloader files, BarcodeImageDecoder decoder, BarcodeLookupService lookup,
                             ProductCatalog catalog, FoodBotService foodBot, UserProfileService profiles,
                             DiaryService diary, DiaryRepository diaryRepository, LogBotService logBot, DiaryTexts t) {
        this.logBot = logBot;
        this.files = files;
        this.decoder = decoder;
        this.lookup = lookup;
        this.catalog = catalog;
        this.foodBot = foodBot;
        this.profiles = profiles;
        this.diary = diary;
        this.diaryRepository = diaryRepository;
        this.t = t;
    }

    /** A photo, or a document whose MIME type is an image. */
    public static boolean hasImage(CustomUpdate update) {
        return imageFileId(update).isPresent();
    }

    /** The photo message: download → decode → lookup → card (or a tip with "Type the digits"). */
    public Screen photo(CustomUpdate update) {
        long userId = update.getTelegramUser().getId();
        Locale locale = update.getLocale();
        Optional<String> fileId = imageFileId(update);
        if (fileId.isEmpty()) {
            return Screen.text(t.msg(MessageKey.BARCODE_UNREADABLE, locale));
        }
        byte[] bytes;
        try {
            bytes = files.download(fileId.get(), MAX_IMAGE_BYTES);
        } catch (IOException e) {
            logger.warn("Could not download image {}: {}", fileId.get(), e.getMessage());
            return withTypeButton(t.msg(MessageKey.BARCODE_DOWNLOAD_FAILED, locale), locale);
        }
        long started = System.nanoTime();
        BarcodeImageDecoder.Outcome outcome = decoder.decode(bytes);
        long millis = (System.nanoTime() - started) / 1_000_000;
        return switch (outcome) {
            case BarcodeImageDecoder.Found found -> {
                logger.info("Barcode {} ({}) decoded in {} ms by variant {}", found.scan().text(),
                        found.scan().format(), millis, found.scan().variant());
                yield result(userId, locale, lookup.lookupGtin(userId, found.scan().gtin()));
            }
            case BarcodeImageDecoder.NoBarcode none -> {
                logger.info("No barcode found in a {}-byte image ({} ms)", bytes.length, millis);
                yield withTypeButton(t.msg(MessageKey.BARCODE_NO_BARCODE, locale), locale);
            }
            case BarcodeImageDecoder.Unreadable unreadable ->
                    withTypeButton(t.msg(MessageKey.BARCODE_UNREADABLE, locale), locale);
        };
    }

    /** Digits typed in the main menu or after "Type the digits". */
    public Screen typed(long userId, Locale locale, String digits) {
        return result(userId, locale, lookup.lookup(userId, digits));
    }

    /** "Type the digits": the prompt (the caller moves the user to the digits step). */
    public Screen askDigits(Locale locale) {
        return Screen.text(t.msg(MessageKey.BARCODE_ASK_DIGITS, locale));
    }

    Screen result(long userId, Locale locale, BarcodeLookupService.Result result) {
        UserProfile profile = profiles.getOrCreate(userId);
        // A scanned product is not the answer to the last typed food name ("Change food" would be wrong).
        diaryRepository.setPendingLog(userId, null, null, null);
        DisplayUnit unit = profile.displayUnit();
        return switch (result) {
            case BarcodeLookupService.FoundFood found -> productCard(profile, locale, catalog.of(found.food()),
                    foodBot.card(found.food(), found.gtin(), locale, unit), null);
            case BarcodeLookupService.FoundUserProduct found -> productCard(profile, locale, catalog.of(found.food()),
                    foodBot.card(found.food(), found.gtin(), locale, unit), null);
            case BarcodeLookupService.FoundOff found -> productCard(profile, locale, ProductCatalog.of(found.product()),
                    foodBot.offCard(found.product(), locale, unit), null);
            case BarcodeLookupService.NotFound notFound -> notFound(locale, notFound.gtin());
        };
    }

    /** "Not found — add it from the label?" */
    Screen notFound(Locale locale, String gtin) {
        Screen.Rows rows = new Screen.Rows()
                .row(Screen.button(t.msg(MessageKey.BARCODE_BUTTON_ADD, locale), CallbackData.of(FEATURE, ADD, gtin)));
        return new Screen(t.msg(MessageKey.BARCODE_NOT_FOUND, locale, Gtin.toEan13(gtin)), rows.build());
    }

    /**
     * The product card (label serving and per 100 g, source, confidence; Open Food Facts with the
     * lower-confidence tag and ODbL attribution) with the amount buttons: 1 / ½ / 2 servings (label
     * values), enter g/oz, whole package (when its size is known).
     */
    public Screen productCard(UserProfile profile, Locale locale, Product product, String card, String header) {
        DisplayUnit unit = profile.displayUnit();
        Meal meal = profile.defaultMeal(diary.clock());
        Screen.Rows rows = new Screen.Rows();
        if (product.serving() != null) {
            rows.row(Screen.button(t.msg(MessageKey.BARCODE_BUTTON_SERVING_ONE, locale),
                            draftData(Draft.servings(product.ref(), 1, meal))),
                    Screen.button(t.msg(MessageKey.BARCODE_BUTTON_SERVING_HALF, locale),
                            draftData(Draft.servings(product.ref(), 0.5, meal))),
                    Screen.button(t.msg(MessageKey.BARCODE_BUTTON_SERVING_TWO, locale),
                            draftData(Draft.servings(product.ref(), 2, meal))));
        } else {
            double standard = unit == DisplayUnit.OZ ? Units.ouncesToGrams(1) : 100;
            rows.row(Screen.button(t.amount(standard, unit, locale), draftData(Draft.grams(product.ref(), standard, meal))));
        }
        rows.row(Screen.button(t.msg(MessageKey.BARCODE_BUTTON_AMOUNT, locale),
                CallbackData.of(FEATURE, AMOUNT, product.ref().encode())));
        if (product.hasPackage()) {
            String size = "ml".equals(product.basisUnit())
                    ? DiaryTexts.number(product.packageSize(), 0) + " " + t.msg(MessageKey.FOOD_UNIT_ML, locale)
                    : t.amount(product.packageSize(), unit, locale);
            rows.row(Screen.button(t.msg(MessageKey.BARCODE_BUTTON_PACKAGE, locale, size),
                    draftData(Draft.grams(product.ref(), product.packageSize(), meal))));
        }
        String text = header == null ? card : header + "\n\n" + card;
        return new Screen(text, rows.build());
    }

    /** The draft card for an amount typed after "Enter g / oz". */
    public Screen amountDraft(UserProfile profile, Locale locale, Product product, double grams, boolean approx) {
        Meal meal = profile.defaultMeal(diary.clock());
        return logBot.draft(profile, locale, product, new Draft(product.ref(), grams, false, meal, approx), false);
    }

    private static CallbackData draftData(Draft draft) {
        return CallbackData.of(LogBotService.FEATURE, LogBotService.DRAFT, draft.encode());
    }

    private Screen withTypeButton(String text, Locale locale) {
        return new Screen(text, new Screen.Rows()
                .row(Screen.button(t.msg(MessageKey.BARCODE_BUTTON_TYPE, locale), CallbackData.of(FEATURE, TYPE)))
                .build());
    }

    private static Optional<String> imageFileId(CustomUpdate update) {
        Message message = update.getMessage();
        if (message == null) {
            return Optional.empty();
        }
        if (message.hasPhoto() && !message.getPhoto().isEmpty()) {
            return message.getPhoto().stream()
                    .max(Comparator.comparingLong(BarcodeBotService::pixels))
                    .map(PhotoSize::getFileId);
        }
        Document document = message.getDocument();
        if (document != null && document.getMimeType() != null && document.getMimeType().startsWith("image/")) {
            return Optional.ofNullable(document.getFileId());
        }
        return Optional.empty();
    }

    private static long pixels(PhotoSize size) {
        long area = (long) (size.getWidth() == null ? 0 : size.getWidth()) * (size.getHeight() == null ? 0 : size.getHeight());
        return area > 0 ? area : (size.getFileSize() == null ? 0 : size.getFileSize());
    }
}
