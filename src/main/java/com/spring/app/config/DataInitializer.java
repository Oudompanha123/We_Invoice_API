package com.spring.app.config;

import com.spring.app.domain.role.Role;
import com.spring.app.domain.role.RoleRepository;
import com.spring.app.domain.user.User;
import com.spring.app.domain.user.UserRepository;
import com.spring.app.enums.RoleName;
import com.spring.app.enums.Status;
import com.spring.app.util.SecretGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.Set;

/**
 * Creates the roles We-Invoice needs and, when there is no system administrator yet,
 * the first SYS_ADMIN login (app.bootstrap.admin-username / admin-password).
 * Every other login is created by registering an ERP system.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements ApplicationRunner {

    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;

    @Value("${app.bootstrap.admin-username:admin}")
    private String adminUsername;

    @Value("${app.bootstrap.admin-password:}")
    private String adminPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        relaxUserEmailColumn();

        Role sysAdmin = ensureRole(RoleName.SYS_ADMIN, "We-Invoice system administrator: manages all ERP systems");
        ensureRole(RoleName.USER, "Company login: sees its own ERP systems and invoices");

        if (userRepository.existsActiveUserWithRole(RoleName.SYS_ADMIN)) {
            return;
        }
        if (userRepository.existsByUsernameIgnoreCase(adminUsername)) {
            log.error("No SYS_ADMIN exists and user '{}' is already taken: set BOOTSTRAP_ADMIN_USERNAME to a free user ID",
                    adminUsername);
            return;
        }

        boolean generated = !StringUtils.hasText(adminPassword);
        String password = generated ? SecretGenerator.token(12) : adminPassword;

        User admin = new User();
        admin.setUsername(adminUsername);
        admin.setPassword(passwordEncoder.encode(password));
        admin.setFullName("System Administrator");
        admin.setCompanyName("We-Invoice");
        admin.setStatus(Status.ACTIVE);
        admin.setEmailVerified(false);
        admin.setRoles(new HashSet<>(Set.of(sysAdmin)));
        userRepository.save(admin);

        if (generated) {
            // Logged once, on the run that creates the account. Change it in My Profile after signing in.
            log.warn("""

                    ==========================================================
                     Created SYS_ADMIN login
                       user ID : {}
                       password: {}
                     Change this password after your first sign-in.
                    ==========================================================""", adminUsername, password);
        } else {
            log.info("Created SYS_ADMIN login '{}' with the configured password", adminUsername);
        }
    }

    /**
     * users.email became optional (company logins start without one). ddl-auto=update never
     * relaxes an existing NOT NULL, so databases created before that need this once.
     * Dropping NOT NULL from a nullable column is a no-op in PostgreSQL.
     */
    private void relaxUserEmailColumn() {
        jdbcTemplate.execute("ALTER TABLE users ALTER COLUMN email DROP NOT NULL");
    }

    private Role ensureRole(String name, String description) {
        return roleRepository.findByRoleName(name).orElseGet(() -> {
            log.info("Created role {}", name);
            return roleRepository.save(Role.builder()
                    .roleName(name)
                    .description(description)
                    .status(Status.ACTIVE)
                    .build());
        });
    }
}
