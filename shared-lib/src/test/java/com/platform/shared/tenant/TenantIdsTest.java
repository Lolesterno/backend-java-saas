package com.platform.shared.tenant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantIdsTest {

    @Test
    void canonicalUuid_isValid() {
        assertThat(TenantIds.isValid("123e4567-e89b-12d3-a456-426614174000")).isTrue();
        assertThat(TenantIds.isValid("123E4567-E89B-12D3-A456-426614174000")).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "x; DROP SCHEMA public CASCADE; --",
            "123e4567-e89b-12d3-a456-426614174000; DROP TABLE users",
            "123e4567-e89b-12d3-a456-42661417400",   // corto
            "1-1-1-1-1",                             // aceptado por UUID.fromString, no canónico
            "tenant_123", " 123e4567-e89b-12d3-a456-426614174000"})
    void anythingElse_isInvalid(String value) {
        assertThat(TenantIds.isValid(value)).isFalse();
        assertThatThrownBy(() -> TenantIds.requireValid(value)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void schemaName_isLowercaseWithUnderscores() {
        assertThat(TenantIds.schemaName("123E4567-E89B-12D3-A456-426614174000"))
                .isEqualTo("tenant_123e4567_e89b_12d3_a456_426614174000");
    }

    @Test
    void schemaName_rejectsInjection() {
        assertThatThrownBy(() -> TenantIds.schemaName("abc, public; DROP SCHEMA x"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
