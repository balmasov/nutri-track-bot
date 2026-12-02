package com.nutritrack.bot.report;

import com.nutritrack.bot.barcode.label.AtwaterCheck;
import org.knowm.xchart.BitmapEncoder;
import org.knowm.xchart.CategoryChart;
import org.knowm.xchart.CategoryChartBuilder;
import org.knowm.xchart.style.Styler;

import java.awt.Color;
import java.awt.Font;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * PNG bar chart of daily kcal, each bar stacked from protein, fat and carbs (general Atwater factors) and
 * "other" (logged kcal the macros do not explain: quick adds without macros, alcohol, fiber, rounding).
 * The bar height is the logged kcal of the day, or the macro kcal if that is higher. Rendered with XChart
 * on AWT in headless mode (needs fontconfig and a font, e.g. DejaVu, in the runtime image).
 */
public final class WeeklyChart {

    public static final int WIDTH = 800;
    public static final int HEIGHT = 450;

    private static final Color PROTEIN = new Color(0x2E, 0x86, 0xAB);
    private static final Color FAT = new Color(0xF2, 0xA5, 0x41);
    private static final Color CARBS = new Color(0x6A, 0xB0, 0x4C);
    private static final Color OTHER = new Color(0xB0, 0xB0, 0xB0);

    /** Chart labels in the user's language. */
    public record Labels(String title, String kcal, String protein, String fat, String carbs, String other,
                         List<String> days) {
    }

    private WeeklyChart() {
    }

    /** Daily kcal split: protein, fat, carbs, other (all ≥ 0). */
    public record Split(double protein, double fat, double carbs, double other) {
    }

    public static Split split(WeeklyReport.Day day) {
        double protein = day.protein() * AtwaterCheck.PROTEIN_KCAL_PER_G;
        double fat = day.fat() * AtwaterCheck.FAT_KCAL_PER_G;
        double carbs = day.carbs() * AtwaterCheck.CARBS_KCAL_PER_G;
        double other = Math.max(0, day.kcal() - protein - fat - carbs);
        return new Split(protein, fat, carbs, other);
    }

    public static byte[] png(WeeklyReport report, Labels labels) {
        CategoryChart chart = new CategoryChartBuilder().width(WIDTH).height(HEIGHT).title(labels.title())
                .yAxisTitle(labels.kcal()).build();
        Styler styler = chart.getStyler();
        chart.getStyler().setStacked(true);
        chart.getStyler().setOverlapped(false);
        styler.setChartBackgroundColor(Color.WHITE);
        styler.setSeriesColors(new Color[]{PROTEIN, FAT, CARBS, OTHER});
        styler.setLegendPosition(Styler.LegendPosition.OutsideS);
        styler.setLegendLayout(Styler.LegendLayout.Horizontal);
        styler.setDecimalPattern("#,##0");
        styler.setAntiAlias(true);
        chart.getStyler().setChartTitleFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
        chart.getStyler().setBaseFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));

        List<Double> protein = new ArrayList<>();
        List<Double> fat = new ArrayList<>();
        List<Double> carbs = new ArrayList<>();
        List<Double> other = new ArrayList<>();
        for (WeeklyReport.Day day : report.days()) {
            Split s = split(day);
            protein.add(round(s.protein()));
            fat.add(round(s.fat()));
            carbs.add(round(s.carbs()));
            other.add(round(s.other()));
        }
        chart.addSeries(labels.protein(), labels.days(), protein);
        chart.addSeries(labels.fat(), labels.days(), fat);
        chart.addSeries(labels.carbs(), labels.days(), carbs);
        chart.addSeries(labels.other(), labels.days(), other);
        try {
            return BitmapEncoder.getBitmapBytes(chart, BitmapEncoder.BitmapFormat.PNG);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static double round(double value) {
        return Math.round(value);
    }
}
