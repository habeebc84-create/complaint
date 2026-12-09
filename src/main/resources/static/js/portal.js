import {
  api, CATEGORY_LABEL, empty, fmtDateTime, h, overdueBadge, PRIORITY_LABEL, priorityBadge, qs,
  STATUS_LABEL, statusBadge,
} from "./lib.js";
import { boot, CONFIG, renderNotifications } from "./shell.js";
import { field, form, link, options, panel, password, post, table, textarea } from "./portal-ui.js";
import { renderTrack } from "./tracker.js";
import { adminPages } from "./admin-pages.js";

const { role, page } = document.body.dataset;
const base = "/" + role.toLowerCase();
const endpoint = "/api" + base;
const params = new URLSearchParams(location.search);
const pageUrl = (name, args = {}) => base + "/" + name + ".html" + qs(args);
const detailUrl = (id) => pageUrl("complaint", { id });
const staff = role !== "STUDENT";
const admin = role === "ADMIN";
const fileField = (required = false) => field("Attachments (JPG, PNG, WebP, PDF, DOCX)", "files", {
  type: "file", multiple: true, required, accept: ".jpg,.jpeg,.png,.webp,.pdf,.docx",
});

function complaintTable(rows, message) {
  return table(["Complaint", "Category", "Department", "Priority", "Status", "Submitted"], rows.map((row) => [
    h("a", { href: detailUrl(row.code) }, row.title, h("div", { class: "muted small" }, row.code)),
    CATEGORY_LABEL[row.category], row.departmentName, priorityBadge(row.priority),
    h("div", { class: "btn-row" }, statusBadge(row.status), row.overdue && overdueBadge()), fmtDateTime(row.createdAt),
  ]), message);
}

function pager({ page: index, size, total }, filters) {
  if (total <= size) return null;
  return h("nav", { class: "pager", "aria-label": "Pagination" },
    index > 0 && link("Previous", pageUrl(page, { ...filters, page: index - 1 })),
    "Page " + (index + 1) + " of " + Math.ceil(total / size),
    (index + 1) * size < total && link("Next", pageUrl(page, { ...filters, page: index + 1 })));
}

function filters({ status = true, department = admin } = {}) {
  const attrs = (name) => ({ value: params.get(name) || "" });
  return [
    field("Search", "q", attrs("q")),
    field("Category", "category", attrs("category"), [["", "All categories"], ...options(CATEGORY_LABEL)]),
    status && field("Status", "status", attrs("status"), [["", "All statuses"], ...options(STATUS_LABEL)]),
    field("Priority", "priority", attrs("priority"), [["", "All priorities"], ...options(PRIORITY_LABEL)]),
    department && field("Department", "departmentId", attrs("departmentId"),
      [["", "All departments"], ["0", "Unassigned"], ...CONFIG.departments.map((d) => [d.id, d.name])]),
    field("From", "from", { type: "date", ...attrs("from") }),
    field("To", "to", { type: "date", ...attrs("to") }),
  ];
}

async function complaints(content) {
  const query = Object.fromEntries(params);
  if (page === "assign") query.departmentId = 0;
  if (page === "history" || page === "feedback") query.status = "RESOLVED";
  if (page === "update") query.status = query.status === "IN_PROGRESS" ? query.status : "PENDING";
  const result = await api(endpoint + "/complaints" + qs(query));
  content.append(...[panel("Filter complaints", form("Apply filters", filters({
    status: !["history", "feedback", "update"].includes(page), department: admin && page !== "assign",
  }), (data) => { location.href = pageUrl(page, { ...data, status: page === "update" ? query.status : data.status }); })),
  page === "update" && h("div", { class: "btn-row mt" },
    link("Pending", pageUrl(page, { ...query, status: "PENDING" })),
    link("In progress", pageUrl(page, { ...query, status: "IN_PROGRESS" }))),
  panel("Complaints", complaintTable(result.items, "No complaints match these filters."), pager(result, query))].filter(Boolean));
}

function summary(data) {
  const labels = { total: "Total", pending: "Pending", inProgress: "In progress", resolved: "Resolved", overdue: "Overdue" };
  return h("div", { class: "stat-grid" }, Object.entries(labels).map(([key, label]) =>
    h("div", { class: "glass stat" }, h("span", { class: "label" }, label), h("strong", { class: "value" }, data[key]))));
}

