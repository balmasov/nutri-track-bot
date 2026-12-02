package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.miniapp.MiniAppButtons;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** {@code /settings}: language, time zone (common US zones or any IANA id), display unit, full/lite tracking. */
@Service
public class SettingsBotService {

    public static final String FEATURE = "set";
    public static final String LANGUAGE = "lang";
    public static final String ZONE = "tz";
    public static final String UNIT = "unit";
    public static final String MODE = "mode";
    public static final String OTHER_ZONE = "other";

    /** Common US time zones offered as buttons. */
    public enum UsZone {
        ET("America/New_York", MessageKey.TZ_EASTERN),
        CT("America/Chicago", MessageKey.TZ_CENTRAL),
        MT("America/Denver", MessageKey.TZ_MOUNTAIN),
        PT("America/Los_Angeles", MessageKey.TZ_PACIFIC),
        AK("America/Anchorage", MessageKey.TZ_ALASKA),
        HI("Pacific/Honolulu", MessageKey.TZ_HAWAII);

        private final ZoneId zone;
        private final MessageKey label;

        UsZone(String zone, MessageKey label) {
            this.zone = ZoneId.of(zone);
            this.label = label;
        }

        public ZoneId zone() {
            return zone;
        }

        public MessageKey label() {
            return label;
        }

        public String code() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<UsZone> fromCode(String code) {
            for (UsZone z : values()) {
                if (z.code().equals(code)) {
                    return Optional.of(z);
                }
            }
            return Optional.empty();
        }

        static Optional<UsZone> of(ZoneId zone) {
            for (UsZone z : values()) {
                if (z.zone.equals(zone)) {
                    return Optional.of(z);
                }
            }
            return Optional.empty();
        }
    }

    private final DiaryTexts t;
    private final MiniAppButtons miniApp;

    public SettingsBotService(DiaryTexts t, MiniAppButtons miniApp) {
        this.t = t;
        this.miniApp = miniApp;
    }

    public Screen settings(UserProfile profile, Locale locale) {
        String language = t.msg("ru".equals(locale.getLanguage()) ? MessageKey.LANG_RU : MessageKey.LANG_EN, locale);
        if (profile.lang() == null) {
            language = t.msg(MessageKey.SETTINGS_LANG_AUTO, locale, language);
        }
        String zone = profile.zone().getId() + UsZone.of(profile.zone()).map(z -> " (" + t.msg(z.label, locale) + ")").orElse("");
        String unit = t.msg(profile.displayUnit() == DisplayUnit.OZ ? MessageKey.UNITS_OZ : MessageKey.UNITS_G, locale);
        String text = t.msg(MessageKey.SETTINGS_TITLE, locale, language, zone, unit) + "\n"
                + t.msg(MessageKey.SETTINGS_TRACKING, locale,
                t.msg(profile.lite() ? MessageKey.SETTINGS_MODE_LITE : MessageKey.SETTINGS_MODE_FULL, locale));

        Screen.Rows rows = new Screen.Rows();
        rows.row(option(t.msg(MessageKey.LANG_EN, locale), "en".equals(profile.lang()), LANGUAGE, "en"),
                option(t.msg(MessageKey.LANG_RU, locale), "ru".equals(profile.lang()), LANGUAGE, "ru"));
        List<InlineKeyboardButton> zones = new ArrayList<>();
        for (UsZone z : UsZone.values()) {
            zones.add(option(t.msg(z.label, locale), z.zone.equals(profile.zone()), ZONE, z.code()));
            if (zones.size() == 3) {
                rows.row(zones);
                zones = new ArrayList<>();
            }
        }
        rows.row(option(t.msg(MessageKey.TZ_OTHER, locale), UsZone.of(profile.zone()).isEmpty(), ZONE, OTHER_ZONE));
        rows.row(option(t.msg(MessageKey.UNITS_G, locale), profile.displayUnit() == DisplayUnit.G, UNIT, "g"),
                option(t.msg(MessageKey.UNITS_OZ, locale), profile.displayUnit() == DisplayUnit.OZ, UNIT, "oz"));
        rows.row(option(t.msg(MessageKey.SETTINGS_MODE_FULL, locale), !profile.lite(), MODE, UserProfile.FULL),
                option(t.msg(MessageKey.SETTINGS_MODE_LITE, locale), profile.lite(), MODE, UserProfile.LITE));
        miniApp.inlineButton(locale).ifPresent(rows::row);
        return new Screen(text, rows.build());
    }

    private static InlineKeyboardButton option(String label, boolean selected, String action, String id) {
        return Screen.button(selected ? "• " + label : label, CallbackData.of(FEATURE, action, id));
    }
}
