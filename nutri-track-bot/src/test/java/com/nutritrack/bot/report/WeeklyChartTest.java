package com.nutritrack.bot.report;

import com.nutritrack.bot.diary.model.Meal;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WeeklyChartTest {

    @Test
    void rendersAPngHeadless() throws Exception {
        System.setProperty("java.awt.headless", "true");
        LocalDate to = LocalDate.of(2026, 12, 2);
        WeeklyReport report = WeeklyAggregator.aggregate(to, List.of(
                new WeeklyAggregator.EntryRow(to, Meal.LUNCH, "f1", "Oatmeal", 400.0, 20.0, 10.0, 55.0),
                new WeeklyAggregator.EntryRow(to.minusDays(2), Meal.DINNER, "d", "Quick add", 350.0, null, null, null)),
                null, List.of());
        byte[] png = WeeklyChart.png(report, new WeeklyChart.Labels("ккал по дням", "ккал", "Белки", "Жиры", "Углеводы",
                "Прочее", report.days().stream().map(d -> "Ср " + d.date().getDayOfMonth()).toList()));

        assertThat(GraphicsEnvironment.isHeadless()).isTrue();
        assertThat(png).isNotEmpty();
        assertThat(new byte[]{png[1], png[2], png[3]}).isEqualTo("PNG".getBytes());
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(image.getWidth()).isEqualTo(WeeklyChart.WIDTH);
        assertThat(image.getHeight()).isEqualTo(WeeklyChart.HEIGHT);
    }

    @Test
    void splitsKcalIntoMacrosAndOther() {
        WeeklyChart.Split split = WeeklyChart.split(new WeeklyReport.Day(LocalDate.EPOCH, 500, 20, 10, 50, 1));
        assertThat(split.protein()).isEqualTo(80);
        assertThat(split.fat()).isEqualTo(90);
        assertThat(split.carbs()).isEqualTo(200);
        assertThat(split.other()).isEqualTo(130);
        // macros above the logged kcal: no negative "other"
        assertThat(WeeklyChart.split(new WeeklyReport.Day(LocalDate.EPOCH, 100, 20, 10, 50, 1)).other()).isZero();
    }
}
