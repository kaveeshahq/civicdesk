/**
 * Starts the unit tests (Vitest).
 *
 * On Windows a folder can be opened as `d:\…` or as `D:\…`. Started from the lowercase form,
 * Vitest loads itself twice, once under each spelling, and every test file then fails before
 * it begins with "failed to find the current suite". Starting Vitest from the capital-letter
 * spelling avoids that, so `npm test` works from any terminal.
 */
import { spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";

const root = fileURLToPath(new URL("..", import.meta.url)).replace(/^[a-z]:/, (drive) => drive.toUpperCase());
const args = process.argv.slice(2);
const result = spawnSync(process.execPath, ["node_modules/vitest/vitest.mjs", ...(args.length > 0 ? args : ["run"])], {
  cwd: root,
  stdio: "inherit",
});
process.exit(result.status ?? 1);
