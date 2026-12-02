package com.nutritrack.bot.barcode.label;

/**
 * Extension point: send a product a user added from its label to Open Food Facts (so that other users,
 * and OFF, get it). Not implemented: the only bean is {@link Disabled}. A real implementation needs an
 * OFF account, the user's consent to publish (ODbL) and probably a photo of the label.
 */
public interface ProductContribution {

    /** A product as the user typed it, values per serving and per 100 g/ml. */
    record LabelProduct(String gtin, String name, double servingSize, String servingUnit, String servingText,
                        double kcalPerServing, double proteinPerServing, double fatPerServing, double carbsPerServing,
                        boolean userConfirmed) {
    }

    boolean enabled();

    void contribute(LabelProduct product);

    /** The default: nothing leaves the bot. */
    @org.springframework.stereotype.Component
    class Disabled implements ProductContribution {

        @Override
        public boolean enabled() {
            return false;
        }

        @Override
        public void contribute(LabelProduct product) {
            // intentionally empty: contributing to Open Food Facts is not implemented yet
        }
    }
}
