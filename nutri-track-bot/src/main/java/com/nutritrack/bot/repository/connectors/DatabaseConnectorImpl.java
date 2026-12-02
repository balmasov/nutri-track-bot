package com.nutritrack.bot.repository.connectors;

import org.springframework.stereotype.Component;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Hands out connections from the pooled (HikariCP) {@link DataSource} configured by Spring Boot.
 * Callers must close the connection (try-with-resources), which returns it to the pool.
 */
@Component
public final class DatabaseConnectorImpl implements DatabaseConnector {

    private final DataSource dataSource;

    public DatabaseConnectorImpl(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }
}
