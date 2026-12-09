import { h, statusBadge, priorityBadge, overdueBadge, fmtDateTime } from "./lib.js";

export function renderTrack(t) {
  return h("div", { class: "mt" },
    h("div", { class: "row-between" },
      h("div", {}, h("div", { class: "mono" }, t.code), h("div", { class: "muted small" }, t.categoryLabel, t.department ? ` · ${t.department}` : "")),
      h("div", { class: "btn-row" }, statusBadge(t.status), priorityBadge(t.priority), t.overdue ? overdueBadge() : null)),
    h("ol", { class: "timeline mt" }, t.timeline.map((s, i, arr) => {
      const current = s.done && (i === arr.length - 1 || !arr[i + 1].done);
      return h("li", { class: `${s.done ? "done" : ""}${current ? " current" : ""}` },
        h("span", { class: "node" }), h("div", { class: "t-title" }, s.label), h("div", { class: "t-time" }, s.at ? fmtDateTime(s.at) : "Not yet"));
    })));
}