async function dashboard(content) {
  const data = await api(endpoint + "/dashboard");
  content.append(summary((data.stats || data).summary));
  if (!staff) content.append(h("div", { class: "btn-row mt" }, link("Submit complaint", pageUrl("submit"))));
  const groups = admin ? [["Needs assignment", data.needsAction], ["Overdue", data.overdueList]] :
    staff ? [["Department queue", data.queue], ["In progress", data.active]] :
      [["Recent complaints", data.recent], ["Awaiting feedback", data.awaitingFeedback]];
  for (const [title, rows] of groups) content.append(panel(title, complaintTable(rows)));
}

async function analytics(content) {
  const data = await api(endpoint + "/analytics" + qs({ from: params.get("from"), to: params.get("to") }));
  content.append(panel("Date range", form("Apply dates", ["from", "to"].map((name) =>
    field(name === "from" ? "From" : "To", name, { type: "date", value: params.get(name) })),
  (values) => { location.href = pageUrl(page, values); })),
  summary(data.summary),
  panel("By category", table(["Category", "Complaints"], data.byCategory.map((row) => [row.label, row.count]))),
  panel("Monthly activity", table(["Month", "Submitted", "Resolved"], data.monthly.map((row) => [row.label, row.submitted, row.resolved]))),
  panel("Department performance", table(["Department", "Assigned", "Resolved", "On time"], data.departments.map((row) =>
    [row.name, row.assigned, row.resolved, row.onTimeRate == null ? "—" : row.onTimeRate + "%"]))));
}

function submitComplaint(content) {
  const fields = [
    field("Title", "title", { required: true, minlength: 5, maxlength: 150 }),
    field("Category", "category", { required: true }, [["", "Select a category"], ...options(CATEGORY_LABEL)]),
    field("Location", "location", { required: true, minlength: 2, maxlength: 150 }),
    field("Description", "description", { rows: 6, required: true, minlength: 20, maxlength: 5000 }),
    field("Suggested department", "departmentId", {}, [["", "None"], ...CONFIG.departments.map((d) => [d.id, d.name])]),
    field("Hide my identity from department staff", "anonymous", { type: "checkbox", value: "true" }),
    fileField(),
  ];
  content.append(panel("New complaint", form("Submit complaint", fields, (_, payload) => {
    if (!payload.get("files")?.name) payload.delete("files");
    if (!payload.get("departmentId")) payload.delete("departmentId");
    return api(endpoint + "/complaints", { method: "POST", form: payload });
  }, (result) => { location.href = detailUrl(result.code); })));
}

async function complaint(content) {
  const id = params.get("id")?.trim();
  if (!id) { content.append(empty("Select a complaint to view its details."), link("Complaints", pageUrl("complaints"))); return; }
  const url = "/api/complaints/" + encodeURIComponent(id);
  const render = async () => {
    const c = await api(url);
    const action = endpoint + "/complaints/" + encodeURIComponent(c.code);
    const panels = [
      panel(c.title, h("div", { class: "btn-row" }, c.code, statusBadge(c.status), priorityBadge(c.priority), c.overdue && overdueBadge()),
        h("p", { class: "desc" }, c.description), h("dl", { class: "kv" },
          [["Category", c.categoryLabel], ["Location", c.location], ["Department", c.department?.name],
            ["Suggested department", c.suggestedDepartment?.name], ["Student", c.student?.name],
            ["Submitted", fmtDateTime(c.createdAt)], ["Due", fmtDateTime(c.dueAt)]].map(([key, value]) =>
            [h("dt", {}, key), h("dd", {}, value || "—")]))),
      panel("Attachments", c.attachments.length ? h("div", { class: "files" }, c.attachments.map((file) =>
        h("a", { class: "file-chip", href: "/api/attachments/" + file.id }, file.originalName))) : empty("No attachments.")),
      panel("History", h("ol", { class: "history" }, c.history.map((item) =>
        h("li", {}, item.message, h("div", { class: "h-meta" }, fmtDateTime(item.at)))))),
    ];
    if (c.resolutionNotes) panels.push(panel("Resolution notes", h("p", { class: "notes" }, c.resolutionNotes)));
    if (c.feedback) panels.push(panel("Feedback", h("p", {}, c.feedback.rating + "/5"), h("p", {}, c.feedback.comment)));
    if (!staff && c.status === "RESOLVED" && !c.feedback) {
      panels.push(panel("Leave feedback", form("Send feedback", [
        field("Rating", "rating", { required: true }, [1, 2, 3, 4, 5].map((n) => [n, n + "/5"])),
        textarea("Comment", "comment", 1000),
      ], (data) => post(action + "/feedback", { ...data, rating: Number(data.rating) }), render)));
    }
    if (staff) {
      const next = c.status === "IN_PROGRESS" ? "RESOLVED" : "IN_PROGRESS";
      if (c.status !== "RESOLVED" || admin) panels.push(panel("Update status", form(STATUS_LABEL[next], [
        textarea("Status note", "note", 2000, next === "RESOLVED"),
      ], (data) => post(action + "/status", { ...data, status: next }), render)));
      panels.push(panel("Add a note", form("Add note", [textarea("Note", "note", 2000, true)],
        (data) => post(action + "/notes", data), render)));
    }
    if (admin) {
      panels.push(
        panel("Review complaint", form("Mark reviewed", [], () => post(action + "/review"), render)),
        panel("Department assignment", form("Assign department", [
          field("Department", "departmentId", { required: true, value: c.department?.id },
            [["", "Select a department"], ...CONFIG.departments.map((d) => [d.id, d.name])]),
          textarea("Assignment note", "note", 500),
        ], (data) => post(action + "/assign", { ...data, departmentId: Number(data.departmentId) }), render)),
        panel("Priority", form("Save priority", [field("Priority", "priority", { value: c.priority }, options(PRIORITY_LABEL))],
          (data) => post(action + "/priority", data), render)));
    }
    if (staff || c.status !== "RESOLVED") panels.push(panel("Upload evidence", form("Upload files", [fileField(true)],
      (_, payload) => api(url + "/files", { method: "POST", form: payload }), render)));
    content.replaceChildren(link("Complaints", pageUrl("complaints")), ...panels);
  };
  await render();
}

