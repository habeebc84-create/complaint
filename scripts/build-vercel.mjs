import { cp, mkdir, writeFile } from "node:fs/promises";

const value = process.env.COMPLAINT_BACKEND_URL;
let backend;
if (value) {
  backend = URL.parse(value);
  if (!backend || backend.protocol !== "https:" || backend.href !== backend.origin + "/") {
    throw new Error("Set COMPLAINT_BACKEND_URL to the HTTPS origin of the Spring Boot app.");
  }
}

const headers = {
  "Content-Security-Policy": "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data: blob:; font-src 'self'; connect-src 'self'; object-src 'none'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'",
  "X-Content-Type-Options": "nosniff",
  "Referrer-Policy": "strict-origin-when-cross-origin",
  "X-Frame-Options": "DENY",
  "Permissions-Policy": "camera=(), microphone=(), geolocation=()",
  "Strict-Transport-Security": "max-age=63072000; includeSubDomains"
};
const output = ".vercel/output";
await mkdir(output, { recursive: true });
await cp("src/main/resources/static", output + "/static", { recursive: true });
await writeFile(output + "/config.json", JSON.stringify({
  version: 3,
  routes: [
    ...(backend ? [{ src: "/api/(.*)", dest: backend.origin + "/api/$1" }] : []),
    { src: "/(.*)", headers, continue: true },
    { src: "/", dest: "/index.html" },
    { handle: "filesystem" },
  ],
}, null, 2) + "\n");
