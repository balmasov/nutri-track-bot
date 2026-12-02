package com.nutritrack.bot.config;

import com.nutritrack.bot.repository.connectors.DatabaseConnector;
import com.nutritrack.bot.repository.model.mapper.impl.FoodMapper;
import com.nutritrack.bot.repository.model.mapper.impl.UserMapper;
import com.nutritrack.bot.repository.sql_service.ParamSetter;
import com.nutritrack.bot.repository.sql_service.SQLService;
import com.nutritrack.bot.repository.sql_service.impl.SQLServiceImpl;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * The hand-written SQL layer: one {@link SQLService} per entity, differing only in the row mapper.
 */
@Configuration(proxyBeanMethods = false)
public class PersistenceConfig {

    @Bean
    SQLService userSqlService(List<ParamSetter> setters, UserMapper mapper, DatabaseConnector dbConnector) {
        return new SQLServiceImpl(setters, mapper, dbConnector);
    }

    @Bean
    SQLService foodSqlService(List<ParamSetter> setters, FoodMapper mapper, DatabaseConnector dbConnector) {
        return new SQLServiceImpl(setters, mapper, dbConnector);
    }
}
