// Department portal pages. Full screens are being finished; this boots the shell (auth guard, navigation,
// notifications) so the page never sticks on "Loading…".
import { boot, renderNotifications } from "./shell.js";
import { h } from "./lib.js";

const page = document.body.dataset.page;
const role = document.body.dataset.role;
const titles = { dashboard: "Dashboard" };
boot(role, page, titles[page] || page.charAt(0).toUpperCase() + page.slice(1), async (content) => {
  if (page === "notifications") return renderNotifications(content, "/department");
  content.append(h("div", { class: "glass panel" }, h("p", { class: "muted" }, "This screen is still being finished. Its features already work through the REST API (see README).")));
});
