package com.nutritrack.bot.repository.sql_service.impl;

import com.nutritrack.bot.repository.connectors.DatabaseConnector;
import com.nutritrack.bot.repository.model.mapper.ResultSetMapper;
import com.nutritrack.bot.repository.sql_service.ParamSetter;
import com.nutritrack.bot.repository.sql_service.SQLService;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collections;
import java.util.List;

/**
 * Every Connection, PreparedStatement and ResultSet is opened in try-with-resources, so pooled
 * connections are always returned to the pool, including when binding parameters fails.
 */
public class SQLServiceImpl implements SQLService {

    private final List<ParamSetter> setters;

    private final ResultSetMapper<?> mapper;

    private final DatabaseConnector dbConnector;

    public SQLServiceImpl(List<ParamSetter> setters,
                          ResultSetMapper<?> mapper,
                          DatabaseConnector dbConnector) {
        this.setters = setters;
        this.mapper = mapper;
        this.dbConnector = dbConnector;
    }

    @Override
    public List<?> select(String query, List<?> args) {
        try (Connection connection = dbConnector.getConnection();
             PreparedStatement stmt = connection.prepareStatement(query)) {

            setParams(stmt, args);

            try (ResultSet resultSet = stmt.executeQuery()) {
                return mapper.map(resultSet);
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed while trying to execute query. Exception: \n" + e, e);
        }
    }

    @Override
    public List<?> select(String query, Object param) {
        return select(query, Collections.singletonList(param));
    }

    @Override
    public void execute(String query, List<?> args) {
        try (Connection connection = dbConnector.getConnection();
             PreparedStatement stmt = connection.prepareStatement(query)) {

            setParams(stmt, args);
            stmt.executeUpdate();

        } catch (Exception e) {
            throw new RuntimeException("Failed while trying to execute query. Exception: \n" + e, e);
        }
    }

    private void setParams(PreparedStatement stmt, List<?> args) throws SQLException {
        int index = 1;
        for (Object param : args) {
            for (ParamSetter setter : setters) {
                if (setter.handles(param)) {
                    setter.setParam(stmt, index, param);
                    break;
                }
            }
            index++;
        }
    }
}
