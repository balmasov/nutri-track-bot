package com.nutritrack.bot.appapi;

import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.OffProduct;
import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.food.search.BarcodeLookupService;
import com.nutritrack.bot.food.search.FoodSearchService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What a barcode answer says about its source: which one answered, its licence, and the attribution. */
class AppFoodServiceTest {

    private final FoodSearchService search = mock(FoodSearchService.class);
    private final BarcodeLookupService barcodes = mock(BarcodeLookupService.class);
    private final AppFoodRepository repository = mock(AppFoodRepository.class);
    private final AppFoodService service = new AppFoodService(search, barcodes, repository);

    @Test
    void openFoodFactsAnswersFromTheDumpCarryTheOdblAttribution() {
        when(barcodes.lookup("0070000000031")).thenReturn(new BarcodeLookupService.FoundOff("70000000031", off("70000000031", "dump")));
        when(repository.offProduct("70000000031")).thenReturn(Optional.of(offRow("70000000031", "dump")));

        AppDto.BarcodeResponse response = service.barcode("0070000000031");

        assertThat(response.source()).isEqualTo("off_dump");
        assertThat(response.gtin()).isEqualTo("70000000031");
        assertThat(response.offProduct()).containsEntry("code", "70000000031");
        assertThat(response.food()).isNull();
        assertThat(response.licence()).isEqualTo("ODbL-1.0");
        assertThat(response.licenceUrl()).isEqualTo("https://opendatacommons.org/licenses/odbl/1-0/");
        assertThat(response.attribution()).contains("Open Food Facts").contains("ODbL");
    }

    @Test
    void openFoodFactsAnswersFromTheLiveLookupSayExactlyThat() {
        when(barcodes.lookup("5449000000996")).thenReturn(new BarcodeLookupService.FoundOff("5449000000996", off("5449000000996", "api")));
        when(repository.offProduct("5449000000996")).thenReturn(Optional.of(offRow("5449000000996", "api")));

        AppDto.BarcodeResponse response = service.barcode("5449000000996");

        assertThat(response.source()).isEqualTo("off_live");
        assertThat(response.licence()).isEqualTo("ODbL-1.0");
        assertThat(response.attribution()).contains("Open Food Facts");
    }

    @Test
    void fdcBrandedAnswersArePublicDomain() {
        FoodItem raisins = new FoodItem(42, FoodSource.FDC_BRANDED, "2519126", "California Golden Raisins", "SUN-MAID",
                PrepState.AS_SOLD, null, "g", Nutrients.EMPTY, 1008, 3, false);
        when(barcodes.lookup("041143051603")).thenReturn(new BarcodeLookupService.FoundFood("41143051603", raisins));
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 42L);
        row.put("source", "fdc_branded");
        when(repository.food(42)).thenReturn(Optional.of(row));
        when(repository.foods(List.of())).thenReturn(List.of());

        AppDto.BarcodeResponse response = service.barcode("041143051603");

        assertThat(response.source()).isEqualTo("fdc_branded");
        assertThat(response.food().food()).containsEntry("id", 42L);
        assertThat(response.offProduct()).isNull();
        assertThat(response.licence()).isEqualTo("CC0-1.0");
        assertThat(response.attribution()).contains("FoodData Central").doesNotContain("Open Food Facts");
    }

    @Test
    void notFoundSaysWhetherOpenFoodFactsWasAsked() {
        when(barcodes.lookup("012345678905")).thenReturn(
                new BarcodeLookupService.NotFound("12345678905", BarcodeLookupService.NotFound.Reason.NOT_KNOWN));
        when(barcodes.lookup("012345678912")).thenReturn(
                new BarcodeLookupService.NotFound("12345678912", BarcodeLookupService.NotFound.Reason.LIVE_UNAVAILABLE));

        AppApiException unknown = catchThrowableOfType(AppApiException.class, () -> service.barcode("012345678905"));
        assertThat(unknown.status()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unknown.body()).isEqualTo(new AppDto.Error("not_found", "not_in_any_source", "12345678905"));

        AppApiException unavailable = catchThrowableOfType(AppApiException.class, () -> service.barcode("012345678912"));
        assertThat(unavailable.status()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unavailable.body().reason()).isEqualTo("live_lookup_unavailable");
    }

    @Test
    void anythingThatIsNotABarcodeIsRefusedBeforeAnyLookup() {
        for (String bad : new String[]{"12ab", "123", "12345678901234567890", "", "0000000000000"}) {
            AppApiException refused = catchThrowableOfType(AppApiException.class, () -> service.barcode(bad));
            assertThat(refused.status()).as(bad).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(refused.body().error()).isEqualTo("bad_barcode");
        }
        verify(barcodes, never()).lookup(anyString());
    }

    private static OffProduct off(String code, String origin) {
        return new OffProduct(code, "Oat drink", "Example", new Nutrients(46.0, 1.0, 1.5, 6.7, null, null, null),
                null, null, "en:united-states", 1700000000L, origin, null);
    }

    private static Map<String, Object> offRow(String code, String origin) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("code", code);
        row.put("kcal_100g", 46.0);
        row.put("origin", origin);
        return row;
    }
}
