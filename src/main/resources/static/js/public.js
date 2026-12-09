// Public site: nav, theme, config-driven text, public tracker, login and registration forms.
import { api, h, $, hydrateIcons, bindThemeToggles,
  showError, fieldErrors, busy, safeNext, ApiError, passwordIssue } from "./lib.js";

import { renderTrack } from "./tracker.js";

hydrateIcons();
bindThemeToggles();
document.querySelectorAll("[data-year]").forEach((e) => (e.textContent = new Date().getFullYear()));

const toggle = $(".nav-toggle");
if (toggle) toggle.addEventListener("click", () => {
  const open = $("#nav-links").classList.toggle("open");
  toggle.setAttribute("aria-expanded", String(open));
});

api("/api/public/config").then((c) => {
  document.querySelectorAll("[data-campus-name]").forEach((e) => (e.textContent = c.campusName));
  const banner = $("[data-demo-banner]");
  if (banner && c.demoMode) banner.hidden = false;
  const demoNote = $("#demo-login-note");
  if (demoNote && c.demoMode) {
    const role = $("#login-form").dataset.portal.toLowerCase();
    demoNote.replaceChildren("Demo email: ", h("strong", {}, `demo.${role}@campus.example`),
      ". Use the demo password supplied for this preview.");
    demoNote.hidden = false;
  }
  const mail = $("#contact-mail");
  if (mail) {
    if (c.supportEmail) { mail.href = `mailto:${c.supportEmail}`; mail.querySelector("span").textContent = c.supportEmail; mail.hidden = false; }
    else $("#contact-none").hidden = false;
  }
}).catch(() => {
  const fallback = $("#contact-none");
  if (fallback) fallback.hidden = false;
});

// ---------- public tracker ----------
const trackBtn = $("#track-btn");
if (trackBtn) {
  const input = $("#track-code"), out = $("#track-result");
  const params = new URLSearchParams(location.search);
  if (params.get("track")) { input.value = params.get("track"); setTimeout(run, 0); }
  trackBtn.addEventListener("click", run);
  input.addEventListener("keydown", (e) => { if (e.key === "Enter") run(); });
  async function run() {
    const code = input.value.trim().toUpperCase();
    if (!/^CMP-\d{4}-\d{5,}$/.test(code)) {
      input.setAttribute("aria-invalid", "true");
      out.replaceChildren(h("div", { class: "alert alert-error", role: "alert" }, "Complaint IDs look like CMP-2026-00001."));
      return;
    }
    input.removeAttribute("aria-invalid");
    busy(trackBtn, true, "Checking…");
    try {
      const t = await api(`/api/public/track/${encodeURIComponent(code)}`);
      out.replaceChildren(renderTrack(t));
    } catch (e) {
      out.replaceChildren(h("div", { class: "alert alert-error", role: "alert" },
        e instanceof ApiError && e.status === 404 ? "No complaint found with that ID." : (e.message || "Lookup failed.")));
    } finally { busy(trackBtn, false); }
  }
}
// ---------- login ----------
const loginForm = $("#login-form");
if (loginForm) {
  const msg = $("#form-msg");
  const portal = loginForm.dataset.portal;
  const home = { STUDENT: "/student/dashboard.html", ADMIN: "/admin/dashboard.html", DEPARTMENT: "/department/dashboard.html" }[portal];
  const prefix = { STUDENT: "/student/", ADMIN: "/admin/", DEPARTMENT: "/department/" }[portal];
  const params = new URLSearchParams(location.search);
  if (params.get("registered")) { msg.replaceChildren(h("div", { class: "alert alert-ok" }, "Account created. Please sign in.")); msg.hidden = false; }
  if (params.get("expired")) { msg.replaceChildren(h("div", { class: "alert alert-info" }, "Please sign in to continue.")); msg.hidden = false; }
  function continueToPortal(me) {
    const accountPage = portal === "DEPARTMENT" ? "profile" : "settings";
    const destination = me.mustChangePassword
      ? `${prefix}${accountPage}.html?changePassword=1`
      : safeNext(params.get("next"), home, prefix);
    location.replace(destination);
  }
  api("/api/auth/me").then((me) => { if (me.authenticated && me.role === portal) continueToPortal(me); }).catch(() => {});
  loginForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    const btn = loginForm.querySelector("button[type=submit]");
    const identifier = loginForm.identifier.value.trim(), password = loginForm.password.value;
    if (!identifier || !password) { showError(msg, new ApiError(400, { message: "Enter your sign-in details." })); return; }
    busy(btn, true, "Signing in…");
    try {
      const me = await api("/api/auth/login", { method: "POST", body: { identifier, password, portal } });
      continueToPortal(me);
    } catch (err) {
      const guidance = portal === "STUDENT"
        ? "Check your email or register number and password. Create a student account if you haven’t registered."
        : "Check the email and password issued for this portal. Ask your campus administrator if you need new credentials.";
      showError(msg, err instanceof ApiError && err.body.error === "INVALID_CREDENTIALS"
        ? new ApiError(401, { message: guidance }) : err);
      loginForm.password.value = "";
      loginForm.password.focus();
    } finally { busy(btn, false); }
  });
}

// ---------- registration ----------
const regForm = $("#register-form");
if (regForm) {
  const msg = $("#form-msg");
  regForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    const data = Object.fromEntries(new FormData(regForm).entries());
    for (const k of Object.keys(data)) if (typeof data[k] === "string" && !k.toLowerCase().includes("password")) data[k] = data[k].trim();
    const local = {};
    if (data.password !== data.confirmPassword) local.confirmPassword = "Passwords do not match";
    const issue = passwordIssue(data.password);
    if (issue) local.password = issue;
    if (!/^\+?[0-9 ()-]+$/.test(data.phone) || !/^\+?\d{10,15}$/.test(data.phone.replace(/[ ()-]/g, ""))) {
      local.phone = "Enter a phone number with 10–15 digits.";
    }
    for (const el of regForm.elements) if (el.name && !el.checkValidity() && !local[el.name]) local[el.name] = el.validationMessage;
    if (Object.keys(local).length) {
      fieldErrors(regForm, { body: { fields: local } });
      showError(msg, new ApiError(400, { message: "Please fix the highlighted fields." }));
      regForm.querySelector("[aria-invalid=true]")?.focus();
      return;
    }
    const btn = regForm.querySelector("button[type=submit]");
    busy(btn, true, "Creating account…");
    try {
      await api("/api/auth/register", { method: "POST", body: data });
      location.href = "/student-login.html?registered=1";
    } catch (err) {
      fieldErrors(regForm, err);
      showError(msg, err);
    } finally { busy(btn, false); }
  });
}
