package edu.campus.complaints.service;

import edu.campus.complaints.domain.*;
import edu.campus.complaints.repo.*;
import edu.campus.complaints.security.AppUser;
import edu.campus.complaints.web.error.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** Complaint lifecycle: submit, review, assign, prioritise, progress, resolve, feedback. */
@Service
public class ComplaintService {
    private final ComplaintRepository complaints;
    private final AssignmentRepository assignments;
    private final HistoryRepository history;
    private final DepartmentRepository departments;
    private final FeedbackRepository feedback;
    private final UserRepository users;
    private final StudentRepository students;
    private final ComplaintCodeService codes;
    private final AttachmentService attachments;
    private final NotificationService notifications;
    private final NamedParameterJdbcTemplate jdbc;
    private final AppClock clock;

    public ComplaintService(ComplaintRepository complaints, AssignmentRepository assignments, HistoryRepository history,
                            DepartmentRepository departments, FeedbackRepository feedback, UserRepository users,
                            StudentRepository students, ComplaintCodeService codes, AttachmentService attachments,
                            NotificationService notifications, NamedParameterJdbcTemplate jdbc, AppClock clock) {
        this.complaints = complaints;
        this.assignments = assignments;
        this.history = history;
        this.departments = departments;
        this.feedback = feedback;
        this.users = users;
        this.students = students;
        this.codes = codes;
        this.attachments = attachments;
        this.notifications = notifications;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public record SubmitRequest(String title, Category category, String description, String location,
                                Long departmentId, boolean anonymous) {}

    // ------------------------------------------------------------------ submit

    @Transactional
    public Complaint submit(AppUser student, SubmitRequest req, List<MultipartFile> files) {
        if (student.role() != Role.STUDENT) throw ApiException.forbidden("Only students can submit complaints");
        Complaint c = new Complaint();
        c.code = codes.next();
        c.studentId = student.id();
        c.title = req.title().trim();
        c.category = req.category();
        c.description = req.description().trim();
        c.location = req.location().trim();
        c.anonymous = req.anonymous();
        c.priority = Priority.MEDIUM;
        c.status = Status.PENDING;
        c.createdAt = clock.now();
        c.dueAt = c.createdAt.plus(Duration.ofHours(c.priority.slaHours()));
        c.suggestedDepartmentId = suggestedDepartment(req);
        complaints.save(c);
        attachments.store(c.id, student.id(), "EVIDENCE", files);
        record(c, EventType.SUBMITTED, null, Status.PENDING, "Complaint submitted", student);
        notifications.notifyUser(student.id(), "SUBMITTED", "Complaint submitted",
                "Your complaint " + c.code + " was received and is waiting for review.", c.id);
        notifications.notifyAdmins("NEW_COMPLAINT", "New complaint " + c.code,
                c.category.label() + ": " + c.title, c.id);
        return c;
    }

    private Long suggestedDepartment(SubmitRequest req) {
        if (req.departmentId() != null) {
            return departments.findById(req.departmentId()).filter(d -> d.active).map(d -> d.id)
                    .orElseThrow(() -> ApiException.badRequest("Unknown department"));
        }
        String code = req.category().defaultDepartmentCode();
        return code == null ? null : departments.findByCodeIgnoreCase(code).filter(d -> d.active).map(d -> d.id).orElse(null);
    }

    // ------------------------------------------------------------------ access

    /** Loads a complaint only if the user may see it; otherwise 404 (never reveals existence). */
    public Complaint loadForView(AppUser u, String code) {
        Complaint c = complaints.findByCodeIgnoreCase(code == null ? "" : code.trim())
                .orElseThrow(() -> ApiException.notFound("Complaint"));
        if (!canView(u, c)) throw ApiException.notFound("Complaint");
        return c;
    }

    public static boolean canView(AppUser u, Complaint c) {
        return switch (u.role()) {
            case ADMIN -> true;
            case STUDENT -> c.studentId.equals(u.id());
            case DEPARTMENT -> u.departmentId() != null && u.departmentId().equals(c.departmentId);
        };
    }

    // ------------------------------------------------------------------ admin actions

    @Transactional
    public Complaint markReviewed(AppUser admin, String code) {
        Complaint c = loadForView(admin, code);
        if (c.reviewedAt == null) {
            c.reviewedAt = clock.now();
            record(c, EventType.REVIEWED, c.status, c.status, "Complaint reviewed by the administration", admin);
            notifications.notifyUser(c.studentId, "REVIEWED", "Complaint reviewed",
                    "Your complaint " + c.code + " has been reviewed.", c.id);
        }
        return c;
    }

    @Transactional
    public Complaint assign(AppUser admin, String code, Long departmentId, String note) {
        Complaint c = loadForView(admin, code);
        if (c.status == Status.RESOLVED) throw ApiException.badRequest("Reopen the complaint before reassigning it");
        Department d = departments.findById(departmentId).filter(x -> x.active)
                .orElseThrow(() -> ApiException.badRequest("Choose an active department"));
        if (d.id.equals(c.departmentId)) throw ApiException.badRequest("Complaint is already assigned to " + d.name);
        markReviewed(admin, code);
        assignments.deactivateAll(c.id);
        ComplaintAssignment a = new ComplaintAssignment();
        a.complaintId = c.id;
        a.departmentId = d.id;
        a.assignedBy = admin.id();
        a.note = blankToNull(note);
        assignments.save(a);
        c.departmentId = d.id;
        c.assignedAt = clock.now();
        complaints.save(c);
        record(c, EventType.ASSIGNED, c.status, c.status, "Assigned to " + d.name + (a.note == null ? "" : " — " + a.note), admin);
        notifications.notifyUser(c.studentId, "ASSIGNED", "Department assigned",
                "Complaint " + c.code + " was assigned to " + d.name + ".", c.id);
        notifications.notifyDepartment(d.id, "ASSIGNED", "New assignment " + c.code,
                c.category.label() + ": " + c.title + " (priority " + c.priority + ")", c.id);
        return c;
    }

    @Transactional
    public Complaint setPriority(AppUser admin, String code, Priority priority) {
        Complaint c = loadForView(admin, code);
        if (c.priority == priority) return c;
        markReviewed(admin, code);
        Priority old = c.priority;
        c.priority = priority;
        c.dueAt = c.createdAt.plus(Duration.ofHours(priority.slaHours()));
        complaints.save(c);
        record(c, EventType.PRIORITY_CHANGED, c.status, c.status, "Priority changed from " + old + " to " + priority, admin);
        if (c.departmentId != null) {
            notifications.notifyDepartment(c.departmentId, "PRIORITY", "Priority updated for " + c.code,
                    "Priority is now " + priority + ".", c.id);
        }
        return c;
    }

    // ------------------------------------------------------------------ progress

    @Transactional
    public Complaint updateStatus(AppUser actor, String code, Status next, String note) {
        if (actor.role() == Role.STUDENT) throw ApiException.forbidden("Students cannot change complaint status");
        Complaint c = loadForView(actor, code);
        Status from = c.status;
        if (from == next) throw ApiException.badRequest("Complaint is already " + label(next));
        if (!from.canMoveTo(next, actor.role())) {
            throw ApiException.badRequest("Cannot move a complaint from " + label(from) + " to " + label(next));
        }
        String cleanNote = blankToNull(note);
        Instant now = clock.now();
        if (next == Status.IN_PROGRESS && c.departmentId == null) {
            throw ApiException.badRequest("Assign a department before starting work");
        }
        if (next == Status.RESOLVED && cleanNote == null) {
            throw ApiException.badRequest("Add resolution notes describing how the issue was fixed");
        }
        c.status = next;
        if (next == Status.IN_PROGRESS) {
            if (from == Status.RESOLVED) c.resolvedAt = null;
            if (c.startedAt == null) c.startedAt = now;
        }
        if (next == Status.RESOLVED) {
            c.resolvedAt = now;
            c.resolutionNotes = appendNote(c.resolutionNotes, cleanNote, now);
        } else if (cleanNote != null) {
            c.resolutionNotes = appendNote(c.resolutionNotes, cleanNote, now);
        }
        complaints.save(c);
        EventType type = next == Status.RESOLVED ? EventType.RESOLVED
                : from == Status.RESOLVED ? EventType.REOPENED : EventType.STATUS_CHANGED;
        String msg = switch (type) {
            case RESOLVED -> "Complaint resolved: " + cleanNote;
            case REOPENED -> "Complaint reopened" + (cleanNote == null ? "" : ": " + cleanNote);
            default -> "Work started" + (cleanNote == null ? "" : ": " + cleanNote);
        };
        record(c, type, from, next, msg, actor);
        if (next == Status.RESOLVED) {
            notifications.notifyUser(c.studentId, "RESOLVED", "Complaint resolved",
                    "Complaint " + c.code + " was marked resolved. Please rate the resolution.", c.id);
        } else {
            notifications.notifyUser(c.studentId, "STATUS", "Status changed",
                    "Complaint " + c.code + " is now " + label(next) + ".", c.id);
        }
        return c;
    }

    @Transactional
    public Complaint addNote(AppUser actor, String code, String note) {
        if (actor.role() == Role.STUDENT) throw ApiException.forbidden("Students cannot add resolution notes");
        Complaint c = loadForView(actor, code);
        String clean = blankToNull(note);
        if (clean == null) throw ApiException.badRequest("Note cannot be empty");
        c.resolutionNotes = appendNote(c.resolutionNotes, clean, clock.now());
        complaints.save(c);
        record(c, EventType.NOTE_ADDED, c.status, c.status, clean, actor);
        notifications.notifyUser(c.studentId, "NOTE", "Resolution note added",
                "A new update was added to complaint " + c.code + ".", c.id);
        return c;
    }

    @Transactional
    public int addFiles(AppUser actor, String code, List<MultipartFile> files) {
        Complaint c = loadForView(actor, code);
        String kind = actor.role() == Role.STUDENT ? "EVIDENCE" : "RESOLUTION";
        if (actor.role() == Role.STUDENT && c.status == Status.RESOLVED) {
            throw ApiException.badRequest("This complaint is already resolved");
        }
        int n = attachments.store(c.id, actor.id(), kind, files);
        if (n == 0) throw ApiException.badRequest("Choose at least one file");
        record(c, EventType.EVIDENCE_ADDED, c.status, c.status,
                n + (kind.equals("RESOLUTION") ? " resolution evidence file(s) added" : " evidence file(s) added"), actor);
        if (actor.role() != Role.STUDENT) {
            notifications.notifyUser(c.studentId, "EVIDENCE", "Resolution evidence added",
                    "New evidence was uploaded for complaint " + c.code + ".", c.id);
        }
        return n;
    }

    @Transactional
    public Feedback submitFeedback(AppUser student, String code, int rating, String comment) {
        if (student.role() != Role.STUDENT) throw ApiException.forbidden("Only students can give feedback");
        Complaint c = loadForView(student, code);
        if (c.status != Status.RESOLVED) throw ApiException.badRequest("Feedback opens once the complaint is resolved");
        if (rating < 1 || rating > 5) throw ApiException.badRequest("Rating must be between 1 and 5");
        if (feedback.existsByComplaintId(c.id)) throw ApiException.conflict("Feedback was already submitted for this complaint");
        Feedback f = new Feedback();
        f.complaintId = c.id;
        f.studentId = student.id();
        f.rating = rating;
        f.comment = blankToNull(comment);
        feedback.save(f);
        record(c, EventType.FEEDBACK, c.status, c.status, "Student rated the resolution " + rating + "/5", student);
        if (c.departmentId != null) {
            notifications.notifyDepartment(c.departmentId, "FEEDBACK", "Feedback for " + c.code,
                    "Rated " + rating + "/5", c.id);
        }
        return f;
    }

    // ------------------------------------------------------------------ views

    public record HistoryItem(String eventType, String fromStatus, String toStatus, String message, String actorRole, Instant at) {}
    public record TimelineStep(String key, String label, Instant at, boolean done) {}

    public List<HistoryItem> historyOf(Complaint c) {
        return history.findByComplaintIdOrderByCreatedAtAscIdAsc(c.id).stream()
                .map(h -> new HistoryItem(h.eventType.name(), h.fromStatus == null ? null : h.fromStatus.name(),
                        h.toStatus == null ? null : h.toStatus.name(), h.message,
                        h.actorRole == null ? null : h.actorRole.name(), h.createdAt))
                .toList();
    }

    public static List<TimelineStep> timeline(Complaint c) {
        List<TimelineStep> steps = new ArrayList<>();
        steps.add(new TimelineStep("SUBMITTED", "Complaint submitted", c.createdAt, true));
        steps.add(new TimelineStep("REVIEWED", "Complaint reviewed", c.reviewedAt, c.reviewedAt != null));
        steps.add(new TimelineStep("ASSIGNED", "Department assigned", c.assignedAt, c.assignedAt != null));
        steps.add(new TimelineStep("STARTED", "Work started", c.startedAt, c.startedAt != null));
        steps.add(new TimelineStep("RESOLVED", "Complaint resolved", c.resolvedAt, c.status == Status.RESOLVED));
        return steps;
    }

    /** Full detail shaped for the viewer's role (departments never see anonymous identities). */
    public Map<String, Object> detail(AppUser viewer, Complaint c) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("code", c.code);
        m.put("title", c.title);
        m.put("category", c.category.name());
        m.put("categoryLabel", c.category.label());
        m.put("description", c.description);
        m.put("location", c.location);
        m.put("priority", c.priority.name());
        m.put("status", c.status.name());
        m.put("anonymous", c.anonymous);
        m.put("createdAt", c.createdAt);
        m.put("updatedAt", c.updatedAt);
        m.put("dueAt", c.dueAt);
        m.put("overdue", c.isOverdue(clock.now()));
        m.put("resolvedAt", c.resolvedAt);
        m.put("resolutionNotes", c.resolutionNotes);
        m.put("demo", c.demo);
        m.put("department", c.departmentId == null ? null : departments.findById(c.departmentId).map(d -> Map.of("id", d.id, "name", d.name)).orElse(null));
        m.put("suggestedDepartment", c.suggestedDepartmentId == null ? null : departments.findById(c.suggestedDepartmentId).map(d -> Map.of("id", d.id, "name", d.name)).orElse(null));
        m.put("student", studentInfo(viewer, c));
        m.put("timeline", timeline(c));
        m.put("history", historyOf(c));
        m.put("attachments", attachments.list(c.id));
        m.put("feedback", feedback.findByComplaintId(c.id).map(f -> {
            Map<String, Object> fm = new java.util.LinkedHashMap<>();
            fm.put("rating", f.rating);
            fm.put("comment", f.comment);
            fm.put("createdAt", f.createdAt);
            return fm;
        }).orElse(null));
        if (viewer.role() == Role.ADMIN) {
            m.put("assignments", assignments.findByComplaintIdOrderByAssignedAtAsc(c.id).stream().map(a -> {
                Map<String, Object> am = new java.util.LinkedHashMap<>();
                am.put("department", departments.findById(a.departmentId).map(d -> d.name).orElse("?"));
                am.put("note", a.note);
                am.put("active", a.active);
                am.put("assignedAt", a.assignedAt);
                return am;
            }).toList());
        }
        return m;
    }

