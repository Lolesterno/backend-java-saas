package com.platform.tenant.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class TenantSchemaService {

    private final DataSource dataSource;

    public String getSchemaName(UUID tenantId) {
        return "tenant_" + tenantId.toString().replace("-", "_");
    }

    public void provisionSchema(UUID tenantId) {
        String schemaName = getSchemaName(tenantId);
        log.info("Provisioning schema: {}", schemaName);

        try {
            createSchema(schemaName);
            runMigrations(schemaName);
            log.info("Schema provisioned successfully: {}", schemaName);
        } catch (Exception e) {
            log.error("Failed to provision schema {}: {}", schemaName, e.getMessage());
            throw new RuntimeException("Schema provisioning failed", e);
        }
    }

    private void createSchema(String schemaName) throws Exception {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()
        ) {
            stmt.execute("CREATE SCHEMA IF NOT EXISTS " + schemaName);
        }
    }

    private void runMigrations(String schemaName) {
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .schemas(schemaName)
                .defaultSchema(schemaName)
                .locations("classpath:db/tenant-migration")
                .table("flyway_schema_history")
                .baselineOnMigrate(true)
                .load();
        flyway.migrate();
    }

    public boolean schemaExists(UUID tenantId) {
        String schemaName = getSchemaName(tenantId);

        try (Connection conn = dataSource.getConnection()) {
            var rs = conn.getMetaData().getSchemas(null, schemaName);
            return rs.next();
        } catch (Exception e) {
            return false;
        }
    }
}
