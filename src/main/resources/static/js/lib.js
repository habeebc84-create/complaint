// Shared helpers: API client (session + CSRF), safe DOM building, icons, formatting, toasts, theme.
import { ICONS } from "./icons.js";

document.documentElement.classList.add("js");

// ---------- theme (light default, remembered per device) ----------
const THEME_KEY = "cc-theme";
export function applyTheme(t) {
  document.documentElement.dataset.theme = t;
  try { localStorage.setItem(THEME_KEY, t); } catch { /* storage disabled */ }
  document.querySelectorAll("[data-theme-toggle]").forEach((b) => {
    b.replaceChildren(icon(t === "dark" ? "sun" : "moon"));
    b.setAttribute("aria-label", t === "dark" ? "Switch to light theme" : "Switch to dark theme");
  });
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.setAttribute("content", t === "dark" ? "#19231f" : "#f5f4ee");
  document.dispatchEvent(new CustomEvent("themechange"));
}
export function currentTheme() { return document.documentElement.dataset.theme || "light"; }
(function initTheme() {
  let t = "light";
  try { t = localStorage.getItem(THEME_KEY) || "light"; } catch { /* ignore */ }
  document.documentElement.dataset.theme = t;
})();
export function bindThemeToggles() {
  document.querySelectorAll("[data-theme-toggle]").forEach((b) => {
    if (b.dataset.bound) return;
    b.dataset.bound = "1";
    b.addEventListener("click", () => applyTheme(currentTheme() === "dark" ? "light" : "dark"));
  });
  applyTheme(currentTheme());
}

// ---------- DOM ----------
/** h("div", {class:"x", onclick: fn}, child, "text") — text is always inserted as text, never HTML. */
export function h(tag, attrs = {}, ...children) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v === null || v === undefined || v === false) continue;
    if (k.startsWith("on") && typeof v === "function") el.addEventListener(k.slice(2), v);
    else if (k === "class") el.className = v;
    else if (k === "style") el.style.cssText = v; // CSSOM is allowed under CSP style-src 'self'
    else if (k === "value") el.value = v;
    else if (k === "dataset") Object.assign(el.dataset, v);
    else if (v === true) el.setAttribute(k, "");
    else el.setAttribute(k, String(v));
  }
  append(el, children);
  return el;
}
function append(el, children) {
  for (const c of children.flat(Infinity)) {
    if (c === null || c === undefined || c === false) continue;
    el.append(c instanceof Node ? c : document.createTextNode(String(c)));
  }
}
const SVGNS = "http://www.w3.org/2000/svg";
export function icon(name, cls = "icon") {
  const svg = document.createElementNS(SVGNS, "svg");
  svg.setAttribute("viewBox", "0 0 24 24");
  svg.setAttribute("fill", "none");
  svg.setAttribute("stroke", "currentColor");
  svg.setAttribute("stroke-width", "2");
  svg.setAttribute("stroke-linecap", "round");
  svg.setAttribute("stroke-linejoin", "round");
  svg.setAttribute("aria-hidden", "true");
  svg.setAttribute("class", cls);
  for (const [tag, attrs] of ICONS[name] || []) {
    const n = document.createElementNS(SVGNS, tag);
    for (const [k, v] of Object.entries(attrs)) n.setAttribute(k, v);
    svg.append(n);
  }
  return svg;
}
/** Replace <i data-icon="name"></i> placeholders in static HTML. */
export function hydrateIcons(root = document) {
  root.querySelectorAll("i[data-icon]").forEach((i) => i.replaceWith(icon(i.dataset.icon, i.className || "icon")));
}
export const $ = (s, r = document) => r.querySelector(s);
export const $$ = (s, r = document) => [...r.querySelectorAll(s)];

