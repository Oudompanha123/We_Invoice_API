package com.spring.app.config;

import com.spring.app.domain.client.ApiClient;
import com.spring.app.domain.client.ApiClientRepository;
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
    private final ApiClientRepository apiClientRepository;
    private final OpenApiClientsProperties openApiClients;
    private final com.spring.app.domain.erp.ErpSystemRepository erpSystemRepository;

    @Value("${app.bootstrap.admin-username:admin}")
    private String adminUsername;

    @Value("${app.bootstrap.admin-password:}")
    private String adminPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        relaxUserEmailColumn();
        widenInvoiceNoteColumn();
        migrateLegacyInvoiceStatuses();
        ensureApiKeys();

        Role sysAdmin = ensureRole(RoleName.SYS_ADMIN, "We-Invoice system administrator: manages all ERP systems");
        ensureRole(RoleName.USER, "Company login: sees its own ERP systems and invoices");
        syncOpenApiClients();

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

    /** Creates or updates the client apps listed in app.open-api.clients. */
    private void syncOpenApiClients() {
        for (OpenApiClientsProperties.Client c : openApiClients.clients()) {
            if (!StringUtils.hasText(c.clientId()) || !StringUtils.hasText(c.clientSecret())
                    || !StringUtils.hasText(c.redirectUrls())) {
                log.error("Skipped app.open-api client '{}': client-id, client-secret and redirect-urls are required",
                        c.clientId());
                continue;
            }
            ApiClient client = apiClientRepository.findByClientId(c.clientId()).orElseGet(ApiClient::new);
            boolean created = client.getId() == null;
            client.setClientId(c.clientId());
            if (created || !passwordEncoder.matches(c.clientSecret(), client.getClientSecretHash())) {
                client.setClientSecretHash(passwordEncoder.encode(c.clientSecret()));
            }
            client.setName(StringUtils.hasText(c.name()) ? c.name() : c.clientId());
            client.setRedirectUrls(c.redirectUrls());
            client.setStatus(Status.ACTIVE);
            apiClientRepository.save(client);
            if (created) {
                log.info("Registered open-api client '{}'", c.clientId());
            }
        }
    }

    /** invoices.note grew from 500 to 2000 characters; ddl-auto=update never widens a column. */
    private void widenInvoiceNoteColumn() {
        jdbcTemplate.execute("ALTER TABLE invoices ALTER COLUMN note SET DATA TYPE varchar(2000)");
    }

    /**
     * Invoices now have three statuses (IN_PROCESS, VALID, PAID). Rows saved with the earlier ones are
     * mapped once: accepted ones count as validated, the rest as still being processed.
     */
    private void migrateLegacyInvoiceStatuses() {
        // Only PostgreSQL (dev/prod) has rows from before; the H2 test database is created with the three values
        String product = jdbcTemplate.execute((java.sql.Connection c) -> c.getMetaData().getDatabaseProductName());
        if (product == null || !product.toLowerCase(java.util.Locale.ROOT).contains("postgres")) {
            return;
        }
        int valid = jdbcTemplate.update(
                "UPDATE invoices SET status = 'VALID' WHERE status IN ('ACCEPTED', 'CONDITIONALLY_ACCEPTED')");
        int inProcess = jdbcTemplate.update(
                "UPDATE invoices SET status = 'IN_PROCESS' WHERE status IN ('DELIVERED', 'ACKNOWLEDGED', 'UNDER_QUERY', 'REJECTED')");
        if (valid + inProcess > 0) {
            log.info("Invoice statuses migrated: {} to VALID, {} to IN_PROCESS", valid, inProcess);
        }
        // Hibernate's check constraint from the old enum still allows the old values; replace it with the three
        jdbcTemplate.execute("ALTER TABLE invoices DROP CONSTRAINT IF EXISTS invoices_status_check");
        jdbcTemplate.execute("ALTER TABLE invoices ADD CONSTRAINT invoices_status_check "
                + "CHECK (status IN ('IN_PROCESS', 'VALID', 'PAID'))");
    }

    /** Every ERP system needs an API key: webhooks to it are signed with it. */
    private void ensureApiKeys() {
        var missing = erpSystemRepository.findAllActiveWithoutApiKey();
        missing.forEach(e -> e.setApiKey(SecretGenerator.token(32)));
        erpSystemRepository.saveAll(missing);
        if (!missing.isEmpty()) log.info("Created API keys for {} ERP system(s)", missing.size());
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
