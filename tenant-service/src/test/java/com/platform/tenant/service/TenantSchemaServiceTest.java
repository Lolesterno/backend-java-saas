package com.platform.tenant.service;

import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class TenantSchemaServiceTest {

    private static final UUID TENANT = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
    private static final String SCHEMA = "tenant_123e4567_e89b_12d3_a456_426614174000";

    @Test
    void getSchemaName_followsNamingConvention() {
        assertThat(new TenantSchemaService(mock(DataSource.class)).getSchemaName(TENANT)).isEqualTo(SCHEMA);
    }

    @Test
    void provisionSchema_createsSchemaBeforeMigrating() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        // 1ª conexión: CREATE SCHEMA. Las siguientes (Flyway) fallan para cortar la migración.
        when(dataSource.getConnection())
                .thenReturn(connection)
                .thenThrow(new SQLException("no db in unit tests"));
        when(connection.createStatement()).thenReturn(statement);

        assertThatThrownBy(() -> new TenantSchemaService(dataSource).provisionSchema(TENANT))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Schema provisioning failed");

        verify(statement).execute("CREATE SCHEMA IF NOT EXISTS " + SCHEMA);
    }

    @Test
    void provisionSchema_wrapsConnectionErrors() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("down"));

        assertThatThrownBy(() -> new TenantSchemaService(dataSource).provisionSchema(TENANT))
                .isInstanceOf(RuntimeException.class)
                .hasRootCauseInstanceOf(SQLException.class);
    }

    @Test
    void schemaExists_trueWhenMetadataReturnsRow() throws Exception {
        assertThat(new TenantSchemaService(dataSourceWithSchemaRow(true)).schemaExists(TENANT)).isTrue();
    }

    @Test
    void schemaExists_falseWhenNoRow() throws Exception {
        assertThat(new TenantSchemaService(dataSourceWithSchemaRow(false)).schemaExists(TENANT)).isFalse();
    }

    @Test
    void schemaExists_falseOnError() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("down"));

        assertThat(new TenantSchemaService(dataSource).schemaExists(TENANT)).isFalse();
    }

    private DataSource dataSourceWithSchemaRow(boolean exists) throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResultSet rs = mock(ResultSet.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getSchemas(null, SCHEMA)).thenReturn(rs);
        when(rs.next()).thenReturn(exists);
        return dataSource;
    }
}
