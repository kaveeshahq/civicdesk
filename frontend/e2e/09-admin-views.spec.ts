import { expect, test, type Page } from "@playwright/test";

import { panel, seriousProblems, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();
const base = `/i/${seed.institution.id}`;

const memberRows = (page: Page) => page.getByTestId("member-row");
const unitRows = (page: Page) => page.getByTestId("unit-row");

test.describe("looking without changing", () => {
  test("an IT Officer sees the people and the departments, with nothing to press", async ({ page }) => {
    await signInFromStart(page, seed.officer.email);

    await page.goto(`${base}/members`);
    await expect(page.getByRole("heading", { level: 1, name: "People" })).toBeVisible();
    await expect(page.getByText("Only an Institution Administrator can invite people or change roles.")).toBeVisible();
    await expect(memberRows(page).filter({ hasText: seed.officer.email })).toContainText("You");
    await expect(memberRows(page).filter({ hasText: seed.admin.email })).toContainText("Institution Administrator");
    await expect(page.getByRole("button", { name: "Invite a person" })).toHaveCount(0);
    await expect(page.getByRole("button", { name: /^Actions for/ })).toHaveCount(0);

    await page.goto(`${base}/locations`);
    await expect(page.getByRole("heading", { level: 1, name: "Locations" })).toBeVisible();
    await expect(page.getByText("Only an Institution Administrator can change these.")).toBeVisible();
    await expect(page.getByRole("heading", { name: "No locations yet" })).toBeVisible();
    await expect(page.getByRole("button", { name: "New location" })).toHaveCount(0);
  });

  test("a member of staff may look up the departments, but the people are not theirs to see", async ({ page }) => {
    await signInFromStart(page, seed.staff.email);

    await page.goto(`${base}/departments`);
    await expect(page.getByRole("heading", { level: 1, name: "Departments" })).toBeVisible();
    await expect(page.getByRole("button", { name: "New department" })).toHaveCount(0);

    await page.goto(`${base}/members`);
    await expect(page.getByRole("heading", { name: "We could not find that page" })).toBeVisible();
    await expect(page.getByText(seed.admin.email)).toHaveCount(0);
  });
});

test.describe("lists", () => {
  test("filters on people come from the address, and Back undoes them", async ({ page }) => {
    await signInFromStart(page, seed.admin.email);

    // Opened from a bookmark or a link somebody shared.
    await page.goto(`${base}/members?status=INVITED`);
    await expect(page.getByRole("combobox", { name: "Status" })).toHaveValue("INVITED");
    await expect(memberRows(page).filter({ hasText: seed.newcomerMobile.email })).toContainText("Invited");
    await expect(memberRows(page).filter({ hasText: seed.admin.email })).toHaveCount(0);

    await page.getByRole("combobox", { name: "Status" }).selectOption({ label: "Everyone except removed" });
    await expect(page).toHaveURL(/\/members$/);
    await page.getByRole("combobox", { name: "Role" }).selectOption({ label: "IT Officer" });
    await expect(page).toHaveURL(/\/members\?role=IT_OFFICER$/);
    await expect(memberRows(page)).toHaveCount(1);
    await expect(memberRows(page)).toContainText(seed.officer.displayName);

    await page.goBack();
    await expect(page).toHaveURL(/\/members$/);
    await expect(memberRows(page).filter({ hasText: seed.admin.email })).toBeVisible();

    // Nonsense in the address is ignored instead of breaking the page.
    await page.goto(`${base}/members?status=NOPE&role=KING&page=abc`);
    await expect(memberRows(page).filter({ hasText: seed.admin.email })).toBeVisible();
    await expect(page.getByRole("combobox", { name: "Status" })).toHaveValue("");
  });

  test("a long list comes in pages of twenty", async ({ page }) => {
    await signInFromStart(page, seed.admin.email);
    await page.goto(`${base}/departments`);
    await expect(page.getByRole("heading", { name: "No departments yet" })).toBeVisible();

    // Twenty-three departments, made the quick way: through the API, as this signed-in person.
    const failures = await page.evaluate(async (institutionId) => {
      const token = decodeURIComponent(document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]*)/)?.[1] ?? "");
      const failed: number[] = [];
      for (let n = 1; n <= 23; n++) {
        const number = String(n).padStart(2, "0");
        const response = await fetch(`/api/v1/institutions/${institutionId}/departments`, {
          method: "POST",
          headers: { "Content-Type": "application/json", "X-XSRF-TOKEN": token },
          body: JSON.stringify({ code: `UNIT-${number}`, name: `Unit ${number}` }),
        });
        if (!response.ok) {
          failed.push(response.status);
        }
      }
      return failed;
    }, seed.institution.id);
    expect(failures).toEqual([]);

    await page.reload();
    await expect(unitRows(page)).toHaveCount(20);
    await expect(page.getByText("Showing 1 to 20 of 23")).toBeVisible();
    const pages = page.getByRole("navigation", { name: "Pages" });
    await expect(pages.getByRole("button", { name: "Previous" })).toBeDisabled();
    await snap(page, "departments-paged");

    await pages.getByRole("button", { name: "Next" }).click();
    await expect(page).toHaveURL(/\/departments\?page=2$/);
    await expect(page.getByText("Showing 21 to 23 of 23")).toBeVisible();
    await expect(unitRows(page)).toHaveCount(3);
    await expect(unitRows(page).last()).toContainText("Unit 23");
    await expect(pages.getByRole("button", { name: "Next" })).toBeDisabled();

    // Searching starts again from the first page.
    await page.getByRole("searchbox", { name: "Find a department" }).fill("unit 0");
    await expect(page).toHaveURL(/\/departments\?q=unit\+0$/);
    await expect(unitRows(page)).toHaveCount(9);

    // A page that does not exist leads to the last one that does.
    await page.goto(`${base}/departments?page=9`);
    await expect(page).toHaveURL(/\/departments\?page=2$/);
    await expect(page.getByText("Showing 21 to 23 of 23")).toBeVisible();

    // The departments are offered when placing a person.
    await page.goto(`${base}/members`);
    await page.getByRole("button", { name: "Invite a person" }).click();
    const options = panel(page, "Invite a person").getByLabel("Department (optional)").locator("option");
    await expect(options).toHaveCount(24);
  });
});