function profile(content, me) {
  if (me.mustChangePassword) content.append(h("p", { class: "alert alert-info" }, "Set a new password to continue."));
  else content.append(panel("Profile", h("p", {}, me.email), me.registerNumber && h("p", {}, me.registerNumber),
    form("Save profile", [
      field("Full name", "fullName", { value: me.fullName, required: true, minlength: 2, maxlength: 120 }),
      field("Phone", "phone", { value: me.phone, type: "tel", maxlength: 16 }),
      !staff && field("Academic department", "academicDepartment", { value: me.academicDepartment, maxlength: 120 }),
    ], (data) => post("/api/me/profile", data, "PUT"), () => location.reload())));
  content.append(panel("Change password", form("Change password", [
    password("Current password", "currentPassword", "current-password"),
    password("New password", "newPassword", "new-password"),
  ], (data) => post("/api/me/password", data), () => { location.href = pageUrl("dashboard"); })));
  if (admin && !me.mustChangePassword) content.append(adminPages.createAdmin());
}

function track(content) {
  const result = h("div", { "aria-live": "polite" });
  content.append(panel("Track by complaint ID", form("Track complaint", [
    field("Complaint ID", "id", { required: true, placeholder: "CMP-2026-00001" }),
  ], ({ id }) => {
    result.replaceChildren();
    return api("/api/public/track/" + encodeURIComponent(id.trim()));
  }, (data) => result.replaceChildren(renderTrack(data))), result));
}

function reports(content) {
  content.append(panel("Filter reports", form("Apply filters", filters(), (data) => { location.href = pageUrl(page, data); })),
    panel("Download", h("div", { class: "btn-row" },
      link("Download CSV", endpoint + "/reports/complaints.csv" + location.search),
      link("Download PDF", endpoint + "/reports/complaints.pdf" + location.search))));
}

const pages = {
  dashboard: ["Dashboard", dashboard], submit: ["Submit complaint", submitComplaint], complaint: ["Complaint details", complaint],
  complaints: [staff ? "Complaints" : "My complaints", complaints], track: ["Track complaint", track],
  notifications: ["Notifications", (content) => renderNotifications(content, base)],
  profile: ["Profile", profile], settings: ["Settings", profile], assign: ["Assign complaints", complaints],
  history: ["Resolution history", complaints], update: ["Update status", complaints], analytics: ["Analytics", analytics],
  reports: ["Reports", reports], students: ["Students", adminPages.students], departments: ["Departments", adminPages.departments],
  feedback: ["Feedback", admin ? (content) => adminPages.feedback(content, detailUrl) : complaints],
};
const [title, render] = pages[page];
boot(role, page, title, render);
