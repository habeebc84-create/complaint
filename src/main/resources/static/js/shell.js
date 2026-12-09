// Portal shell: auth guard, sidebar, top bar, notification bell, sign-out.
import { api, h, icon, bindThemeToggles, toast, timeAgo, isBackendOffline, BACKEND_OFFLINE_MSG } from "./lib.js";

const NAV = {
  STUDENT: {
    base: "/student", login: "/student-login.html", label: "Student Portal",
    items: [
      ["dashboard", "Dashboard", "layout-dashboard"], ["submit", "Submit complaint", "file-plus-2"],
      ["complaints", "My complaints", "list"], ["track", "Track complaint", "search"],
      ["notifications", "Notifications", "bell"], ["feedback", "Feedback", "message-square-heart"],
      ["profile", "Profile", "user"], ["settings", "Settings", "settings"],
    ],
  },
  ADMIN: {
    base: "/admin", login: "/admin-login.html", label: "Admin Console",
    items: [
      ["dashboard", "Dashboard", "layout-dashboard"], ["complaints", "All complaints", "list"],
      ["assign", "Assign complaints", "clipboard-check"], ["students", "Students", "users"],
      ["departments", "Departments", "building-2"], ["analytics", "Analytics", "bar-chart-3"],
      ["reports", "Reports", "file-text"], ["feedback", "Feedback", "message-square-heart"],
      ["notifications", "Notifications", "bell"], ["settings", "Settings", "settings"],
    ],
  },
  DEPARTMENT: {
    base: "/department", login: "/department-login.html", label: "Department Portal",
    items: [
      ["dashboard", "Dashboard", "layout-dashboard"], ["complaints", "Assigned complaints", "inbox"],
      ["update", "Update status", "refresh-cw"], ["history", "Resolution history", "history"],
      ["analytics", "Department analytics", "bar-chart-3"], ["notifications", "Notifications", "bell"],
      ["profile", "Profile", "user"],
    ],
  },
};

export let ME = null;
export let CONFIG = null;

/** Boots a portal page: verifies the session/role, renders the shell, then calls render(content). */
export async function boot(role, pageKey, title, render) {
  const nav = NAV[role];
  let me;
  try {
    [me, CONFIG] = await Promise.all([api("/api/auth/me"), api("/api/public/config")]);
  } catch (e) {
    const offline = isBackendOffline(e);
    document.body.replaceChildren(h("div", { class: "auth-wrap" }, h("div", { class: "glass card auth-card", role: "alert" },
      h("h1", {}, offline ? "Server not connected yet" : "Could not reach the server"),
      h("p", { class: "muted" }, offline ? BACKEND_OFFLINE_MSG : "Please check your connection and refresh the page."),
      h("div", { class: "btn-row mt" }, h("a", { class: "btn btn-primary", href: "/" }, "Back to home"),
        h("button", { class: "btn btn-ghost", onclick: () => location.reload() }, "Retry")))));
    return;
  }
  if (!me.authenticated || me.role !== role) {
    location.replace(`${nav.login}?next=${encodeURIComponent(location.pathname + location.search)}`);
    return;
  }
  const accountPage = role === "DEPARTMENT" ? "profile" : "settings";
  if (me.mustChangePassword && pageKey !== accountPage) {
    location.replace(`${nav.base}/${accountPage}.html?changePassword=1`);
    return;
  }
  ME = me;
  const content = h("main", { class: "content", id: "main", tabindex: "-1" });
  const sidebar = h("nav", { class: "sidebar", "aria-label": "Portal navigation" },
    h("a", { class: "brand", href: "/" }, h("span", { class: "brand-mark" }, icon("shield-check")), h("span", {}, "CampusVoice")),
    h("div", { class: "side-section" }, nav.label),
    h("div", { class: "side-nav" }, nav.items.map(([key, label, ic]) =>
      h("a", { href: `${nav.base}/${key}.html`, "aria-current": key === pageKey ? "page" : null }, icon(ic), label))),
    h("div", { class: "side-foot" },
      h("button", { class: "btn btn-ghost", style: "width:100%;justify-content:flex-start", onclick: logout }, icon("log-out"), "Sign out")));
  const scrim = h("div", { class: "scrim", onclick: () => toggleMenu(false) });
  const bellDot = h("span", { class: "dot", hidden: true });
  const initials = (me.fullName || "?").split(/\s+/).map((p) => p[0]).slice(0, 2).join("").toUpperCase();
  const topbar = h("header", { class: "topbar" },
    h("button", { class: "btn btn-icon btn-ghost menu-btn", "aria-label": "Open menu", onclick: () => toggleMenu(true) }, icon("menu")),
    h("h1", {}, title),
    h("button", { class: "btn btn-icon btn-ghost", "data-theme-toggle": true, "aria-label": "Toggle theme" }),
    h("a", { class: "btn btn-icon btn-ghost bell", href: `${nav.base}/notifications.html`, "aria-label": "Notifications" }, icon("bell"), bellDot),
    h("div", { class: "who" }, h("span", { class: "name" }, me.fullName), h("span", { class: "avatar", "aria-hidden": "true" }, initials)));
  const demo = CONFIG.demoMode ? h("div", { class: "demo-banner", role: "note" }, "Demo mode — sample data shown here is for demonstration only.") : null;
  document.body.replaceChildren(
    h("a", { class: "skip-link", href: "#main" }, "Skip to content"),
    h("div", { class: "app" }, sidebar, scrim, h("div", { class: "main" }, demo, topbar, content)));
  document.title = `${title} · CampusVoice`;
  bindThemeToggles();

  function toggleMenu(open) { sidebar.classList.toggle("open", open); scrim.classList.toggle("show", open); }
  async function refreshBell() {
    try {
      const { unread } = await api("/api/notifications/unread-count");
      bellDot.hidden = !unread;
      bellDot.textContent = unread > 99 ? "99+" : String(unread);
      bellDot.closest("a").setAttribute("aria-label", `Notifications${unread ? `, ${unread} unread` : ""}`);
    } catch { /* ignore transient errors */ }
  }
  refreshBell();
  setInterval(() => { if (!document.hidden) refreshBell(); }, 60000);
  document.addEventListener("notifications-changed", refreshBell);

  try {
    await render(content, me);
  } catch (e) {
    if (e && e.status === 403 && e.body && e.body.error === "PASSWORD_CHANGE_REQUIRED") return;
    content.append(h("div", { class: "alert alert-error", role: "alert" }, e.message || "Something went wrong."));
  }
}

