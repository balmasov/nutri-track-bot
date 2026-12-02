package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.SettingsBotService;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.Units;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.lite.LiteModeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** {@code GET /me} (profile, settings, texts) and {@code PUT /settings} (the same settings as {@code /settings} in the chat). */
@RestController
@RequestMapping(MiniAppWebConfig.API)
public class MiniAppMeController {

    private final UserProfileService profiles;
    private final LiteModeService lite;
    private final MiniAppTexts texts;
    private final DiaryTexts t;
    private final UserLane lane;
    private final Clock clock;

    public MiniAppMeController(UserProfileService profiles, LiteModeService lite, MiniAppTexts texts, DiaryTexts t,
                               UserLane lane, Clock clock) {
        this.profiles = profiles;
        this.lite = lite;
        this.texts = texts;
        this.t = t;
        this.lane = lane;
        this.clock = clock;
    }

    @GetMapping("/me")
    public MiniAppDto.Me me(InitDataValidator.WebAppUser user) {
        UserProfile profile = lane.call(user.id(), () -> profiles.getOrCreate(user.id()));
        return me(user, profile);
    }

    @PutMapping("/settings")
    public MiniAppDto.Me settings(InitDataValidator.WebAppUser user, @RequestBody MiniAppDto.Settings settings) {
        String lang = settings.lang();
        if (lang != null && !lang.equals("en") && !lang.equals("ru")) {
            throw MiniAppException.badRequest("bad_language");
        }
        ZoneId zone = null;
        if (settings.timeZone() != null) {
            try {
                zone = ZoneId.of(settings.timeZone());
            } catch (DateTimeException e) {
                throw MiniAppException.badRequest("bad_time_zone");
            }
        }
        String unit = settings.unit();
        if (unit != null && !unit.equals("g") && !unit.equals("oz")) {
            throw MiniAppException.badRequest("bad_unit");
        }
        String mode = settings.trackingMode();
        if (mode != null && !mode.equals(UserProfile.FULL) && !mode.equals(UserProfile.LITE)) {
            throw MiniAppException.badRequest("bad_tracking_mode");
        }
        ZoneId newZone = zone;
        UserProfile profile = lane.call(user.id(), () -> {
            UserProfile current = profiles.getOrCreate(user.id());
            if (lang != null) {
                profiles.setLanguage(user.id(), lang);
            }
            if (newZone != null && !newZone.equals(current.zone())) {
                profiles.setZone(user.id(), newZone); // reschedules reminders (ZoneChanged)
            }
            if (unit != null) {
                profiles.setDisplayUnit(user.id(), DisplayUnit.fromDb(unit));
            }
            if (mode != null && current.lite() != UserProfile.LITE.equals(mode)) {
                lite.setLite(user.id(), UserProfile.LITE.equals(mode));
            }
            return profiles.getOrCreate(user.id());
        });
        return me(user, profile);
    }

    private MiniAppDto.Me me(InitDataValidator.WebAppUser user, UserProfile profile) {
        Locale locale = MiniAppSession.locale(profile, user);
        List<MiniAppDto.Zone> zones = new ArrayList<>();
        for (SettingsBotService.UsZone z : SettingsBotService.UsZone.values()) {
            zones.add(new MiniAppDto.Zone(z.zone().getId(), t.msg(z.label(), locale)));
        }
        return new MiniAppDto.Me(user.id(), user.firstName(), locale.getLanguage(), profile.lang(),
                profile.zone().getId(), profile.displayUnit().dbValue(), profile.lite() ? UserProfile.LITE : UserProfile.FULL,
                profile.today(clock), Units.GRAMS_PER_OUNCE, zones, texts.all(locale));
    }
}
