import { expect, test } from "@playwright/test";

import { fitsTheScreen, invitationUrl, PASSWORD, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();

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

test.describe("the admin screens on a phone", () => {
  test("people, their roles and the form to invite them all fit", async ({ page }) => {
    await signInFromStart(page, seed.admin.email);
    await page.goto(`/i/${seed.institution.id}/members`);
    await expect(page.getByTestId("member-row").first()).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-members");

    await page.getByRole("button", { name: "Invite a person" }).click();
    const form = page.getByRole("dialog", { name: "Invite a person" });
    await expect(form.getByRole("checkbox", { name: "Staff", exact: true })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-member-invite");
    // The buttons stay in reach under a long form.
    await expect(form.getByRole("button", { name: "Make invitation link" })).toBeInViewport();
    await form.getByRole("button", { name: "Cancel" }).click();

    await page.goto(`/i/${seed.institution.id}/departments`);
    await expect(page.getByRole("heading", { level: 1, name: "Departments" })).toBeVisible();
    await expect(page.getByRole("region", { name: "Departments" })).toHaveAttribute("aria-busy", "false");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-departments");
  });

  test("the platform console fits too", async ({ page }) => {
    await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);
    await page.goto("/platform/institutions");
    await expect(page.getByRole("region", { name: "Institutions" }).getByRole("link").nth(2)).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-platform-institutions");

    await page.goto(`/platform/institutions/${seed.pending.id}`);
    await expect(page.getByRole("heading", { level: 1, name: seed.pending.name })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-institution");

    await page.getByRole("button", { name: "Close permanently" }).click();
    await expect(page.getByRole("alertdialog")).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-institution-close");
  });
});