// ---------- API ----------
function csrfToken() {
  const m = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return m ? decodeURIComponent(m[1]) : null;
}
let csrfReady = null;
async function ensureCsrf() {
  if (csrfToken()) return;
  csrfReady ??= api("/api/auth/csrf")
    .finally(() => { csrfReady = null; });
  await csrfReady;
}
/** Plain-language fallback so users never see a raw "Request failed (404)". */
export const BACKEND_OFFLINE_FORM_MSG = "The server isn't connected yet — sign-up and login will work as soon as it's live.";
export function friendlyStatus(status) {
  if (status === 0) return "Network error. Check your connection and try again.";
  if (status === 400 || status === 422) return "Please check the details you entered and try again.";
  if (status === 401) return "Your sign-in details are incorrect, or your session has expired. Please sign in again.";
  if (status === 403) return "You don't have permission to do that.";
  if (status === 409) return "This already exists. Please check the details and try again.";
  if (status === 413) return "That file is too large. Each file can be up to 5 MB.";
  if (status === 429) return "Too many attempts. Please wait a minute and try again.";
  if (status === 404 || status === 405 || status >= 500) return BACKEND_OFFLINE_FORM_MSG;
  return "Something went wrong. Please try again.";
}
export class ApiError extends Error {
  constructor(status, body) {
    super((body && body.message) || friendlyStatus(status));
    this.status = status;
    this.body = body || {};
  }
}
export async function api(path, { method = "GET", body, form, raw } = {}) {
  const headers = { Accept: "application/json" };
  if (method !== "GET") {
    await ensureCsrf();
    const t = csrfToken();
    if (t) headers["X-XSRF-TOKEN"] = t;
  }
  let payload;
  if (form) payload = form;
  else if (body !== undefined) { headers["Content-Type"] = "application/json"; payload = JSON.stringify(body); }
  let res;
  try {
    res = await fetch(path, { method, headers, body: payload, credentials: "same-origin", cache: "no-store" });
  } catch {
    throw new ApiError(0, { error: "NETWORK", message: "Network error. Check your connection and try again." });
  }
  // A static host (e.g. Vercel before the Java server is connected) answers /api with an HTML
  // page or a bare 404/405. Treat anything that is not our JSON API as "backend not connected".
  const ctype = res.headers.get("content-type") || "";
  const isApi = ctype.includes("application/json") || ctype.includes("application/pdf") || ctype.includes("text/csv")
    || ctype.includes("octet-stream") || ctype.startsWith("image/") || res.status === 204;
  if (!isApi && (path.startsWith("/api/") || !res.ok)) {
    showBackendOffline();
    throw new ApiError(503, { error: "BACKEND_OFFLINE", message: BACKEND_OFFLINE_MSG });
  }
  if (raw) { if (!res.ok) throw new ApiError(res.status, await res.json().catch(() => null)); return res; }
  const data = res.status === 204 ? null : await res.json().catch(() => null);
  if (!res.ok) {
    if (res.status === 403 && data && data.error === "PASSWORD_CHANGE_REQUIRED" && !location.pathname.endsWith("/settings.html") && !location.pathname.endsWith("/profile.html")) {
      const base = location.pathname.split("/")[1];
      location.href = `/${base}/${base === "department" ? "profile" : "settings"}.html?changePassword=1`;
    }
    throw new ApiError(res.status, data);
  }
  if (res.status !== 204 && data === null) throw new ApiError(res.status, { message: "The server returned an unexpected response." });
  return data;
}
export const BACKEND_OFFLINE_MSG = "The complaint server is unavailable. Sign-in, registration, and tracking require a connection to the server.";
export function showBackendOffline() {
  if (document.querySelector("[data-backend-offline]")) return;
  const b = h("div", { class: "demo-banner offline-banner", role: "alert", "data-backend-offline": true }, BACKEND_OFFLINE_MSG);
  document.body.prepend(b);
}
export function isBackendOffline(err) { return err instanceof ApiError && err.body && err.body.error === "BACKEND_OFFLINE"; }

export function qs(params) {
  const u = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) if (v !== "" && v !== null && v !== undefined) u.set(k, v);
  const s = u.toString();
  return s ? `?${s}` : "";
}

// ---------- formatting ----------
const dtf = new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" });
const df = new Intl.DateTimeFormat(undefined, { dateStyle: "medium" });
export const fmtDateTime = (s) => (s ? dtf.format(new Date(s)) : "—");
export const fmtDate = (s) => (s ? df.format(new Date(s)) : "—");
export function timeAgo(s) {
  if (!s) return "";
  const sec = Math.round((Date.now() - new Date(s).getTime()) / 1000);
  const rtf = new Intl.RelativeTimeFormat(undefined, { numeric: "auto" });
  const units = [["year", 31536000], ["month", 2592000], ["week", 604800], ["day", 86400], ["hour", 3600], ["minute", 60]];
  for (const [u, n] of units) if (Math.abs(sec) >= n) return rtf.format(-Math.round(sec / n), u);
  return "just now";
}
export function dueText(due, status) {
  if (!due || status === "RESOLVED") return "";
  const hrs = Math.round((new Date(due).getTime() - Date.now()) / 3600000);
  if (hrs < 0) return `Overdue by ${fmtDuration(-hrs)}`;
  return `Due in ${fmtDuration(hrs)}`;
}
function fmtDuration(hrs) { return hrs >= 48 ? `${Math.round(hrs / 24)} days` : `${hrs} h`; }
export const STATUS_LABEL = { PENDING: "Pending", IN_PROGRESS: "In Progress", RESOLVED: "Resolved" };
export const PRIORITY_LABEL = { LOW: "Low", MEDIUM: "Medium", HIGH: "High", CRITICAL: "Critical" };
export const CATEGORY_LABEL = {
  CLASSROOM: "Classroom Issues", LABORATORY: "Laboratory Issues", HOSTEL: "Hostel Issues", LIBRARY: "Library Issues",
  INTERNET_WIFI: "Internet and Wi-Fi", ELECTRICAL: "Electrical Problems", WATER_SUPPLY: "Water Supply", SANITATION: "Sanitation",
  TRANSPORTATION: "Transportation", INFRASTRUCTURE: "Infrastructure", OTHER: "Other",
};
export const CATEGORY_ICON = {
  CLASSROOM: "school", LABORATORY: "flask-conical", HOSTEL: "bed-double", LIBRARY: "library", INTERNET_WIFI: "wifi",
  ELECTRICAL: "zap", WATER_SUPPLY: "droplets", SANITATION: "sparkles", TRANSPORTATION: "bus", INFRASTRUCTURE: "construction", OTHER: "help-circle",
};
export const statusBadge = (s) => h("span", { class: `badge b-${s.toLowerCase()}` }, STATUS_LABEL[s] || s);
export const priorityBadge = (p) => h("span", { class: `badge b-${p.toLowerCase()}` }, PRIORITY_LABEL[p] || p);
export const overdueBadge = () => h("span", { class: "badge b-overdue", title: "Past its service-level target" }, "Overdue");

