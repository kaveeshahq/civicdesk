import { expect, test } from "@playwright/test";

import { menuLabels, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();

const OFFICER_MENU = [
  "Home",
  "Cases",
  "Letters",
  "Equipment transfers",
  "Assets",
  "Procurement",
  "Incidents",
  "Problems",
  "Reports",
  "People",
  "Departments",
  "Locations",
];

test.describe("the menu shows only what a person may do", () => {
  test("an Institution Administrator sees everything, with the administration", async ({ page }) => {
    await signInFromStart(page, seed.admin.email);

    expect(await menuLabels(page)).toEqual([...OFFICER_MENU, "Audit log"]);
    await expect(page.getByText("Institution Administrator").first()).toBeVisible();
    await snap(page, "home-admin");
  });

  test("an IT Officer sees the service desk, but not the administration", async ({ page }) => {
    await signInFromStart(page, seed.officer.email);

    expect(await menuLabels(page)).toEqual(OFFICER_MENU);
  });

  test("a section that is not built yet says so, instead of leading nowhere", async ({ page }) => {
    await signInFromStart(page, seed.staff.email);
    await page.getByRole("navigation", { name: "Main menu" }).getByRole("link", { name: "Service status" }).click();

    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}/incidents$`));
    await expect(page.getByRole("heading", { name: "Service status is on its way" })).toBeVisible();
    await expect(
      page.getByRole("navigation", { name: "Main menu" }).getByRole("link", { name: "Service status" }),
    ).toHaveAttribute("aria-current", "page");
  });

  test("an address outside a person's role is simply not there", async ({ page }) => {
    await signInFromStart(page, seed.staff.email);
    await page.goto(`/i/${seed.institution.id}/audit-log`);

    await expect(page.getByRole("heading", { name: "We could not find that page" })).toBeVisible();
  });

  test("another institution cannot be opened, and nothing about it is told", async ({ page }) => {
    await signInFromStart(page, seed.staff.email);
    await page.goto(`/i/${seed.second.id}`);

    await expect(page.getByRole("heading", { name: "This institution cannot be opened" })).toBeVisible();
    await expect(page.getByText("We could not find this institution, or you are not a member of it.")).toBeVisible();
    await expect(page.getByText(seed.second.name)).toHaveCount(0);
    await snap(page, "institution-not-yours");

    await page.getByRole("link", { name: "Choose an institution" }).click();
    await expect(page).toHaveURL(/\/institutions$/);
  });

  test("the administrator of an institution that is not switched on yet is told to wait", async ({ page }) => {
    await signInFromStart(page, seed.pendingAdmin.email);

    await expect(page).toHaveURL(/\/institutions$/);
    await expect(page.getByRole("heading", { name: "Nothing can be opened right now" })).toBeVisible();
    await expect(page.getByText(seed.pending.name).first()).toBeVisible();
    await expect(page.getByText("Being set up", { exact: true })).toBeVisible();
    await expect(page.getByText(/is still being set up/)).toBeVisible();
    await expect(page.getByRole("link", { name: new RegExp(seed.pending.name) })).toHaveCount(0);
    await snap(page, "institutions-pending");
  });
});