async function logout() {
  try {
    await api("/api/auth/logout", { method: "POST" });
    location.href = "/";
  } catch (error) {
    toast(error.message, "err");
  }
}

/** Notification centre (shared by all portals). */
export async function renderNotifications(content, basePath) {
  const list = h("div", { class: "glass" });
  const markAll = h("button", { class: "btn btn-sm", onclick: async () => {
    await markRead("/api/notifications/read-all");
  } }, icon("check"), "Mark all read");
  content.append(h("div", { class: "panel-head" }, h("p", { class: "muted", style: "margin:0" }, "Updates about your complaints and assignments."), markAll), list);
  const ICON_BY_TYPE = { SUBMITTED: "send", NEW_COMPLAINT: "file-plus-2", ASSIGNED: "building-2", STATUS: "activity", RESOLVED: "check-circle-2",
    NOTE: "file-text", EVIDENCE: "paperclip", FEEDBACK: "star", REVIEWED: "eye", PRIORITY: "flag" };
  async function load() {
    const data = await api("/api/notifications?limit=100");
    if (!data.items.length) { list.replaceChildren(empty()); return; }
    list.replaceChildren(...data.items.map((n) => {
      const row = h("div", { class: `notif${n.read ? "" : " unread"}` },
        h("div", { class: "n-ico" }, icon(ICON_BY_TYPE[n.type] || "bell")),
        h("div", { class: "n-body" },
          h("div", { class: "n-title" }, n.title, n.read ? null : h("span", { class: "sr-only" }, " (unread)")),
          h("div", {}, n.message),
          h("div", { class: "n-time" }, timeAgo(n.createdAt))),
        h("div", { class: "btn-row" },
          n.complaintCode ? h("a", { class: "btn btn-sm", href: `${basePath}/complaint.html?id=${encodeURIComponent(n.complaintCode)}` }, "Open") : null,
          n.read ? null : h("button", { class: "btn btn-sm btn-ghost", "aria-label": "Mark as read", onclick: async () => {
            await markRead(`/api/notifications/${n.id}/read`);
          } }, icon("check"))));
      return row;
    }));
  }
  async function markRead(path) {
    try {
      await api(path, { method: "POST" });
      document.dispatchEvent(new Event("notifications-changed"));
      await load();
    } catch (error) {
      toast(error.message, "err");
    }
  }
  function empty() { return h("div", { class: "empty" }, icon("bell", "icon icon-lg"), h("p", {}, "No notifications yet.")); }
  await load();
}
