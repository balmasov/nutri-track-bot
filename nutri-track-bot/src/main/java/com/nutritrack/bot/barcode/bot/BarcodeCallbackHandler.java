package com.nutritrack.bot.barcode.bot;

import com.nutritrack.bot.barcode.BarcodePending;
import com.nutritrack.bot.barcode.BarcodeRepository;
import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.core.CallbackHandler;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.food.model.Gtin;
import com.nutritrack.bot.food.product.ProductCatalog;
import com.nutritrack.bot.food.product.ProductRef;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

/**
 * Buttons of the barcode flows ({@code bc:<action>[:<id>]}): type the digits, enter g/oz, add a
 * product from the label, per serving ↔ per 100 g, save values that failed the Atwater check. The
 * amount buttons of a product card are diary draft buttons ({@code log:d:...}).
 */
@Component
public class BarcodeCallbackHandler implements CallbackHandler {

    private final BarcodeBotService barcodeBot;
    private final ProductEntryBotService entry;
    private final BarcodeRepository repository;
    private final ProductCatalog catalog;
    private final DialogSteps dialog;
    private final CountCaloriesBot bot;
    private final DiaryTexts t;

    public BarcodeCallbackHandler(BarcodeBotService barcodeBot, ProductEntryBotService entry, BarcodeRepository repository,
                                  ProductCatalog catalog, DialogSteps dialog, CountCaloriesBot bot, DiaryTexts t) {
        this.barcodeBot = barcodeBot;
        this.entry = entry;
        this.repository = repository;
        this.catalog = catalog;
        this.dialog = dialog;
        this.bot = bot;
        this.t = t;
    }

    @Override
    public String feature() {
        return BarcodeBotService.FEATURE;
    }

    @Override
    public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
        long userId = update.getTelegramUser().getId();
        long chatId = update.getChatId();
        Locale locale = update.getLocale();
        return switch (data.action()) {
            case BarcodeBotService.TYPE -> {
                dialog.go(user, UserStep.BARCODE_DIGITS);
                yield Optional.of(barcodeBot.askDigits(locale).send(chatId));
            }
            case BarcodeBotService.AMOUNT -> Optional.ofNullable(data.id()).flatMap(ProductRef::decode)
                    .flatMap(catalog::find)
                    .map(product -> {
                        repository.startAmount(userId, product.ref().encode());
                        dialog.go(user, UserStep.BARCODE_AMOUNT);
                        return Screen.text(t.msg(MessageKey.BARCODE_ASK_AMOUNT, locale, product.name())).send(chatId);
                    })
                    .or(() -> Optional.of(Screen.text(t.msg(MessageKey.LOG_EXPIRED, locale)).send(chatId)));
            case BarcodeBotService.ADD -> Optional.ofNullable(data.id()).flatMap(Gtin::normalize)
                    .map(gtin -> {
                        dialog.go(user, UserStep.PRODUCT_NAME);
                        return entry.start(userId, locale, gtin).send(chatId);
                    });
            case BarcodeBotService.BASIS -> {
                entry.basis(userId, locale, BarcodePending.Basis.fromCode(data.id())).ifPresent(screen ->
                        bot.execute(screen.edit(chatId, update.getCallbackQuery().getMessage().getMessageId())));
                yield Optional.empty();
            }
            case BarcodeBotService.SAVE_ANYWAY -> {
                ProductEntryBotService.StepResult result = entry.saveAnyway(userId, locale);
                if (result.transition() == ProductEntryBotService.StepResult.Transition.DONE) {
                    dialog.finish(user);
                }
                yield Optional.of(result.screen().send(chatId));
            }
            default -> Optional.empty();
        };
    }
}