test.describe("the admin screens are usable by everyone", () => {
  for (const colorScheme of ["light", "dark"] as const) {
    test(`no serious accessibility problems in the institution's own screens (${colorScheme})`, async ({ page }) => {
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, seed.admin.email);

      await page.goto(`${base}/members`);
      await expect(memberRows(page).first()).toBeVisible();
      expect(await seriousProblems(page), "people").toEqual([]);
      await snap(page, `members-${colorScheme}`);

      await page.getByRole("button", { name: `Actions for ${seed.staff.displayName}` }).click();
      await expect(page.getByRole("menu")).toBeVisible();
      expect(await seriousProblems(page), "row menu").toEqual([]);
      await page.getByRole("menuitem", { name: "Change roles and placement" }).click();
      const access = panel(page, `Roles and placement of ${seed.staff.displayName}`);
      await expect(access.getByRole("checkbox", { name: "Staff", exact: true })).toBeChecked();
      expect(await seriousProblems(page), "roles form").toEqual([]);
      await snap(page, `member-access-form-${colorScheme}`);
      await access.getByRole("button", { name: "Cancel" }).click();
      await expect(access).toBeHidden();

      await page.getByRole("button", { name: `Actions for ${seed.staff.displayName}` }).click();
      await page.getByRole("menuitem", { name: "Suspend" }).click();
      const sure = page.getByRole("alertdialog");
      await expect(sure).toBeVisible();
      expect(await seriousProblems(page), "confirmation").toEqual([]);
      await sure.getByRole("button", { name: "Cancel" }).click();

      await page.goto(`${base}/departments`);
      await expect(page.getByRole("heading", { level: 1, name: "Departments" })).toBeVisible();
      await expect(page.getByRole("region", { name: "Departments" })).toHaveAttribute("aria-busy", "false");
      expect(await seriousProblems(page), "departments").toEqual([]);
      await page.getByRole("button", { name: "New department" }).first().click();
      const form = panel(page, "New department");
      await form.getByRole("button", { name: "Add department" }).click();
      await expect(form.getByText("Enter a name.")).toBeVisible();
      expect(await seriousProblems(page), "department form with errors").toEqual([]);
    });

    test(`no serious accessibility problems in the platform console (${colorScheme})`, async ({ page }) => {
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);

      await page.goto("/platform/institutions");
      await expect(page.getByRole("region", { name: "Institutions" }).getByRole("link").nth(2)).toBeVisible();
      expect(await seriousProblems(page), "institutions").toEqual([]);
      await snap(page, `platform-institutions-${colorScheme}`);

      await page.goto(`/platform/institutions/${seed.pending.id}`);
      await expect(page.getByRole("heading", { level: 1, name: seed.pending.name })).toBeVisible();
      await expect(page.getByText("Nothing has changed yet since it was created.")).toBeVisible();
      expect(await seriousProblems(page), "institution").toEqual([]);
      await snap(page, `institution-pending-${colorScheme}`);

      await page.getByRole("button", { name: "Edit" }).click();
      const edit = panel(page, `Edit ${seed.pending.name}`);
      await expect(edit.getByLabel("Short code")).toHaveValue(seed.pending.code);
      expect(await seriousProblems(page), "institution form").toEqual([]);
      await snap(page, `institution-form-${colorScheme}`);
      await edit.getByRole("button", { name: "Cancel" }).click();

      await page.getByRole("button", { name: "Close permanently" }).click();
      await expect(page.getByRole("alertdialog")).toBeVisible();
      expect(await seriousProblems(page), "closing").toEqual([]);
    });
  }

  test("the keyboard alone opens a row's menu and a form, and closing puts the focus back", async ({ page }) => {
    await signInFromStart(page, seed.admin.email);
    await page.goto(`${base}/members`);

    const more = page.getByRole("button", { name: `Actions for ${seed.staff.displayName}` });
    await more.focus();
    await page.keyboard.press("Enter");
    await expect(page.getByRole("menuitem", { name: "Change roles and placement" })).toBeFocused();
    await page.keyboard.press("Enter");

    const access = panel(page, `Roles and placement of ${seed.staff.displayName}`);
    await expect(access).toBeVisible();
    // Tab goes round inside the panel: nothing behind it can be reached by accident.
    for (let presses = 0; presses < 14; presses++) {
      await page.keyboard.press("Tab");
    }
    expect(await access.evaluate((element) => element.contains(document.activeElement))).toBe(true);
    await page.keyboard.press("Escape");
    await expect(access).toBeHidden();
    await expect(more).toBeFocused();

    // The same for a question: answering "Cancel" leaves the person where they were.
    await page.keyboard.press("Enter");
    await page.keyboard.press("ArrowDown");
    await expect(page.getByRole("menuitem", { name: "Suspend" })).toBeFocused();
    await page.keyboard.press("Enter");
    const sure = page.getByRole("alertdialog", { name: `Suspend ${seed.staff.displayName}?` });
    await expect(sure).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(sure).toBeHidden();
    await expect(more).toBeFocused();

    // The page is still usable afterwards: nothing is left blocking clicks.
    await page.getByRole("button", { name: "Invite a person" }).click();
    await expect(panel(page, "Invite a person")).toBeVisible();
  });
});
