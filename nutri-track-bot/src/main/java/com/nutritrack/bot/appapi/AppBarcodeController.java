package com.nutritrack.bot.appapi;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code /api/app/v1/barcodes/{gtin}}: the server's lookup order (FDC Branded → Open Food Facts table →
 * live Open Food Facts call). The app never talks to Open Food Facts itself.
 */
@RestController
@RequestMapping(AppApiWebConfig.API + "/barcodes")
public class AppBarcodeController {

    private final AppFoodService foods;

    public AppBarcodeController(AppFoodService foods) {
        this.foods = foods;
    }

    /** @param gtin 8, 12, 13 or 14 digits as scanned or typed (leading zeros do not matter) */
    @GetMapping("/{gtin}")
    public AppDto.BarcodeResponse barcode(@PathVariable("gtin") String gtin) {
        return foods.barcode(gtin);
    }
}
