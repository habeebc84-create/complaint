package edu.campus.complaints.service;

import edu.campus.complaints.domain.*;
import edu.campus.complaints.repo.*;
import edu.campus.complaints.web.error.ApiException;
import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private final UserRepository users;
    private final StudentRepository students;
    private final AdminRepository admins;
    private final DepartmentRepository departments;
    private final PasswordEncoder encoder;

    public AccountService(UserRepository users, StudentRepository students, AdminRepository admins,
                          DepartmentRepository departments, PasswordEncoder encoder) {
        this.users = users;
        this.students = students;
        this.admins = admins;
        this.departments = departments;
        this.encoder = encoder;
    }

    public record StudentDetails(String fullName, String registerNumber, String department, String email, String phone) {}

    /** Public self-registration always creates a student account. */
    @Transactional
    public User registerStudent(StudentDetails s, String password, String confirmPassword) {
        if (!password.equals(confirmPassword)) throw ApiException.badRequest("Passwords do not match");
        return saveStudent(s, password, false);
    }

    @Transactional
    public User createStudent(StudentDetails s, String temporaryPassword) {
        return saveStudent(s, temporaryPassword, true);
    }

    private User saveStudent(StudentDetails s, String password, boolean mustChangePassword) {
        PasswordPolicy.check(password);
        String email = s.email().trim().toLowerCase(Locale.ROOT);
        String reg = s.registerNumber().trim().toUpperCase(Locale.ROOT);
        // Same message for both duplicates so the form does not reveal which accounts exist.
        if (users.existsByEmailIgnoreCase(email) || students.existsByRegisterNumberIgnoreCase(reg))
            throw ApiException.conflict("An account with these details already exists. Try signing in.");
        User u = new User();
        u.email = email;
        u.fullName = s.fullName().trim();
        u.phone = studentPhone(s.phone());
        u.role = Role.STUDENT;
        u.mustChangePassword = mustChangePassword;
        u.passwordHash = encoder.encode(password);
        users.save(u);
        Student st = new Student();
        st.userId = u.id;
        st.registerNumber = reg;
        st.academicDepartment = s.department().trim();
        students.save(st);
        return u;
    }

    private static String studentPhone(String value) {
        String raw = value.trim();
        String number = raw.replaceAll("[ ()-]", "");
        if (!number.matches("\\+?[0-9]{10,15}")) {
            throw ApiException.badRequest("Enter a phone number with 10–15 digits");
        }
        return number;
    }

    @Transactional
    public User createAdmin(String fullName, String email, String password, boolean mustChange) {
        PasswordPolicy.check(password);
        String e = email.trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(e)) throw ApiException.conflict("Email already in use");
        User u = new User();
        u.email = e;
        u.fullName = fullName.trim();
        u.role = Role.ADMIN;
        u.mustChangePassword = mustChange;
        u.passwordHash = encoder.encode(password);
        users.save(u);
        Admin a = new Admin();
        a.userId = u.id;
        a.title = "Administrator";
        admins.save(a);
        return u;
    }

    /** Recovery path used only by AdminBootstrap when ADMIN_BOOTSTRAP_RESET=true. */
    @Transactional
    public void resetAdminPassword(String email, String password) {
        PasswordPolicy.check(password);
        User u = users.findByEmailIgnoreCase(email.trim()).orElse(null);
        if (u == null) { createAdmin("Admin", email, password, false); return; }
        if (u.role != Role.ADMIN) throw new IllegalStateException("Bootstrap email belongs to a non-admin account");
        u.passwordHash = encoder.encode(password);
        u.mustChangePassword = false;
        u.enabled = true;
        users.save(u);
    }

    /** Department staff accounts are created by an admin with a temporary password. */
    @Transactional
    public User createDepartmentStaff(Long departmentId, String fullName, String email, String phone, String tempPassword) {
        departments.findById(departmentId).orElseThrow(() -> ApiException.notFound("Department"));
        PasswordPolicy.check(tempPassword);
        String e = email.trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(e)) throw ApiException.conflict("Email already in use");
        User u = new User();
        u.email = e;
        u.fullName = fullName.trim();
        u.phone = phone == null || phone.isBlank() ? null : phone.trim();
        u.role = Role.DEPARTMENT;
        u.departmentId = departmentId;
        u.mustChangePassword = true;
        u.passwordHash = encoder.encode(tempPassword);
        return users.save(u);
    }

    @Transactional
    public void changePassword(Long userId, String current, String next) {
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        if (!encoder.matches(current, u.passwordHash)) throw ApiException.badRequest("Current password is incorrect");
        if (current.equals(next)) throw ApiException.badRequest("Choose a password different from the current one");
        PasswordPolicy.check(next);
        u.passwordHash = encoder.encode(next);
        u.mustChangePassword = false;
        users.save(u);
    }

    @Transactional
    public void updateProfile(Long userId, String fullName, String phone, String academicDepartment) {
        User u = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        u.fullName = fullName.trim();
        u.phone = phone == null || phone.isBlank() ? null : phone.trim();
        users.save(u);
        if (u.role == Role.STUDENT && academicDepartment != null && !academicDepartment.isBlank()) {
            students.findById(userId).ifPresent(s -> { s.academicDepartment = academicDepartment.trim(); students.save(s); });
        }
    }
}
