package com.nutritrack.bot.food.product;

import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.model.BrandedServing;
import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.OffProduct;
import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.food.model.Gtin;
import com.nutritrack.bot.food.off.OffProductRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Resolves a {@link ProductRef} to a {@link Product}: foods of the {@code food} table with their label
 * serving and package size ({@code branded_serving}), or Open Food Facts products read from
 * {@code off_product} (kept apart from the FDC tables, ODbL).
 */
@Service
public class ProductCatalog {

    private final FoodRepository foods;
    private final OffProductRepository offProducts;

    public ProductCatalog(FoodRepository foods, OffProductRepository offProducts) {
        this.foods = foods;
        this.offProducts = offProducts;
    }

    public Optional<Product> find(ProductRef ref) {
        return switch (ref) {
            case ProductRef.Food food -> foods.findById(food.foodId()).map(this::of);
            case ProductRef.Off off -> offProducts.find(off.code()).map(ProductCatalog::of);
        };
    }

    public Product of(FoodItem food) {
        Optional<BrandedServing> branded = foods.brandedServing(food.id());
        Product.LabelServing serving = branded.flatMap(ProductCatalog::labelServing).orElse(null);
        Double packageSize = branded.map(BrandedServing::packageSize).orElse(null);
        return new Product(ProductRef.food(food.id()), food.name(), food.brand(), food.source(), food.confidence(),
                food.state(), food.basisUnit(), food.per100(), serving, packageSize);
    }

    public static Product of(OffProduct off) {
        Product.LabelServing serving = off.servingQuantity() != null && off.servingQuantity() > 0
                ? new Product.LabelServing(off.servingQuantity(), "g", off.servingSize(),
                off.per100().forGrams(off.servingQuantity()))
                : null;
        String name = off.productName() == null ? Gtin.toEan13(off.code()) : off.productName();
        return new Product(ProductRef.off(off.code()), name, off.brands(), FoodSource.OFF, FoodSource.OFF.confidence(),
                PrepState.AS_SOLD, "g", off.per100(), serving, off.packageQuantity());
    }

    /** A label serving usable for "1 serving": a size in g/ml and a stored calorie value. */
    private static Optional<Product.LabelServing> labelServing(BrandedServing s) {
        if (s.servingSize() == null || s.servingSize() <= 0 || s.perServing().kcal() == null
                || !("g".equals(s.servingUnit()) || "ml".equals(s.servingUnit()))) {
            return Optional.empty();
        }
        String description = s.householdText() == null || s.householdText().equalsIgnoreCase("amount per serving")
                ? null : s.householdText();
        return Optional.of(new Product.LabelServing(s.servingSize(), s.servingUnit(), description, s.perServing()));
    }
}
