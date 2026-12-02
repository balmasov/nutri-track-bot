package com.nutritrack.bot.report;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.send.SendPhoto;
import org.telegram.telegrambots.meta.api.objects.InputFile;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The weekly food report (on demand with {@code /week}, or scheduled): text with averages, consistency, top
 * foods, top calorie sources and recipes cooked, then the daily kcal chart as a photo. Only what was eaten:
 * no targets, no comparisons, no weight.
 */
@Service
public class WeeklyReportService {

    private final ReportRepository repository;
    private final DiaryService diary;
    private final DiaryTexts t;
    private final CountCaloriesBot bot;

    public WeeklyReportService(ReportRepository repository, DiaryService diary, DiaryTexts t, CountCaloriesBot bot) {
        this.repository = repository;
        this.diary = diary;
        this.t = t;
        this.bot = bot;
    }

    /** The 7 local days ending today. */
    public WeeklyReport report(UserProfile profile) {
        return report(profile, profile.today(diary.clock()));
    }

    public WeeklyReport report(UserProfile profile, LocalDate to) {
        long userId = profile.userId();
        LocalDate from = to.minusDays(WeeklyAggregator.DAYS - 1);
        List<WeeklyReport.CookedRecipe> cooked = repository.recipesCooked(userId,
                from.atStartOfDay(profile.zone()).toInstant(), to.plusDays(1).atStartOfDay(profile.zone()).toInstant());
        return WeeklyAggregator.aggregate(to, repository.entries(userId, from, to),
                repository.mealsPerDay(userId, from, to), cooked);
    }

    /** Sends the report text and, if anything was logged, the chart. */
    public void send(UserProfile profile, Locale locale, long chatId) {
        WeeklyReport report = report(profile);
        SendMessage message = new SendMessage();
        message.setChatId(chatId);
        message.setText(text(report, locale));
        bot.execute(message);
        if (!report.empty()) {
            SendPhoto photo = new SendPhoto();
            photo.setChatId(chatId);
            photo.setPhoto(new InputFile(new ByteArrayInputStream(chart(report, locale)), "week.png"));
            photo.setCaption(t.msg(MessageKey.WEEK_CHART_CAPTION, locale));
            bot.execute(photo);
        }
    }

    public byte[] chart(WeeklyReport report, Locale locale) {
        List<String> days = report.days().stream()
                .map(d -> d.date().getDayOfWeek().getDisplayName(TextStyle.SHORT, locale) + " " + d.date().getDayOfMonth())
                .toList();
        return WeeklyChart.png(report, new WeeklyChart.Labels(t.msg(MessageKey.WEEK_CHART_TITLE, locale),
                t.msg(MessageKey.FOOD_KCAL, locale),
                t.msg(MessageKey.WEEK_CHART_PROTEIN, locale), t.msg(MessageKey.WEEK_CHART_FAT, locale),
                t.msg(MessageKey.WEEK_CHART_CARBS, locale), t.msg(MessageKey.WEEK_CHART_OTHER, locale), days));
    }

    public String text(WeeklyReport r, Locale locale) {
        DateTimeFormatter dates = DateTimeFormatter.ofPattern(t.msg(MessageKey.WEEK_DATE_PATTERN, locale), locale);
        StringBuilder text = new StringBuilder(t.msg(MessageKey.WEEK_TITLE, locale, dates.format(r.from()),
                dates.format(r.to())));
        if (r.empty()) {
            return text.append("\n\n").append(t.msg(MessageKey.WEEK_EMPTY, locale)).toString();
        }
        text.append("\n\n").append(t.msg(MessageKey.WEEK_DAYS, locale, r.daysLogged(), WeeklyAggregator.DAYS,
                r.daysWithTwoMeals()));
        WeeklyReport.Average a = r.average();
        text.append("\n").append(t.msg(MessageKey.WEEK_AVERAGE, locale,
                t.nutrients(a.kcal(), a.protein(), a.fat(), a.carbs(), locale)));
        if (r.incomplete()) {
            text.append("\n").append(t.msg(MessageKey.TODAY_INCOMPLETE, locale));
        }
        if (!r.mostLogged().isEmpty()) {
            text.append("\n\n").append(t.msg(MessageKey.WEEK_MOST_LOGGED, locale));
            int i = 1;
            for (WeeklyReport.Item item : r.mostLogged()) {
                text.append("\n").append(t.msg(MessageKey.WEEK_COUNT_LINE, locale, i++, name(item, locale), item.count()));
            }
        }
        if (!r.topCalories().isEmpty()) {
            text.append("\n\n").append(t.msg(MessageKey.WEEK_TOP_KCAL, locale));
            int i = 1;
            for (WeeklyReport.Item item : r.topCalories()) {
                long percent = r.totalKcal() > 0 ? Math.round(item.kcal() * 100 / r.totalKcal()) : 0;
                text.append("\n").append(t.msg(MessageKey.WEEK_KCAL_LINE, locale, i++, name(item, locale),
                        t.kcal(item.kcal(), locale), percent));
            }
        }
        if (!r.recipesCooked().isEmpty()) {
            String recipes = r.recipesCooked().stream()
                    .map(c -> c.times() > 1 ? c.name() + " (" + c.times() + "×)" : c.name())
                    .collect(Collectors.joining(", "));
            text.append("\n\n").append(t.msg(MessageKey.WEEK_RECIPES, locale, recipes));
        }
        return text.toString();
    }

    private String name(WeeklyReport.Item item, Locale locale) {
        String name = DiaryService.QUICK_ADD_DESCRIPTION.equals(item.name()) && item.key().startsWith("d")
                ? t.msg(MessageKey.QUICK_ADD, locale) : item.name();
        return DiaryTexts.shorten(name, 60);
    }
}
