package com.nutritrack.bot.barcode.label;

import com.nutritrack.bot.barcode.BarcodePending;
import com.nutritrack.bot.barcode.BarcodeRepository;
import com.nutritrack.bot.food.model.Nutrients;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;

/**
 * "Add it from the label": collects name, serving and the four label values in {@code barcode_pending},
 * checks them with {@link AtwaterCheck} and saves a {@code food(source = user, confidence = 1)} with its
 * label serving and a barcode link visible to this user only ({@code food_barcode_user}).
 */
@Service
public class UserProductService {

    private final BarcodeRepository repository;
    private final ProductContribution contribution;
    private final TransactionTemplate tx;

    public UserProductService(BarcodeRepository repository, ProductContribution contribution, TransactionTemplate tx) {
        this.repository = repository;
        this.contribution = contribution;
        this.tx = tx;
    }

    public sealed interface Outcome {
    }

    public record Saved(long foodId, String gtin) implements Outcome {
    }

    /** The values failed the Atwater check: ask the user to double-check (or save anyway). */
    public record NeedsCheck(AtwaterCheck.Result check, LabelInput.Values values) implements Outcome {
    }

    /** The dialog context is gone (e.g. /cancel in between). */
    public record Expired() implements Outcome {
    }

    /** Stores typed values and saves the product if they pass the Atwater check. */
    public Outcome submit(long userId, LabelInput.Values values) {
        repository.setValues(userId, values.kcal(), values.protein(), values.fat(), values.carbs());
        AtwaterCheck.Result check = AtwaterCheck.check(values.kcal(), values.protein(), values.fat(), values.carbs());
        if (!check.passed()) {
            return repository.pending(userId).filter(p -> p.gtin() != null)
                    .<Outcome>map(p -> new NeedsCheck(check, values)).orElseGet(Expired::new);
        }
        return save(userId, false);
    }

    /** "Save as typed" after a failed check: saved with the user-confirmed flag. */
    public Outcome saveAnyway(long userId) {
        return save(userId, true);
    }

    private Outcome save(long userId, boolean userConfirmed) {
        Optional<BarcodePending> found = repository.pending(userId)
                .filter(p -> p.gtin() != null && p.name() != null && p.servingSize() != null && p.hasValues());
        if (found.isEmpty()) {
            return new Expired();
        }
        BarcodePending p = found.get();
        Nutrients typed = new Nutrients(p.kcal(), p.protein(), p.fat(), p.carbs(), null, null, null);
        Nutrients perServing = p.basis() == BarcodePending.Basis.PER_100 ? typed.forGrams(p.servingSize()) : typed;
        Nutrients per100 = p.basis() == BarcodePending.Basis.PER_100 ? typed : typed.scale(100.0 / p.servingSize());
        Long foodId = tx.execute(status -> {
            long id = repository.insertUserProduct(userId, p.gtin(), p.name(), p.servingSize(), p.servingUnit(),
                    p.servingText(), round(per100, 10_000), round(perServing, 100), userConfirmed);
            repository.clear(userId);
            return id;
        });
        if (contribution.enabled()) {
            contribution.contribute(new ProductContribution.LabelProduct(p.gtin(), p.name(), p.servingSize(),
                    p.servingUnit(), p.servingText(), perServing.kcal(), perServing.protein(), perServing.fat(),
                    perServing.carbs(), userConfirmed));
        }
        return new Saved(foodId == null ? 0 : foodId, p.gtin());
    }

    /** Per-serving values to 0.01 (as typed); derived per-100 values to 0.0001 (no double rounding on display). */
    private static Nutrients round(Nutrients n, double scale) {
        return new Nutrients(round(n.kcal(), scale), round(n.protein(), scale), round(n.fat(), scale),
                round(n.carbs(), scale), null, null, null);
    }

    private static Double round(Double value, double scale) {
        return value == null ? null : Math.round(value * scale) / scale;
    }
}