    private Map<String, Object> studentInfo(AppUser viewer, Complaint c) {
        Map<String, Object> s = new java.util.LinkedHashMap<>();
        if (viewer.role() == Role.DEPARTMENT && c.anonymous) {
            s.put("name", "Anonymous student");
            return s;
        }
        User u = users.findById(c.studentId).orElseThrow();
        Student st = students.findById(c.studentId).orElse(null);
        s.put("name", u.fullName);
        s.put("registerNumber", st == null ? null : st.registerNumber);
        s.put("academicDepartment", st == null ? null : st.academicDepartment);
        if (viewer.role() == Role.ADMIN || viewer.role() == Role.STUDENT) {
            s.put("email", u.email);
            s.put("phone", u.phone);
        }
        return s;
    }

    // ------------------------------------------------------------------ extras

    /** Public tracker: status and stage dates only — no title, description or student data. */
    public Map<String, Object> publicTrack(String code) {
        Complaint c = complaints.findByCodeIgnoreCase(code == null ? "" : code.trim())
                .orElseThrow(() -> ApiException.notFound("Complaint"));
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("code", c.code);
        m.put("categoryLabel", c.category.label());
        m.put("status", c.status.name());
        m.put("priority", c.priority.name());
        m.put("department", c.departmentId == null ? null : departments.findById(c.departmentId).map(d -> d.name).orElse(null));
        m.put("overdue", c.isOverdue(clock.now()));
        m.put("timeline", timeline(c));
        return m;
    }