// ---------- feedback UI ----------
export function toast(message, kind = "ok") {
  let box = $(".toasts");
  if (!box) { box = h("div", { class: "toasts", role: "status", "aria-live": "polite" }); document.body.append(box); }
  const t = h("div", { class: `toast ${kind}` }, icon(kind === "ok" ? "check-circle-2" : "alert-triangle"), h("span", {}, message));
  box.append(t);
  setTimeout(() => t.remove(), 4500);
}
export function showError(container, err) {
  let msg = err instanceof ApiError ? err.message : "Network error. Check your connection and try again.";
  if (isBackendOffline(err)) msg = BACKEND_OFFLINE_FORM_MSG;
  if (container) { container.replaceChildren(h("div", { class: "alert alert-error", role: "alert" }, msg)); container.hidden = false; }
  return msg;
}
/** Apply server-side field errors to a form's inputs (aria-invalid + message). */
export function fieldErrors(form, err) {
  $$("[aria-invalid]", form).forEach((i) => i.removeAttribute("aria-invalid"));
  $$(".error", form).forEach((e) => (e.textContent = ""));
  const fields = (err && err.body && err.body.fields) || {};
  for (const [name, msg] of Object.entries(fields)) {
    const input = form.elements[name];
    if (!input) continue;
    input.setAttribute("aria-invalid", "true");
    const e = input.closest(".field")?.querySelector(".error");
    if (e) e.textContent = msg;
  }
}
export function busy(btn, on, label = "Working…") {
  if (!btn) return;
  if (on) { btn.dataset.label = btn.textContent; btn.disabled = true; btn.textContent = label; }
  else { btn.disabled = false; if (btn.dataset.label) btn.textContent = btn.dataset.label; }
}
export function empty(text, iconName = "inbox") {
  return h("div", { class: "empty" }, icon(iconName, "icon icon-lg"), h("p", {}, text));
}
export function confirmDialog(title, message, okLabel = "Confirm") {
  return new Promise((resolve) => {
    const d = h("dialog", { "aria-labelledby": "cd-title" },
      h("h2", { id: "cd-title" }, title), h("p", { class: "muted" }, message),
      h("div", { class: "btn-row", style: "justify-content:flex-end" },
        h("button", { class: "btn btn-ghost", onclick: () => { d.close(); resolve(false); } }, "Cancel"),
        h("button", { class: "btn btn-primary", onclick: () => { d.close(); resolve(true); } }, okLabel)));
    d.addEventListener("close", () => d.remove());
    document.body.append(d);
    d.showModal();
  });
}

/** Count-up animation for dashboard numbers (instant when reduced motion is preferred). */
export function countUp(el, value) {
  const n = Number(value);
  if (!Number.isFinite(n) || matchMedia("(prefers-reduced-motion: reduce)").matches) { el.textContent = value ?? "—"; return; }
  const start = performance.now(), dur = 700, dec = Number.isInteger(n) ? 0 : 1;
  const step = (t) => {
    const p = Math.min(1, (t - start) / dur), e = 1 - Math.pow(1 - p, 3);
    el.textContent = (n * e).toFixed(dec);
    if (p < 1) requestAnimationFrame(step);
  };
  requestAnimationFrame(step);
}

export function passwordIssue(value) {
  if (value.length < 10) return "Use at least 10 characters.";
  if (new TextEncoder().encode(value).length > 72) return "Use a shorter password (72 UTF-8 bytes maximum).";
  if (!/[A-Za-z]/.test(value) || !/\d/.test(value)) return "Include a letter and a number.";
  return null;
}

export function safeNext(next, fallback, prefix) {
  if (!next?.startsWith("/")) return fallback;
  try {
    const url = new URL(next, location.origin);
    if (url.origin === location.origin && url.pathname.startsWith(prefix)) {
      return url.pathname + url.search + url.hash;
    }
  } catch { /* invalid destination */ }
  return fallback;
}
