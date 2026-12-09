package edu.campus.complaints;

import edu.campus.complaints.security.LoginThrottle;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** End-to-end API tests against a real MySQL database: auth, role-based access and the full complaint lifecycle. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class IntegrationTests {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired LoginThrottle throttle;

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    @BeforeEach
    void clean() {
        for (String t : new String[]{"feedback", "notifications", "complaint_attachments", "complaint_status_history",
                "complaint_assignments", "complaints", "complaint_sequences", "students"}) jdbc.update("DELETE FROM " + t);
        jdbc.update("DELETE FROM users WHERE role <> 'ADMIN'");
        jdbc.update("DELETE FROM departments WHERE code LIKE 'T%'");
        throttle.clear();
    }

    // ------------------------------------------------------------------ helpers
    void register(String reg, String email) throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                {"fullName":"Student %s","registerNumber":"%s","department":"B.Tech CSE","email":"%s",
                 "phone":"9876543210","password":"StudentPass1","confirmPassword":"StudentPass1"}""".formatted(reg, reg, email)))
                .andExpect(status().isCreated());
    }

    MockHttpSession login(String id, String pw, String portal) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"%s\",\"password\":\"%s\",\"portal\":\"%s\"}".formatted(id, pw, portal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value(portal)).andReturn();
        return (MockHttpSession) r.getRequest().getSession(false);
    }

    MockHttpSession student(String reg) throws Exception {
        register(reg, reg.toLowerCase() + "@test.local");
        return login(reg, "StudentPass1", "STUDENT");
    }

    MockHttpSession admin() throws Exception { return login("admin@test.local", "AdminTest12345", "ADMIN"); }

    String submit(MockHttpSession s, String title, boolean anonymous) throws Exception {
        MvcResult r = mvc.perform(multipart("/api/student/complaints").file(new MockMultipartFile("files", "proof.png", "image/png", PNG))
                        .param("title", title).param("category", "CLASSROOM")
                        .param("description", "The projector in room 204 does not turn on at all since Monday.")
                        .param("location", "Block A Room 204").param("anonymous", String.valueOf(anonymous))
                        .session(s).with(csrf()))
                .andExpect(status().isCreated()).andReturn();
        String body = r.getResponse().getContentAsString();
        return body.replaceAll(".*\"code\":\"(CMP-\\d{4}-\\d+)\".*", "$1");
    }

    long deptId(String code) { return jdbc.queryForObject("SELECT id FROM departments WHERE code = ?", Long.class, code); }

    MockHttpSession departmentUser(MockHttpSession admin, long deptId, String email) throws Exception {
        mvc.perform(post("/api/admin/departments/" + deptId + "/staff").session(admin).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\":\"Dept Staff\",\"email\":\"%s\",\"phone\":\"\",\"temporaryPassword\":\"TempPass12345\"}".formatted(email)))
                .andExpect(status().is2xxSuccessful());
        MockHttpSession d = login(email, "TempPass12345", "DEPARTMENT");
        // forced password change: every other API is blocked until the temporary password is replaced
        mvc.perform(get("/api/department/complaints").session(d)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("PASSWORD_CHANGE_REQUIRED"));
        mvc.perform(post("/api/me/password").session(d).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"TempPass12345\",\"newPassword\":\"DeptNewPass123\"}")).andExpect(status().isOk());
        return d;
    }

    // ------------------------------------------------------------------ auth
    @Test void shortAccountLinksResolveToSignInAndDashboard() throws Exception {
        for (String portal : List.of("student", "admin", "department")) {
            mvc.perform(get("/" + portal + "-login?expired=1"))
                    .andExpect(redirectedUrl("/" + portal + "-login.html?expired=1"));
            mvc.perform(get("/" + portal))
                    .andExpect(header().string("Location", startsWith("/" + portal + "-login.html")));
            mvc.perform(get("/" + portal + "/dashboard"))
                    .andExpect(header().string("Location", startsWith("/" + portal + "-login.html")));
        }
        mvc.perform(get("/register/")).andExpect(redirectedUrl("/register.html"));
        mvc.perform(get("/student/dashboard").session(student("REG9010")))
                .andExpect(redirectedUrl("/student/dashboard.html"));
    }

    @Test void signInRedirectPreservesComplaintLinkForEveryPortal() throws Exception {
        for (String portal : List.of("student", "admin", "department")) {
            mvc.perform(get("/" + portal + "/complaint.html?id=CMP-2026-00001"))
                    .andExpect(redirectedUrl("/" + portal + "-login.html?next=%2F" + portal
                            + "%2Fcomplaint.html%3Fid%3DCMP-2026-00001"));
        }
    }

    @Test void loginErrorsAreGenericAndPortalMustMatch() throws Exception {
        register("REG1001", "a@test.local");
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"a@test.local\",\"password\":\"WrongPass123\",\"portal\":\"STUDENT\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Invalid credentials"));
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"nobody@test.local\",\"password\":\"WrongPass123\",\"portal\":\"STUDENT\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Invalid credentials"));
        // a student cannot sign in through the admin portal
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"a@test.local\",\"password\":\"StudentPass1\",\"portal\":\"ADMIN\"}"))
                .andExpect(status().isUnauthorized());
        // register number works as a login identifier
        login("REG1001", "StudentPass1", "STUDENT");
    }

    @Test void csrfTokenRequiredForStateChanges() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"x@test.local\",\"password\":\"x\",\"portal\":\"STUDENT\"}")).andExpect(status().isForbidden());
    }

    @Test void studentCanRegisterWithAFormattedPhoneNumber() throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                {"fullName":"Student Example","registerNumber":"2026/CSE-01","department":"Engineering",
                 "email":"student-format@test.local","phone":"+91 (12345) 67890",
                 "password":"StudentPass1","confirmPassword":"StudentPass1"}
                """)).andExpect(status().isCreated());
        var session = login("2026/CSE-01", "StudentPass1", "STUDENT");
        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(jsonPath("$.phone").value("+911234567890"));
    }

    @Test void adminCreatesStudentWithTemporaryPassword() throws Exception {
        var admin = admin();
        var staff = departmentUser(admin, deptId("MAINT"), "staff-create-test@test.local");
        String form = """
                {"fullName":"New Student","registerNumber":"2026/CSE-07","department":"Engineering",
                 "email":"new-student@test.local","phone":"+91 (12345) 67890","temporaryPassword":"StudentTemp123"}
                """;

        for (var session : List.of(student("REG7015"), staff)) {
            mvc.perform(post("/api/admin/students").session(session).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(form))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/admin/students").session(admin).contentType(MediaType.APPLICATION_JSON).content(form))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/students").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(form))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.temporaryPassword").doesNotExist());
        mvc.perform(post("/api/admin/students").session(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(form.replace("new-student@", "other-student@")))
                .andExpect(status().isConflict());

        mvc.perform(get("/api/admin/students").param("q", "2026/CSE-07").session(admin))
                .andExpect(jsonPath("$.items[0].email").value("new-student@test.local"))
                .andExpect(jsonPath("$.items[0].phone").value("+911234567890"));
        var student = login("2026/CSE-07", "StudentTemp123", "STUDENT");
        mvc.perform(get("/api/auth/me").session(student))
                .andExpect(jsonPath("$.mustChangePassword").value(true));
        mvc.perform(get("/api/student/dashboard").session(student))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("PASSWORD_CHANGE_REQUIRED"));
        mvc.perform(post("/api/me/password").session(student).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"StudentTemp123","newPassword":"StudentNew123"}
                                """))
                .andExpect(status().isOk());
        var updated = login("new-student@test.local", "StudentNew123", "STUDENT");
        mvc.perform(get("/api/student/dashboard").session(updated)).andExpect(status().isOk());
    }

    @Test void duplicateRegistrationRejectedAndRoleCannotBeChosen() throws Exception {
        register("REG2001", "dup@test.local");
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                {"fullName":"Xx Yy","registerNumber":"REG2002","department":"CSE","email":"dup@test.local","phone":"9876543210",
                 "password":"StudentPass1","confirmPassword":"StudentPass1","role":"ADMIN"}""")).andExpect(status().isConflict());
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("""
                {"fullName":"Y Z","registerNumber":"REG2003","department":"CSE","email":"y@test.local","phone":"9876543210",
                 "password":"StudentPass1","confirmPassword":"StudentPass1","role":"ADMIN"}""")).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT role FROM users WHERE email='y@test.local'", String.class)).isEqualTo("STUDENT");
    }

    @Test void bruteForceIsThrottled() throws Exception {
        register("REG3001", "t@test.local");
        for (int i = 0; i < 5; i++)
            mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"identifier\":\"t@test.local\",\"password\":\"Wrong12345x\",\"portal\":\"STUDENT\"}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"t@test.local\",\"password\":\"StudentPass1\",\"portal\":\"STUDENT\"}")).andExpect(status().isTooManyRequests());
    }

    // ------------------------------------------------------------------ RBAC
    @Test void roleScopedAccess() throws Exception {
        MockHttpSession a = student("REG4001"), b = student("REG4002");
        String code = submit(a, "Projector broken in room 204", true);
        mvc.perform(get("/api/admin/complaints").session(a)).andExpect(status().isForbidden());
        mvc.perform(get("/api/department/complaints").session(a)).andExpect(status().isForbidden());
        mvc.perform(get("/api/student/complaints")).andExpect(status().isUnauthorized());
        // another student cannot see it (404, not 403, so IDs are not confirmed)
        mvc.perform(get("/api/complaints/" + code).session(b)).andExpect(status().isNotFound());
        mvc.perform(get("/api/student/complaints").session(b)).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/student/complaints").session(a)).andExpect(jsonPath("$.total").value(1));

        MockHttpSession adm = admin();
        MockHttpSession it = departmentUser(adm, deptId("IT"), "it@test.local");
        // department cannot see complaints not assigned to it
        mvc.perform(get("/api/complaints/" + code).session(it)).andExpect(status().isNotFound());
        mvc.perform(get("/api/department/complaints").session(it)).andExpect(jsonPath("$.total").value(0));
        mvc.perform(post("/api/admin/complaints/" + code + "/assign").session(adm).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"departmentId\":" + deptId("IT") + "}")).andExpect(status().isOk());
        // now visible, but the anonymous student's identity is hidden from the department
        mvc.perform(get("/api/complaints/" + code).session(it)).andExpect(status().isOk())
                .andExpect(jsonPath("$.student.name").value("Anonymous student"))
                .andExpect(content().string(not(containsString("REG4001"))))
                .andExpect(content().string(not(containsString("reg4001@test.local"))));
        // the admin still sees who submitted it
        mvc.perform(get("/api/complaints/" + code).session(adm)).andExpect(jsonPath("$.student.registerNumber").value("REG4001"));
    }

    @Test void publicTrackingShowsNoPersonalData() throws Exception {
        MockHttpSession a = student("REG5001");
        String code = submit(a, "Leaking tap in hostel block", false);
        mvc.perform(get("/api/public/track/" + code)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(content().string(not(containsString("REG5001"))))
                .andExpect(content().string(not(containsString("Leaking tap"))))
                .andExpect(content().string(not(containsString("Student REG5001"))));
        mvc.perform(get("/api/public/track/CMP-2026-99999")).andExpect(status().isNotFound());
        mvc.perform(get("/api/public/track/not-a-code")).andExpect(status().isBadRequest());
    }

    @Test void complaintDefaultsToNonAnonymousWhenCheckboxIsOmitted() throws Exception {
        MockHttpSession a = student("REG6010");
        mvc.perform(multipart("/api/student/complaints")
                        .param("title", "Broken fan in classroom").param("category", "CLASSROOM")
                        .param("description", "The ceiling fan is broken and makes noise all day long.")
                        .param("location", "Room 101").session(a).with(csrf()))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/student/complaints").session(a))
                .andExpect(jsonPath("$.items[0].anonymous").value(false));
    }

    /** TiDB parses but does not enforce CHECK constraints, so the API itself must reject out-of-range values. */
    @Test void invalidEnumAndRangeValuesRejectedWithoutDatabaseChecks() throws Exception {
        MockHttpSession a = student("REG6020");
        mvc.perform(multipart("/api/student/complaints")
                        .param("title", "Broken fan in classroom").param("category", "NOT_A_CATEGORY")
                        .param("description", "The ceiling fan is broken and makes noise all day long.")
                        .param("location", "Room 101").session(a).with(csrf()))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM complaints", Long.class)).isZero();
        String code = submit(a, "Projector broken again", false);
        MockHttpSession ad = admin();
        mvc.perform(post("/api/admin/complaints/" + code + "/priority").session(ad).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"priority\":\"URGENT\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/complaints/" + code + "/status").session(ad).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"CLOSED\",\"note\":\"x\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/student/complaints/" + code + "/feedback").session(a).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":6,\"comment\":\"too high\"}")).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT priority FROM complaints WHERE complaint_code = ?", String.class, code)).isEqualTo("MEDIUM");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM feedback", Long.class)).isZero();
    }

    @Test void attachmentsAreValidated() throws Exception {
        MockHttpSession a = student("REG6001");
        mvc.perform(multipart("/api/student/complaints").file(new MockMultipartFile("files", "evil.png", "image/png", "<script>alert(1)</script>".getBytes()))
                        .param("title", "Broken fan in classroom").param("category", "CLASSROOM")
                        .param("description", "The ceiling fan is broken and makes noise all day long.")
                        .param("location", "Room 101").session(a).with(csrf()))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM complaints", Long.class)).isZero();
    }

    // ------------------------------------------------------------------ lifecycle
    @Test void fullComplaintLifecycle() throws Exception {
        MockHttpSession s = student("REG7001");
        String code = submit(s, "Wi-Fi down in library", false);
        assertThat(code).matches("CMP-\\d{4}-00001");
        assertThat(submit(s, "Second complaint about lab", false)).matches("CMP-\\d{4}-00002");

        MockHttpSession adm = admin();
        long maint = deptId("MAINT");
        MockHttpSession d = departmentUser(adm, maint, "maint@test.local");
        // the admin was notified of the new complaint
        mvc.perform(get("/api/notifications/unread-count").session(adm)).andExpect(jsonPath("$.unread").value(greaterThanOrEqualTo(2)));

        // cannot start work before a department is assigned
        mvc.perform(post("/api/admin/complaints/" + code + "/status").session(adm).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"IN_PROGRESS\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/complaints/" + code + "/review").session(adm).with(csrf())).andExpect(status().isOk());
        mvc.perform(post("/api/admin/complaints/" + code + "/priority").session(adm).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"priority\":\"HIGH\"}")).andExpect(status().isOk());
        mvc.perform(post("/api/admin/complaints/" + code + "/assign").session(adm).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"departmentId\":" + maint + ",\"note\":\"Please check today\"}")).andExpect(status().isOk());

        mvc.perform(get("/api/department/complaints").session(d)).andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].priority").value("HIGH"));
        mvc.perform(post("/api/department/complaints/" + code + "/status").session(d).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"IN_PROGRESS\",\"note\":\"Technician on the way\"}")).andExpect(status().isOk());
        // resolving needs resolution notes
        mvc.perform(post("/api/department/complaints/" + code + "/status").session(d).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"RESOLVED\"}")).andExpect(status().isBadRequest());
        // feedback not allowed before resolution
        mvc.perform(post("/api/student/complaints/" + code + "/feedback").session(s).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":5}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/department/complaints/" + code + "/status").session(d).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"RESOLVED\",\"note\":\"Router replaced\"}")).andExpect(status().isOk());
        // departments cannot reopen
        mvc.perform(post("/api/department/complaints/" + code + "/status").session(d).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"IN_PROGRESS\"}")).andExpect(status().isBadRequest());

        mvc.perform(get("/api/complaints/" + code).session(s)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolutionNotes").value(containsString("Router replaced")))
                .andExpect(jsonPath("$.history.length()").value(greaterThanOrEqualTo(6)))
                .andExpect(jsonPath("$.attachments.length()").value(1));
        mvc.perform(get("/api/notifications").session(s)).andExpect(jsonPath("$.items[*].type", hasItems("SUBMITTED", "ASSIGNED", "RESOLVED")));

        mvc.perform(post("/api/student/complaints/" + code + "/feedback").session(s).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":4,\"comment\":\"Quick fix\"}")).andExpect(status().isCreated());
        mvc.perform(post("/api/student/complaints/" + code + "/feedback").session(s).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"rating\":5}")).andExpect(status().isConflict());

        // analytics reflect the records
        mvc.perform(get("/api/admin/analytics").session(adm)).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.total").value(2))
                .andExpect(jsonPath("$.summary.resolved").value(1))
                .andExpect(jsonPath("$.summary.avgRating").value(4.0));
        mvc.perform(get("/api/department/analytics").session(d)).andExpect(jsonPath("$.summary.total").value(1));

        // reports
        mvc.perform(get("/api/admin/reports/complaints.csv").session(adm)).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("text/csv")))
                .andExpect(content().string(containsString(code)));
        MvcResult pdf = mvc.perform(get("/api/admin/reports/complaints.pdf").session(adm)).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("application/pdf"))).andReturn();
        assertThat(new String(pdf.getResponse().getContentAsByteArray(), 0, 5)).isEqualTo("%PDF-");
        mvc.perform(get("/api/admin/reports/complaints.csv").session(d)).andExpect(status().isForbidden());

        // attachment download is access-checked
        long attId = jdbc.queryForObject("SELECT MIN(id) FROM complaint_attachments", Long.class);
        mvc.perform(get("/api/attachments/" + attId).session(s)).andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        MockHttpSession other = student("REG7002");
        mvc.perform(get("/api/attachments/" + attId).session(other)).andExpect(status().isNotFound());
    }

    @Test void securityHeadersPresent() throws Exception {
        mvc.perform(get("/index.html")).andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/env")).andExpect(status().is(anyOf(is(401), is(404))));
    }
}
