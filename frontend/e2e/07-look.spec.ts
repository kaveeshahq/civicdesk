import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";

import { signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();

/** Problems a person with a disability would actually run into. */
async function seriousProblems(page: Page) {
  const results = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]).analyze();
  return results.violations
    .filter((violation) => violation.impact === "serious" || violation.impact === "critical")
    .map((violation) => `${violation.id}: ${violation.nodes.map((node) => node.target.join(" ")).join(" | ")}`);
}

test.describe("light and dark", () => {
  test("the choice is applied at once and remembered", async ({ page }) => {
    await page.emulateMedia({ colorScheme: "light" });
    await page.goto("/login");
    const html = page.locator("html");
    await expect(html).not.toHaveClass(/dark/);

    await page.getByRole("button", { name: "Change appearance" }).click();
    await page.getByRole("menuitemradio", { name: "Dark" }).click();
    await expect(html).toHaveClass(/dark/);
    // Let the menu close and the colours settle, so the picture shows the finished look.
    await expect(page.getByRole("menu")).toBeHidden();
    await page.waitForTimeout(400);
    await snap(page, "login-dark");

    await page.reload();
    await expect(html).toHaveClass(/dark/);

    await page.getByRole("button", { name: "Change appearance" }).click();
    await page.getByRole("menuitemradio", { name: "Same as this device" }).click();
    await expect(html).not.toHaveClass(/dark/);

    await page.emulateMedia({ colorScheme: "dark" });
    await expect(html).toHaveClass(/dark/);
  });
});

test.describe("usable by everyone", () => {
  for (const colorScheme of ["light", "dark"] as const) {
    test(`the main screens have no serious accessibility problems (${colorScheme})`, async ({ page }) => {
      await page.emulateMedia({ colorScheme });

      await page.goto("/login");
      await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
      expect(await seriousProblems(page), "sign-in").toEqual([]);

      await signInFromStart(page, seed.admin.email);
      await expect(page.getByRole("heading", { name: "Where to go" })).toBeVisible();
      await expect(page.getByRole("heading", { name: "Nothing new" })).toBeVisible();
      expect(await seriousProblems(page), "home").toEqual([]);
      await snap(page, `home-admin-${colorScheme}`);

      await page.getByTestId("notification-bell").click();
      await expect(page.getByRole("dialog")).toBeVisible();
      expect(await seriousProblems(page), "bell").toEqual([]);
      await page.keyboard.press("Escape");

      await page.goto(`/i/${seed.institution.id}/notifications`);
      await expect(page.getByRole("heading", { level: 1, name: "Notifications" })).toBeVisible();
      expect(await seriousProblems(page), "notifications").toEqual([]);

      await page.goto("/institutions");
      await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
      expect(await seriousProblems(page), "institutions").toEqual([]);
    });
  }

  test("the keyboard alone is enough to get around", async ({ page }) => {
    await signInFromStart(page, seed.admin.email);
    await expect(page.getByRole("heading", { name: "Where to go" })).toBeVisible();

    await page.keyboard.press("Tab");
    const skip = page.getByRole("button", { name: "Skip to content" });
    await expect(skip).toBeFocused();
    await expect(skip).toBeInViewport();
    await page.keyboard.press("Enter");
    await expect(page.getByRole("main")).toBeFocused();

    // The account menu opens, and signs out, without a mouse.
    await page.getByRole("button", { name: /Your account/ }).focus();
    await page.keyboard.press("Enter");
    await expect(page.getByRole("menu")).toBeVisible();
    await page.keyboard.press("End");
    await expect(page.getByRole("menuitem", { name: "Sign out" })).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(page).toHaveURL(/\/login\?reason=signed-out$/);
  });
});
