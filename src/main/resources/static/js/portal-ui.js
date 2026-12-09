import { api, ApiError, busy, empty, fieldErrors, h, passwordIssue, showError, toast } from "./lib.js";

export const panel = (title, ...children) => h("section", { class: "glass panel stack" }, h("h2", {}, title), children);
export const link = (label, href) => h("a", { class: "btn", href }, label);
export const choices = (values) => values.map(([value, label]) => h("option", { value }, label));
export const options = (labels) => Object.entries(labels);

export function field(label, name, attrs = {}, values) {
  const { value, hint, ...props } = attrs;
  const tag = values ? "select" : props.rows ? "textarea" : "input";
  const input = h(tag, { name, ...props }, values && choices(values));
  if (value != null) input.value = value;
  return h("label", { class: "field" }, label, input, hint && h("span", { class: "hint" }, hint), h("span", { class: "error" }));
}

export function form(label, fields, submit, after) {
  const button = h("button", { class: "btn btn-primary", type: "submit" }, label);
  const message = h("div", { hidden: true });
  const el = h("form", { class: "stack" }, fields, message, button);
  el.addEventListener("submit", async (event) => {
    event.preventDefault();
    message.hidden = true;
    fieldErrors(el, null);
    busy(button, true);
    const payload = new FormData(el);
    try {
      const data = Object.fromEntries(payload);
      const issues = {};
      for (const input of el.querySelectorAll('[autocomplete="new-password"]')) {
        const issue = passwordIssue(input.value);
        if (issue) issues[input.name] = issue;
      }
      if (Object.keys(issues).length) {
        throw new ApiError(400, { message: "Check the highlighted password fields.", fields: issues });
      }
      const result = await submit(data, payload);
      if (result?.message) toast(result.message);
      await after?.(result);
    } catch (error) {
      fieldErrors(el, error);
      showError(message, error);
    } finally {
      busy(button, false);
    }
  });
  return el;
}

export const post = (path, body, method = "POST") => api(path, { method, body });
export const textarea = (label, name, maxLength, required = false) =>
  field(label, name, { rows: 4, maxlength: maxLength, required });
export const password = (label, name, autocomplete) =>
  field(label, name, {
    type: "password", required: true, maxlength: 200, autocomplete,
    hint: autocomplete === "new-password" ? "At least 10 characters with a letter and a number." : undefined,
  });

export function table(headers, rows, emptyMessage = "No records found.") {
  if (!rows.length) return empty(emptyMessage);
  return h("div", { class: "table-wrap" }, h("table", {},
    h("thead", {}, h("tr", {}, headers.map((name) => h("th", { scope: "col" }, name)))),
    h("tbody", {}, rows.map((row) => h("tr", {}, row.map((cell) => h("td", {}, cell ?? "—")))))));
}
