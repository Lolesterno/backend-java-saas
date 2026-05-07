package com.platform.auth.config;

import lombok.extern.slf4j.Slf4j;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

@Slf4j
public class TenantAwareDataSource extends org.springframework.jdbc.datasource.DelegatingDataSource{

    public TenantAwareDataSource(DataSource targetDataSource) {
        super(targetDataSource);
    }

    @Override
    public Connection getConnection() throws SQLException {
        Connection connection = super.getConnection();
        setSearchPath(connection);
        return connection;
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        Connection connection = super.getConnection(username, password);
        setSearchPath(connection);
        return  connection;
    }

    private void setSearchPath(Connection connection) throws SQLException {
        String schema = TenantContext.getSchema();
        log.info("TenantAwareDataSource - setting search_path to: {}", schema);
        try (Statement stmt = connection.createStatement()) {
            if (schema != null && !schema.isBlank()) {
                stmt.execute("SET search_path TO " + schema + ", public");
            } else {
                stmt.execute("SET search_path TO public");
            }
        }
    }
}
