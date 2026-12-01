package com.platform.auth.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * TenantContext, TenantInterceptor y TenantAwareDataSource: la pieza que
 * implementa el aislamiento schema-per-tenant en auth-service.
 */
class TenantSupportTest {

    private final TenantInterceptor interceptor = new TenantInterceptor();

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void buildSchemaName_replacesDashesWithUnderscores() {
        assertThat(TenantContext.buildSchemaName("123e4567-e89b-12d3-a456-426614174000"))
                .isEqualTo("tenant_123e4567_e89b_12d3_a456_426614174000");
    }

    @Test
    void interceptor_setsTenantSchemaFromHeader() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Tenant-Id", "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

        boolean proceed = interceptor.preHandle(req, new MockHttpServletResponse(), new Object());

        assertThat(proceed).isTrue();
        assertThat(TenantContext.getSchema()).isEqualTo("tenant_aaaaaaaa_bbbb_cccc_dddd_eeeeeeeeeeee");
    }

    @Test
    void interceptor_withoutOrBlankHeader_usesPublicSchema() {
        interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object());
        assertThat(TenantContext.getSchema()).isEqualTo("public");

        MockHttpServletRequest blank = new MockHttpServletRequest();
        blank.addHeader("X-Tenant-Id", "  ");
        interceptor.preHandle(blank, new MockHttpServletResponse(), new Object());
        assertThat(TenantContext.getSchema()).isEqualTo("public");
    }

    @Test
    void interceptor_afterCompletion_clearsContext() {
        TenantContext.setSchema("tenant_x");

        interceptor.afterCompletion(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object(), null);

        assertThat(TenantContext.getSchema()).isNull();
    }

    @Test
    void dataSource_setsTenantSearchPath() throws Exception {
        DataSource target = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(target.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);
        TenantContext.setSchema("tenant_abc");

        Connection result = new TenantAwareDataSource(target).getConnection();

        assertThat(result).isSameAs(connection);
        verify(statement).execute("SET search_path TO tenant_abc, public");
        verify(statement).close();
    }

    @Test
    void dataSource_withoutTenant_usesPublic() throws Exception {
        DataSource target = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(target.getConnection("u", "p")).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);

        new TenantAwareDataSource(target).getConnection("u", "p");

        verify(statement).execute("SET search_path TO public");
    }

    @Test
    @DisplayName("BUG-SEC-01: un X-Tenant-Id que no es UUID se rechaza con 400 y no llega al SQL")
    void interceptor_rejectsNonUuidTenantId() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Tenant-Id", "x; DROP SCHEMA public CASCADE; --");
        MockHttpServletResponse res = new MockHttpServletResponse();

        boolean proceed = interceptor.preHandle(req, res, new Object());

        assertThat(proceed).isFalse();
        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(TenantContext.getSchema()).isNull();
    }

    @Test
    void buildSchemaName_rejectsInjection() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.buildSchemaName("a; DROP x"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
