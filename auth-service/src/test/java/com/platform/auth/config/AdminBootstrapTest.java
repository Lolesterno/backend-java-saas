package com.platform.auth.config;

import com.platform.auth.domain.AdminUser;
import com.platform.auth.repository.AdminUserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdminBootstrapTest {

    private static final String PASSWORD = "a-long-enough-password";

    @Mock AdminUserRepository repository;

    /** bcrypt real con coste bajo para que el test sea rápido. */
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);

    private AdminBootstrap bootstrap(String email, String password, String name) {
        return new AdminBootstrap(repository, encoder, email, password, name);
    }

    private AdminUser savedAdmin() {
        ArgumentCaptor<AdminUser> captor = ArgumentCaptor.forClass(AdminUser.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("Sin super admin activo, crea uno con la contraseña de ADMIN_PASSWORD hasheada")
    void createsSuperAdminWhenNoneExists() {
        when(repository.existsByRoleAndActiveTrue("SUPER_ADMIN")).thenReturn(false);
        when(repository.findByEmailIgnoreCase("ops@acme.com")).thenReturn(Optional.empty());

        bootstrap("  Ops@Acme.com ", PASSWORD, "Ops").run(null);

        AdminUser admin = savedAdmin();
        assertThat(admin.getEmail()).isEqualTo("ops@acme.com");
        assertThat(admin.getName()).isEqualTo("Ops");
        assertThat(admin.getRole()).isEqualTo("SUPER_ADMIN");
        assertThat(admin.isActive()).isTrue();
        assertThat(admin.getPassword()).isNotEqualTo(PASSWORD).startsWith("$2a$");
        assertThat(encoder.matches(PASSWORD, admin.getPassword())).isTrue();
    }

    @Test
    @DisplayName("Reactiva y promociona un admin existente con ese email (p. ej. la semilla desactivada por V6)")
    void reactivatesExistingAdminWithSameEmail() {
        AdminUser seed = AdminUser.builder().email("admin@platform.com").name("Super Admin")
                .password("$2a$12$unusable").role("ADMIN").active(false).build();
        when(repository.existsByRoleAndActiveTrue("SUPER_ADMIN")).thenReturn(false);
        when(repository.findByEmailIgnoreCase("admin@platform.com")).thenReturn(Optional.of(seed));

        bootstrap("admin@platform.com", PASSWORD, "Super Admin").run(null);

        AdminUser admin = savedAdmin();
        assertThat(admin).isSameAs(seed);
        assertThat(admin.isActive()).isTrue();
        assertThat(admin.getRole()).isEqualTo("SUPER_ADMIN");
        assertThat(encoder.matches(PASSWORD, admin.getPassword())).isTrue();
    }

    @Test
    @DisplayName("Si ya hay un super admin activo no toca nada, aunque las variables estén definidas")
    void doesNothingWhenSuperAdminExists() {
        when(repository.existsByRoleAndActiveTrue("SUPER_ADMIN")).thenReturn(true);

        bootstrap("ops@acme.com", PASSWORD, "Ops").run(null);

        verify(repository, never()).save(any());
        verify(repository, never()).findByEmailIgnoreCase(any());
    }

    @Test
    void withoutVariables_onlyWarns() {
        when(repository.existsByRoleAndActiveTrue("SUPER_ADMIN")).thenReturn(false);

        bootstrap("", "", "").run(null);
        bootstrap(null, null, null).run(null);
        bootstrap("ops@acme.com", "", null).run(null);

        verify(repository, never()).save(any());
    }

    @Test
    void shortPassword_failsStartup() {
        when(repository.existsByRoleAndActiveTrue("SUPER_ADMIN")).thenReturn(false);

        assertThatThrownBy(() -> bootstrap("ops@acme.com", "short", "Ops").run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 12");
        verify(repository, never()).save(any());
    }

    @Test
    void invalidEmail_failsStartup() {
        when(repository.existsByRoleAndActiveTrue("SUPER_ADMIN")).thenReturn(false);

        assertThatThrownBy(() -> bootstrap("not-an-email", PASSWORD, "Ops").run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ADMIN_EMAIL");
        verify(repository, never()).save(any());
    }

    @Test
    void blankName_usesDefault() {
        when(repository.existsByRoleAndActiveTrue("SUPER_ADMIN")).thenReturn(false);
        when(repository.findByEmailIgnoreCase(any())).thenReturn(Optional.empty());

        bootstrap("ops@acme.com", PASSWORD, "  ").run(null);

        assertThat(savedAdmin().getName()).isEqualTo("Super Admin");
    }

    @Test
    @DisplayName("El error de validación no incluye la contraseña")
    void errorsNeverContainThePassword() {
        when(repository.existsByRoleAndActiveTrue("SUPER_ADMIN")).thenReturn(false);

        assertThatThrownBy(() -> bootstrap("ops@acme.com", "secret-123", "Ops").run(null))
                .hasMessageNotContaining("secret-123");
    }
}
