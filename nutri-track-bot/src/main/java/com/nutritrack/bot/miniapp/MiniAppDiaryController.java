package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.model.DiaryEntry;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.Totals;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.food.product.Product;
import com.nutritrack.bot.food.product.ProductCatalog;
import com.nutritrack.bot.food.product.ProductRef;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

/**
 * Diary calendar: month totals, one day's entries, logging a scanned product and deleting an entry. Days are the
 * user's local days (time zone of the profile). Logging uses {@link DiaryService} (nutrient snapshot as in the chat).
 */
@RestController
@RequestMapping(MiniAppWebConfig.API + "/diary")
public class MiniAppDiaryController {

    /** Grams or servings accepted from the Mini App (same order of magnitude as the chat parser allows). */
    static final double MAX_GRAMS = 10_000;
    static final double MAX_SERVINGS = 100;

    private final DiaryService diary;
    private final ProductCatalog catalog;
    private final MiniAppSession session;
    private final DiaryTexts t;
    private final UserLane lane;
    private final Clock clock;

    public MiniAppDiaryController(DiaryService diary, ProductCatalog catalog, MiniAppSession session, DiaryTexts t,
                                  UserLane lane, Clock clock) {
        this.diary = diary;
        this.catalog = catalog;
        this.session = session;
        this.t = t;
        this.lane = lane;
        this.clock = clock;
    }

    /** @param month {@code YYYY-MM}; default: the user's current month */
    @GetMapping("/month")
    public MiniAppDto.Month month(InitDataValidator.WebAppUser user, @RequestParam(required = false) String month) {
        UserProfile profile = session.profile(user);
        LocalDate today = profile.today(clock);
        YearMonth ym;
        try {
            ym = month == null ? YearMonth.from(today) : YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            throw MiniAppException.badRequest("bad_month");
        }
        List<MiniAppDto.DayTotal> days = diary.dayTotals(user.id(), ym.atDay(1), ym.atEndOfMonth()).stream()
                .map(MiniAppDto.DayTotal::of).toList();
        return new MiniAppDto.Month(ym.toString(), today, days);
    }

    /** @param date {@code YYYY-MM-DD}; default: the user's today */
    @GetMapping("/day")
    public MiniAppDto.Day day(InitDataValidator.WebAppUser user, @RequestParam(required = false) String date) {
        UserProfile profile = session.profile(user);
        LocalDate day;
        try {
            day = date == null ? profile.today(clock) : LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw MiniAppException.badRequest("bad_date");
        }
        return day(user.id(), day, MiniAppSession.locale(profile, user));
    }

    /** Logs a product (food id or {@code o<barcode>}) for today, in grams or label servings. */
    @PostMapping("/entries")
    @ResponseStatus(HttpStatus.CREATED)
    public MiniAppDto.Logged log(InitDataValidator.WebAppUser user, @RequestBody MiniAppDto.LogRequest request) {
        ProductRef ref = ProductRef.decode(request.ref()).orElseThrow(() -> MiniAppException.badRequest("bad_product"));
        Product product = catalog.find(ref).orElseThrow(MiniAppException::notFound);
        Double servings = request.servings();
        Double grams = request.grams();
        if (servings != null) {
            if (!(servings > 0 && servings <= MAX_SERVINGS) || product.serving() == null) {
                throw MiniAppException.badRequest("bad_amount");
            }
            grams = null;
        } else if (grams == null || !(grams > 0 && grams <= MAX_GRAMS)) {
            throw MiniAppException.badRequest("bad_amount");
        }
        Meal meal = null;
        if (request.meal() != null) {
            try {
                meal = Meal.fromDb(request.meal());
            } catch (IllegalArgumentException e) {
                throw MiniAppException.badRequest("bad_meal");
            }
        }
        Double g = grams;
        Meal chosen = meal;
        DiaryService.Logged logged = lane.call(user.id(), () -> diary.logProduct(user.id(), product, g, servings,
                chosen == null ? diary.defaultMeal(user.id()) : chosen));
        Locale locale = session.locale(user);
        return new MiniAppDto.Logged(logged.date(), logged.entries().stream().map(e -> entry(e, locale)).toList());
    }

    @DeleteMapping("/entries/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(InitDataValidator.WebAppUser user, @PathVariable long id) {
        lane.call(user.id(), () -> diary.delete(user.id(), id)).orElseThrow(MiniAppException::notFound);
    }

    private MiniAppDto.Day day(long userId, LocalDate date, Locale locale) {
        List<DiaryEntry> entries = diary.day(userId, date);
        return new MiniAppDto.Day(date, MiniAppDto.DayTotals.of(Totals.of(entries)),
                entries.stream().map(e -> entry(e, locale)).toList());
    }

    private MiniAppDto.Entry entry(DiaryEntry e, Locale locale) {
        return MiniAppDto.Entry.of(e, t.description(e, locale));
    }
}
