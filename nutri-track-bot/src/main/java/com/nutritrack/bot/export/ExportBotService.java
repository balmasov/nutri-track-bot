package com.nutritrack.bot.export;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.methods.send.SendDocument;
import org.telegram.telegrambots.meta.api.objects.InputFile;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Locale;

/**
 * {@code /export} screens (callback feature {@code exp}): period → format → the files. Callback data:
 * {@code exp:menu}, {@code exp:period:<30d|year|all>}, {@code exp:<csv|xlsx>:<period>}.
 */
@Service
public class ExportBotService {

    public static final String FEATURE = "exp";
    public static final String MENU = "menu";
    public static final String PERIOD = "period";

    private final ExportService exports;
    private final DiaryTexts t;
    private final CountCaloriesBot bot;
    private final Clock clock;

    public ExportBotService(ExportService exports, DiaryTexts t, CountCaloriesBot bot, Clock clock) {
        this.exports = exports;
        this.t = t;
        this.bot = bot;
        this.clock = clock;
    }

    /** Step 1: what to export and the period. */
    public Screen periods(Locale locale) {
        return new Screen(t.msg(MessageKey.EXPORT_INTRO, locale), new Screen.Rows()
                .row(Screen.button(t.msg(MessageKey.EXPORT_PERIOD_30D, locale),
                        CallbackData.of(FEATURE, PERIOD, ExportPeriod.LAST_30_DAYS.code())))
                .row(Screen.button(t.msg(MessageKey.EXPORT_PERIOD_YEAR, locale),
                                CallbackData.of(FEATURE, PERIOD, ExportPeriod.THIS_YEAR.code())),
                        Screen.button(t.msg(MessageKey.EXPORT_PERIOD_ALL, locale),
                                CallbackData.of(FEATURE, PERIOD, ExportPeriod.ALL.code())))
                .build());
    }

    /** Step 2: the format. */
    public Screen formats(ExportPeriod period, Locale locale) {
        return new Screen(t.msg(MessageKey.EXPORT_CHOOSE_FORMAT, locale, exports.periodName(period, locale)),
                new Screen.Rows()
                        .row(Screen.button(t.msg(MessageKey.EXPORT_FORMAT_XLSX, locale),
                                        CallbackData.of(FEATURE, ExportFormat.XLSX.code(), period.code())),
                                Screen.button(t.msg(MessageKey.EXPORT_FORMAT_CSV, locale),
                                        CallbackData.of(FEATURE, ExportFormat.CSV.code(), period.code())))
                        .row(Screen.button(t.msg(MessageKey.BUTTON_BACK, locale), CallbackData.of(FEATURE, MENU)))
                        .build());
    }

    public Screen preparing(ExportPeriod period, ExportFormat format, Locale locale) {
        return Screen.text(t.msg(MessageKey.EXPORT_PREPARING, locale, exports.periodName(period, locale),
                formatName(format, locale)));
    }

    /**
     * Builds the export and sends its files as documents ({@code sendDocument}); returns the final screen
     * (sent / nothing to export). Temporary files are deleted afterwards.
     */
    public Screen exportAndSend(UserProfile profile, ExportPeriod period, ExportFormat format, Locale locale,
                                long chatId) {
        ExportService.Export export = exports.export(profile, period, format, locale);
        if (export.empty()) {
            return Screen.text(t.msg(MessageKey.EXPORT_EMPTY, locale, exports.periodName(period, locale)));
        }
        try {
            List<Path> files = export.files();
            String periodText = exports.periodText(period, export.from(), export.to(), locale);
            for (int i = 0; i < files.size(); i++) {
                SendDocument document = new SendDocument();
                document.setChatId(chatId);
                document.setDocument(new InputFile(files.get(i).toFile(), fileName(profile, period, format, i + 1,
                        files.size())));
                StringBuilder caption = new StringBuilder(t.msg(MessageKey.EXPORT_CAPTION, locale, periodText,
                        export.diaryEntries(), export.recipes(), export.products()));
                if (files.size() > 1) {
                    caption.append("\n").append(t.msg(MessageKey.EXPORT_CAPTION_PART, locale, i + 1, files.size()));
                }
                if (export.containsOff()) {
                    caption.append("\n").append(t.msg(MessageKey.EXPORT_CAPTION_OFF, locale));
                }
                document.setCaption(caption.toString());
                bot.execute(document);
            }
            return Screen.text(t.msg(MessageKey.EXPORT_DONE, locale, periodText, formatName(format, locale),
                    files.size()));
        } finally {
            ExportService.delete(export);
        }
    }

    /** {@code nutritrack-export-30d-2026-12-02.xlsx}, {@code …-part2of3.zip}. */
    String fileName(UserProfile profile, ExportPeriod period, ExportFormat format, int part, int parts) {
        String name = "nutritrack-export-" + period.code() + "-" + profile.today(clock);
        if (parts > 1) {
            name += "-part" + part + "of" + parts;
        }
        return name + "." + format.extension();
    }

    private String formatName(ExportFormat format, Locale locale) {
        return t.msg(format == ExportFormat.CSV ? MessageKey.EXPORT_FORMAT_CSV : MessageKey.EXPORT_FORMAT_XLSX, locale);
    }
}
