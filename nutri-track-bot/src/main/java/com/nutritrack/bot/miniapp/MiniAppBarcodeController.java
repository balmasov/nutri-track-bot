package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.barcode.BarcodeImageDecoder;
import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.food.model.Gtin;
import com.nutritrack.bot.food.product.ProductCatalog;
import com.nutritrack.bot.food.search.BarcodeLookupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Barcode lookup for the live scanner (the SPA decodes camera frames with a WASM decoder and sends the digits)
 * and the photo-upload fallback (the image is decoded here with the same {@link BarcodeImageDecoder} as chat
 * photos, in memory only). Lookup order as in the chat: FDC → the user's label products → Open Food Facts.
 */
@RestController
@RequestMapping(MiniAppWebConfig.API + "/barcode")
public class MiniAppBarcodeController {

    private static final Logger logger = LoggerFactory.getLogger(MiniAppBarcodeController.class);

    private final BarcodeLookupService lookup;
    private final BarcodeImageDecoder decoder;
    private final ProductCatalog catalog;
    private final MiniAppSession session;
    private final DiaryTexts t;
    private final Semaphore decoding;

    public MiniAppBarcodeController(BarcodeLookupService lookup, BarcodeImageDecoder decoder, ProductCatalog catalog,
                                    MiniAppSession session, DiaryTexts t, MiniAppProperties properties) {
        this.lookup = lookup;
        this.decoder = decoder;
        this.catalog = catalog;
        this.session = session;
        this.t = t;
        this.decoding = new Semaphore(Math.max(1, properties.decodeConcurrency()));
    }

    /** Digits from the live scanner or typed: 8, 12 or 13 digits (leading zeros do not matter). */
    @GetMapping("/{digits}")
    public MiniAppDto.ProductCard lookup(InitDataValidator.WebAppUser user, @PathVariable String digits) {
        if (!Gtin.looksLikeBarcode(digits)) {
            throw MiniAppException.badRequest("bad_barcode");
        }
        return card(user, lookup.lookup(user.id(), digits));
    }

    /** Photo fallback: multipart field {@code image}. 422 {@code no_barcode} / {@code unreadable} when nothing is found. */
    @PostMapping(path = "/decode", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MiniAppDto.ProductCard decode(InitDataValidator.WebAppUser user, @RequestPart("image") MultipartFile image)
            throws IOException, InterruptedException {
        if (image.isEmpty()) {
            throw MiniAppException.badRequest("unreadable");
        }
        byte[] bytes = image.getBytes();
        if (!decoding.tryAcquire(10, TimeUnit.SECONDS)) {
            throw new MiniAppException(HttpStatus.TOO_MANY_REQUESTS, "busy");
        }
        BarcodeImageDecoder.Outcome outcome;
        long started = System.nanoTime();
        try {
            outcome = decoder.decode(bytes);
        } finally {
            decoding.release();
        }
        long millis = (System.nanoTime() - started) / 1_000_000;
        return switch (outcome) {
            case BarcodeImageDecoder.Found found -> {
                logger.info("Mini App photo: barcode {} ({}) decoded in {} ms by variant {}", found.scan().text(),
                        found.scan().format(), millis, found.scan().variant());
                yield card(user, lookup.lookupGtin(user.id(), found.scan().gtin()));
            }
            case BarcodeImageDecoder.NoBarcode none -> {
                logger.info("Mini App photo: no barcode in a {}-byte image ({} ms)", bytes.length, millis);
                throw new MiniAppException(HttpStatus.UNPROCESSABLE_ENTITY, "no_barcode");
            }
            case BarcodeImageDecoder.Unreadable unreadable ->
                    throw new MiniAppException(HttpStatus.UNPROCESSABLE_ENTITY, "unreadable");
        };
    }

    private MiniAppDto.ProductCard card(InitDataValidator.WebAppUser user, BarcodeLookupService.Result result) {
        Locale locale = session.locale(user);
        String attribution = t.msg(MessageKey.FOOD_OFF_ATTRIBUTION, locale);
        return switch (result) {
            case BarcodeLookupService.FoundFood f -> MiniAppDto.ProductCard.of(f.gtin(), catalog.of(f.food()), attribution);
            case BarcodeLookupService.FoundUserProduct f ->
                    MiniAppDto.ProductCard.of(f.gtin(), catalog.of(f.food()), attribution);
            case BarcodeLookupService.FoundOff f ->
                    MiniAppDto.ProductCard.of(f.gtin(), ProductCatalog.of(f.product()), attribution);
            case BarcodeLookupService.NotFound n -> MiniAppDto.ProductCard.notFound(n.gtin());
        };
    }
}
