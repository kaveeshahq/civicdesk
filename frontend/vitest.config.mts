import { fileURLToPath } from "node:url";
import { defineConfig } from "vitest/config";

export default defineConfig({
  resolve: {
    alias: { "@": fileURLToPath(new URL("./src", import.meta.url)) },
  },
  test: {
    environment: "jsdom",
    include: ["src/**/*.test.{ts,tsx}"],
    setupFiles: ["./vitest.setup.ts"],
    restoreMocks: true,
    // Vitest 5 can keep transformed files on disk between runs. Here that made the run after
    // any edit to a test file fail before it started ("failed to find the current suite"),
    // so it is off. The suite takes a few seconds either way.
    fsModuleCache: false,
  },
});
