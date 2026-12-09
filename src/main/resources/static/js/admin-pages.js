import { api, fmtDateTime, h, qs } from "./lib.js";
import { field, form, link, panel, password, post, table } from "./portal-ui.js";

const root = "/api/admin";

function accountFields() {
  return [
    field("Full name", "fullName", { required: true, minlength: 2, maxlength: 120 }),
    field("Email", "email", { type: "email", required: true, maxlength: 190 }),
    password("Temporary password", "temporaryPassword", "new-password"),
  ];
}

function accountToggle(user, path, refresh) {
  return form(user.enabled ? "Disable" : "Enable", [],
    () => post(path, { enabled: !user.enabled }), refresh);
}

function departmentFields(department = {}) {
  return [
    field("Name", "name", { required: true, maxlength: 120, value: department.name }),
    field("Code", "code", { required: true, pattern: "[A-Za-z0-9_\\-]{2,20}", value: department.code }),
    field("Contact email", "contactEmail", { type: "email", maxlength: 190, value: department.contactEmail }),
    field("Description", "description", { rows: 3, maxlength: 500, value: department.description }),
    field("Status", "active", { value: String(department.active ?? true) }, [["true", "Active"], ["false", "Inactive"]]),
  ];
}

function saveDepartment(path, data, method) {
  return post(path, { ...data, active: data.active === "true" }, method);
}

export const adminPages = {
  createAdmin() {
    const create = form("Create administrator", accountFields(),
      (data) => post(root + "/admins", data), () => create.reset());
    return panel("Create administrator", create);
  },

  async students(content) {
    const params = new URLSearchParams(location.search);
    const q = params.get("q") || "";
    const path = root + "/students" + qs({ q, page: params.get("page") });
    const render = async () => {
      const { items, total, page, size } = await api(path);
      const create = form("Create student", [h("div", { class: "grid-2" },
        field("Full name", "fullName", { required: true, minlength: 2, maxlength: 120 }),
        field("Register number", "registerNumber", {
          required: true, pattern: "[A-Za-z0-9\\/\\-]{4,30}", maxlength: 30,
          hint: "4–30 letters, digits, slashes or hyphens.",
        }),
        field("Department / programme", "department", { required: true, maxlength: 120 }),
        field("Email", "email", { type: "email", required: true, maxlength: 190 }),
        field("Phone number", "phone", {
          type: "tel", required: true, maxlength: 32, hint: "10–15 digits, with optional formatting.",
        }),
        password("Temporary password", "temporaryPassword", "new-password"),
      )], (data) => post(root + "/students", data), async () => {
        create.reset();
        await render();
      });
      content.replaceChildren(
        panel("New student account",
          h("p", { class: "muted" }, "The student can sign in with their email or register number and must set a new password on first sign-in."),
          create),
        panel("Search students", form("Search", [field("Name, email or register number", "q", { value: q })],
          (data) => { location.href = "/admin/students.html" + qs(data); })),
        panel("Student accounts", table(["Name", "Register number", "Email", "Complaints", "Status", "Action"],
          items.map((user) => [user.fullName, user.registerNumber, user.email, user.complaints,
            user.enabled ? "Enabled" : "Disabled", accountToggle(user, root + "/students/" + user.id + "/enabled", render)])),
        h("nav", { class: "pager", "aria-label": "Pagination" }, total + " accounts",
          page > 0 && link("Previous", "/admin/students.html" + qs({ q, page: page - 1 })),
          (page + 1) * size < total && link("Next", "/admin/students.html" + qs({ q, page: page + 1 })))));
    };
    await render();
  },

  async departments(content) {
    const selected = new URLSearchParams(location.search).get("id");
    const path = root + "/departments";
    const render = async () => {
      const departments = await api(path);
      const department = departments.find((item) => String(item.id) === selected);
      const list = panel("Departments", table(["Name", "Code", "Status", "Staff"], departments.map((d) => [
        h("a", { href: "/admin/departments.html" + qs({ id: d.id }) }, d.name),
        d.code, d.active ? "Active" : "Inactive", d.staff,
      ])));
      if (!department) {
        content.replaceChildren(list, panel("New department", form("Create department", departmentFields(),
          (data) => saveDepartment(path, data, "POST"),
          (result) => { location.href = "/admin/departments.html" + qs({ id: result.id }); })));
        return;
      }
      const endpoint = path + "/" + department.id;
      const staff = await api(endpoint + "/staff");
      content.replaceChildren(list, panel(department.name,
        form("Save department", departmentFields(department), (data) => saveDepartment(endpoint, data, "PUT"), render)),
      panel("Staff accounts", table(["Name", "Email", "Status", "Last sign-in", "Action"], staff.map((user) => [
        user.fullName, user.email, user.enabled ? "Enabled" : "Disabled", fmtDateTime(user.lastLoginAt),
        accountToggle(user, root + "/staff/" + user.id + "/enabled", render),
      ]))),
      panel("New staff account", form("Create staff account", [
        ...accountFields(), field("Phone", "phone", { type: "tel", maxlength: 16 }),
      ], (data) => post(endpoint + "/staff", data), render)));
    };
    await render();
  },

  async feedback(content, detailUrl) {
    const rating = new URLSearchParams(location.search).get("rating");
    const feedback = await api(root + "/feedback" + qs({ rating }));
    content.append(panel("Filter feedback", form("Apply filter", [
      field("Rating", "rating", { value: rating }, [["", "All ratings"], ...[1, 2, 3, 4, 5].map((n) => [n, n + "/5"])]),
    ], (data) => { location.href = "/admin/feedback.html" + qs(data); })),
    panel("Student feedback", table(["Complaint", "Student", "Rating", "Comment", "Date"], feedback.map((row) => [
      h("a", { href: detailUrl(row.code) }, row.title), row.student, row.rating + "/5", row.comment, fmtDateTime(row.createdAt),
    ]))));
  },
};
