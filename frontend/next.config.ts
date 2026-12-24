import type { NextConfig } from "next";

/**
 * Where the CivicDesk backend listens.
 *
 * The browser never talks to the backend directly. It calls `/api/...` on this app's own
 * address and Next.js passes the request on. To the browser everything is one site, so the
 * session cookie and the CSRF cookie simply work, and the backend needs no CORS rules.
 *
 * The value is read when the app is built, not when it starts.
 */
const backendUrl = (process.env.BACKEND_URL ?? "http://localhost:8080").replace(/\/+$/, "");

/** Sent with every page. A content security policy is added with the deployment (Phase 10). */
const securityHeaders = [
  { key: "X-Content-Type-Options", value: "nosniff" },
  { key: "X-Frame-Options", value: "DENY" },
  { key: "Referrer-Policy", value: "same-origin" },
  { key: "Permissions-Policy", value: "camera=(), microphone=(), geolocation=()" },
];

const nextConfig: NextConfig = {
  cacheComponents: true,
  partialPrefetching: true,
  poweredByHeader: false,
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  async rewrites() {
    return [{ source: "/api/:path*", destination: `${backendUrl}/api/:path*` }];
  },
  async headers() {
    return [{ source: "/:path*", headers: securityHeaders }];
  },
};

export default nextConfig;
