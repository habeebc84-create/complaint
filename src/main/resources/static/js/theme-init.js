// Runs before first paint to avoid a theme flash. No inline scripts (CSP script-src 'self').
(function () { try { var t = localStorage.getItem("cc-theme"); if (t === "light" || t === "dark") document.documentElement.setAttribute("data-theme", t); } catch (e) {} document.documentElement.classList.add("js"); })();
