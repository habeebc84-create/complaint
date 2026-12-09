package edu.campus.complaints.config;

import edu.campus.complaints.domain.Role;
import edu.campus.complaints.repo.UserRepository;
import edu.campus.complaints.service.AccountService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Creates the first administrator from ADMIN_BOOTSTRAP_EMAIL / ADMIN_BOOTSTRAP_PASSWORD,
 * only when no admin exists yet. No credentials are hard-coded anywhere.
 */
@Component
@Profile("!demo")
@Order(1)
public class AdminBootstrap implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
    private final UserRepository users;
    private final AccountService accounts;
    private final String email;
    private final String password;
    private final String name;
    private final boolean reset;

    public AdminBootstrap(UserRepository users, AccountService accounts,
                          @Value("${app.bootstrap-admin.email:}") String email,
                          @Value("${app.bootstrap-admin.password:}") String password,
                          @Value("${app.bootstrap-admin.name:System Administrator}") String name,
                          @Value("${app.bootstrap-admin.reset:false}") boolean reset) {
        this.users = users;
        this.accounts = accounts;
        this.email = email;
        this.password = password;
        this.name = name;
        this.reset = reset;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (reset && !email.isBlank() && !password.isBlank()) {
            // One-time recovery: ADMIN_BOOTSTRAP_RESET=true re-sets the password of the
            // bootstrap admin account (only that email, only if it is an admin).
            accounts.resetAdminPassword(email, password);
            log.warn("Administrator password re-set from ADMIN_BOOTSTRAP_PASSWORD for {}. Remove ADMIN_BOOTSTRAP_RESET and ADMIN_BOOTSTRAP_PASSWORD now.", email);
            return;
        }
        if (users.existsByRoleAndDemoFalse(Role.ADMIN)) return;
        if (email.isBlank() || password.isBlank()) {
            log.warn("No administrator exists. Set ADMIN_BOOTSTRAP_EMAIL and ADMIN_BOOTSTRAP_PASSWORD and restart to create one.");
            return;
        }
        accounts.createAdmin(name, email, password, false);
        log.info("First administrator account created for {}. You can now remove ADMIN_BOOTSTRAP_PASSWORD from the environment.", email);
    }
}
