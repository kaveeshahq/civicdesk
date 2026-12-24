import { expect, test } from "@playwright/test";

import { menuLabels, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();

test.describe("the platform console", () => {
  test("a Platform Administrator lands in the console and cannot enter an institution", async ({ page }) => {
    await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);

    await expect(page).toHaveURL(/\/platform$/);
    await expect(page.getByRole("heading", { level: 1, name: "Platform console" })).toBeVisible();
    expect(await menuLabels(page)).toEqual(["Home", "Institutions", "Audit log"]);
    await snap(page, "platform-home");

    await page.goto(`/i/${seed.institution.id}`);
    await expect(page.getByRole("heading", { name: "This area is for members of an institution" })).toBeVisible();
    await page.getByRole("link", { name: "Go to the platform console" }).click();
    await expect(page).toHaveURL(/\/platform$/);

    await page.goto("/institutions");
    await expect(page).toHaveURL(/\/platform$/);
  });

  test("nobody else gets into the console", async ({ page }) => {
    await signInFromStart(page, seed.admin.email);
    await page.goto("/platform");

    await expect(page.getByRole("heading", { name: "This area is for Platform Administrators" })).toBeVisible();
    await expect(page.getByRole("navigation", { name: "Main menu" })).toHaveCount(0);
  });
});
