package com.platform.auth.config;

import com.platform.auth.domain.AdminUser;
import com.platform.auth.repository.AdminUserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Crea el primer super admin de la plataforma a partir de variables de entorno, sin dejar
 * la contraseña en el repositorio:
 *
 * <pre>
 *   ADMIN_EMAIL=ops@empresa.com
 *   ADMIN_PASSWORD=una-contraseña-larga   (mínimo 12 caracteres)
 *   ADMIN_NAME=Super Admin                 (opcional)
 * </pre>
 *
 * Solo actúa si no hay ningún SUPER_ADMIN activo, así que es seguro dejar las variables
 * definidas: en arranques posteriores no cambia nada. Si ya existe un admin con ese email
 * (p. ej. desactivado), lo reactiva como SUPER_ADMIN con la contraseña indicada.
 */
@Slf4j
@Component
public class AdminBootstrap implements ApplicationRunner {

    static final String SUPER_ADMIN = "SUPER_ADMIN";
    static final int MIN_PASSWORD_LENGTH = 12;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final AdminUserRepository adminUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;
    private final String name;

    public AdminBootstrap(AdminUserRepository adminUserRepository,
                          PasswordEncoder passwordEncoder,
                          @Value("${ADMIN_EMAIL:}") String email,
                          @Value("${ADMIN_PASSWORD:}") String password,
                          @Value("${ADMIN_NAME:Super Admin}") String name) {
        this.adminUserRepository = adminUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.email = email == null ? "" : email.trim().toLowerCase();
        this.password = password == null ? "" : password;
        this.name = name == null || name.isBlank() ? "Super Admin" : name.trim();
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (adminUserRepository.existsByRoleAndActiveTrue(SUPER_ADMIN)) {
            log.debug("Super admin already present; ADMIN_* variables ignored");
            return;
        }

        if (email.isEmpty() || password.isEmpty()) {
            log.warn("No active super admin exists. Set ADMIN_EMAIL and ADMIN_PASSWORD and restart auth-service "
                    + "to create one; until then nobody can sign in to the admin panel.");
            return;
        }

        if (!EMAIL.matcher(email).matches()) {
            throw new IllegalStateException("ADMIN_EMAIL is not a valid email address");
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalStateException("ADMIN_PASSWORD must have at least " + MIN_PASSWORD_LENGTH + " characters");
        }

        Optional<AdminUser> existing = adminUserRepository.findByEmailIgnoreCase(email);
        AdminUser admin = existing.orElseGet(() -> AdminUser.builder().email(email).name(name).build());
        admin.setPassword(passwordEncoder.encode(password));
        admin.setRole(SUPER_ADMIN);
        admin.setActive(true);
        adminUserRepository.save(admin);

        log.info("{} super admin {}", existing.isPresent() ? "Reactivated" : "Created", email);
    }
}
