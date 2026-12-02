package com.nutritrack.bot.recipe.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.recipe.model.Cookware;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/** {@code /cookware}: the user's pots with their empty weight; add and delete. */
@Service
public class CookwareBotService {

    public static final String FEATURE = "ckw";
    public static final String LIST = "list";
    public static final String ADD = "add";
    public static final String DELETE = "del";

    private final RecipeService recipes;
    private final DiaryTexts t;

    public CookwareBotService(RecipeService recipes, DiaryTexts t) {
        this.recipes = recipes;
        this.t = t;
    }

    public Screen list(UserProfile profile, Locale locale, String intro) {
        List<Cookware> cookware = recipes.cookware(profile.userId());
        StringBuilder text = new StringBuilder();
        if (intro != null) {
            text.append(intro).append("\n\n");
        }
        text.append(t.msg(cookware.isEmpty() ? MessageKey.COOKWARE_EMPTY : MessageKey.COOKWARE_TITLE, locale));
        Screen.Rows rows = new Screen.Rows();
        for (Cookware c : cookware) {
            String label = c.name() + " — " + t.amount(c.tareGrams(), profile.displayUnit(), locale);
            text.append("\n• ").append(label);
            rows.row(Screen.button("🗑 " + DiaryTexts.shorten(label, DiaryTexts.BUTTON_NAME_MAX),
                    CallbackData.of(FEATURE, DELETE, c.id())));
        }
        rows.row(Screen.button(t.msg(MessageKey.COOKWARE_BUTTON_ADD, locale), CallbackData.of(FEATURE, ADD)),
                Screen.button(t.msg(MessageKey.RECIPE_BUTTON_RECIPES, locale),
                        CallbackData.of(RecipeBotService.FEATURE, RecipeBotService.LIST)));
        return new Screen(text.toString(), rows.build());
    }
}