    public record SimilarComplaint(String code, String title, String status, Instant createdAt) {}

    /** Open complaints in the same category and place from the last 30 days (duplicate hint). */
    public List<SimilarComplaint> similarOpen(Category category, String location) {
        String loc = location == null ? "" : location.trim().toLowerCase();
        if (loc.length() < 3) return List.of();
        var p = new MapSqlParameterSource()
                .addValue("cat", category.name())
                .addValue("since", java.sql.Timestamp.from(clock.now().minus(Duration.ofDays(30))))
                .addValue("loc", "%" + escapeLike(loc) + "%");
        return jdbc.query("SELECT complaint_code, title, status, created_at FROM complaints WHERE category = :cat "
                        + "AND status <> 'RESOLVED' AND created_at >= :since AND LOWER(location) LIKE :loc "
                        + "ORDER BY created_at DESC LIMIT 5", p,
                (rs, i) -> new SimilarComplaint(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()));
    }

    // ------------------------------------------------------------------ helpers

    private void record(Complaint c, EventType type, Status from, Status to, String message, AppUser actor) {
        StatusHistory h = new StatusHistory();
        h.complaintId = c.id;
        h.eventType = type;
        h.fromStatus = from;
        h.toStatus = to;
        h.message = message == null ? null : (message.length() > 1000 ? message.substring(0, 999) + "…" : message);
        h.actorId = actor.id();
        h.actorRole = actor.role();
        h.createdAt = clock.now();
        history.save(h);
    }

    private String appendNote(String existing, String note, Instant at) {
        String stamp = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm").withZone(clock.zone()).format(at);
        String line = "[" + stamp + "] " + note;
        return existing == null || existing.isBlank() ? line : existing + "\n" + line;
    }

    static String escapeLike(String s) { return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_"); }

    static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    public static String label(Status s) {
        return switch (s) { case PENDING -> "Pending"; case IN_PROGRESS -> "In Progress"; case RESOLVED -> "Resolved"; };
    }

    ZoneId zone() { return clock.zone(); }
}
