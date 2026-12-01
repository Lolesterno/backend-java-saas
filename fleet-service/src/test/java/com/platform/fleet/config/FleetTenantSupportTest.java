package com.platform.fleet.config;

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

class FleetTenantSupportTest {

    private static final String T1 = "11111111-2222-3333-4444-555555555555";
    private final TenantInterceptor interceptor = new TenantInterceptor();

    @Test
    void interceptor_rejectsInvalidTenantWith400() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Tenant-Id", "t1'; DROP TABLE vehicles; --");
        MockHttpServletResponse res = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(req, res, new Object())).isFalse();
        assertThat(res.getStatus()).isEqualTo(400);
        assertThat(TenantContext.getSchema()).isNull();
    }

    @Test
    void setTenantId_rejectsNonUuid() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TenantContext.setTenantId("t-1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(TenantContext.getTenantId()).isNull();
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void setTenantId_derivesSchema() {
        TenantContext.setTenantId("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

        assertThat(TenantContext.getTenantId()).isEqualTo("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        assertThat(TenantContext.getSchema()).isEqualTo("tenant_aaaaaaaa_bbbb_cccc_dddd_eeeeeeeeeeee");
    }

    @Test
    void interceptor_setsAndClearsContext() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("X-Tenant-Id", T1);

        assertThat(interceptor.preHandle(req, new MockHttpServletResponse(), new Object())).isTrue();
        assertThat(TenantContext.getTenantId()).isEqualTo(T1);

        interceptor.afterCompletion(req, new MockHttpServletResponse(), new Object(), null);
        assertThat(TenantContext.getTenantId()).isNull();
        assertThat(TenantContext.getSchema()).isNull();
    }

    @Test
    void interceptor_withoutHeader_leavesContextEmpty() {
        interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object());

        assertThat(TenantContext.getTenantId()).isNull();
    }

    @Test
    void dataSource_setsSearchPath() throws Exception {
        DataSource target = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(target.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);

        TenantContext.setTenantId(T1);
        new TenantAwareDataSource(target).getConnection();
        verify(statement).execute("SET search_path TO tenant_11111111_2222_3333_4444_555555555555, public");

        TenantContext.clear();
        new TenantAwareDataSource(target).getConnection();
        verify(statement).execute("SET search_path TO public");
    }

    @Test
    @DisplayName("BUG-FLE-03: getConnection(user, pass) usa las credenciales")
    void dataSource_withCredentials_passesThem() throws Exception {
        DataSource target = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(target.getConnection("u", "p")).thenReturn(connection);
        when(connection.createStatement()).thenReturn(mock(Statement.class));

        new TenantAwareDataSource(target).getConnection("u", "p");

        verify(target).getConnection("u", "p");
    }
}
