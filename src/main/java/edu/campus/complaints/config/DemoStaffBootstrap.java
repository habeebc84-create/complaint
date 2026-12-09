package edu.campus.complaints.config;

import edu.campus.complaints.repo.DepartmentRepository;
import edu.campus.complaints.repo.UserRepository;
import edu.campus.complaints.service.AccountService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Seeds the staff accounts for a demo installation. */
@Component
@Profile("demo")
@Order(0)
public class DemoStaffBootstrap implements ApplicationRunner {
    private static final String ADMIN_EMAIL = "demo.admin@campus.example";
    private static final String DEPARTMENT_EMAIL = "demo.department@campus.example";

    private final AccountService accounts;
    private final UserRepository users;
    private final DepartmentRepository departments;
    private final String password;

    public DemoStaffBootstrap(AccountService accounts, UserRepository users, DepartmentRepository departments,
                              @Value("${app.demo.password:}") String password) {
        this.accounts = accounts;
        this.users = users;
        this.departments = departments;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (password.isBlank()) {
            throw new IllegalStateException("Set DEMO_PASSWORD when starting with the demo profile.");
        }
        if (!users.existsByEmailIgnoreCase(ADMIN_EMAIL)) {
            accounts.createAdmin("Demo Administrator", ADMIN_EMAIL, password, false).demo = true;
        }
        if (!users.existsByEmailIgnoreCase(DEPARTMENT_EMAIL)) {
            var department = departments.findByCodeIgnoreCase("MAINT")
                    .orElseThrow(() -> new IllegalStateException("The demo requires the Maintenance department (MAINT)."));
            var staff = accounts.createDepartmentStaff(
                    department.id, "Demo Department Staff", DEPARTMENT_EMAIL, null, password);
            staff.demo = true;
            staff.mustChangePassword = false;
        }
    }
}
