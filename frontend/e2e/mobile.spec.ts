import { expect, test, type Page } from "@playwright/test";

import { invitationUrl, PASSWORD, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();

/** Nothing sticks out of the screen sideways. */
async function fitsTheScreen(page: Page): Promise<boolean> {
  return page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth);
}

test.describe("on a phone", () => {
  test("a new person joins, finds the menu behind its button, and nothing overflows", async ({ page }) => {
    await page.goto(invitationUrl(seed.newcomerMobile.token));
    await expect(page.getByRole("heading", { name: `Join ${seed.institution.name}` })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-invitation");

    await page.getByLabel("Choose a password").fill(PASSWORD);
    await page.getByLabel("Type it once more").fill(PASSWORD);
    await page.getByRole("button", { name: "Set password and join" }).click();

    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}$`));
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Ruwan");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-home");

    // The side menu is folded away; the button brings it out.
    await expect(page.getByRole("navigation", { name: "Main menu" })).toBeHidden();
    await page.getByRole("button", { name: "Open menu" }).click();
    const menu = page.getByRole("dialog", { name: "Menu" });
    await expect(menu.getByRole("link", { name: "My equipment" })).toBeVisible();
    await snap(page, "mobile-menu");

    await menu.getByRole("link", { name: "My equipment" }).click();
    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}/assets$`));
    await expect(menu).toBeHidden();
    await expect(page.getByRole("heading", { name: "My equipment is on its way" })).toBeVisible();

    await page.getByTestId("notification-bell").click();
    await expect(page.getByRole("dialog").getByRole("heading", { name: "Notifications", exact: true })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-bell");
  });

  test("the sign-in page fits a small screen", async ({ page }) => {
    await page.goto("/login");
    await expect(page.getByRole("heading", { level: 1, name: "Sign in to CivicDesk" })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-login");
  });
});
