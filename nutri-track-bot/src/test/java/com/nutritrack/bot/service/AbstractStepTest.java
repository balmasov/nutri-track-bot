package com.nutritrack.bot.service;

import com.nutritrack.bot.core.UpdateProcessor;
import com.nutritrack.bot.repository.SqlQueries;
import com.nutritrack.bot.repository.SqlQuery;
import com.nutritrack.bot.repository.connectors.DatabaseConnector;
import com.nutritrack.bot.repository.model.Food;
import com.nutritrack.bot.repository.model.FoodState;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.repository.sql_service.SQLService;
import com.nutritrack.bot.support.CapturingTelegramBot;
import com.nutritrack.bot.support.TestTelegramConfig;
import com.nutritrack.bot.support.TestUpdates;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Runs updates through {@link UpdateProcessor} with the database layer ({@link SQLService}) mocked
 * and a fake Telegram sender, then asserts on the replies and on the SQL writes. There is no
 * DataSource, so the JDBC beans the food database uses are mocks too (unused by these flows).
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "bot.mode=none",
                "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration"
        })
@Import(TestTelegramConfig.class)
@MockitoBean(types = {JdbcTemplate.class, NamedParameterJdbcTemplate.class, TransactionTemplate.class})
public abstract class AbstractStepTest {

    protected static final BigInteger USER_ID = BigInteger.valueOf(TestUpdates.USER_ID);
    protected static final String FOOD_NAME = "rice";
    protected static final long FOOD_ID = 1L;

    @MockitoBean(name = "userSqlService")
    protected SQLService userSql;
    @MockitoBean(name = "foodSqlService")
    protected SQLService foodSql;
    @MockitoBean
    protected DatabaseConnector databaseConnector;

    @Autowired
    protected UpdateProcessor processor;
    @Autowired
    protected CapturingTelegramBot bot;
    @Autowired
    protected SqlQueries sqlQueries;

    @BeforeEach
    void clearCapturedMessages() {
        bot.clear();
    }

    protected SendMessage send(Update update) {
        int before = bot.sent().size();
        processor.process(update);
        List<SendMessage> sent = bot.sent();
        if (sent.size() != before + 1) {
            throw new AssertionError("Expected exactly one reply, got " + (sent.size() - before) + ": " + sent);
        }
        return sent.get(sent.size() - 1);
    }

    protected String sql(SqlQuery query) {
        return sqlQueries.get(query);
    }

    protected void givenUserStep(UserStep step) {
        when(userSql.select(sql(SqlQuery.GET_USER), List.of(USER_ID))).thenAnswer(inv -> List.of(user(step)));
    }

    protected void givenFoods(SqlQuery query, Food... foods) {
        when(foodSql.select(eq(sql(query)), any(Object.class))).thenAnswer(inv -> Arrays.asList(foods));
    }

    protected void verifyUserStepSaved(UserStep step) {
        verify(userSql).execute(sql(SqlQuery.UPDATE_USER), Arrays.asList(TestUpdates.USER_NAME, step, USER_ID));
    }

    protected User user(UserStep step) {
        return new User.Builder()
                .id(USER_ID)
                .userName(TestUpdates.USER_NAME)
                .step(step)
                .build();
    }

    protected Food food(FoodState state, Double rawWeight, Double cookedWeight) {
        return new Food.Builder()
                .id(FOOD_ID)
                .name(FOOD_NAME)
                .state(state)
                .userId(USER_ID)
                .rawWeight(rawWeight)
                .cookedWeight(cookedWeight)
                .build();
    }
}
