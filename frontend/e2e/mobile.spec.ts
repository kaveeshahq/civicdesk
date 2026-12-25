import { expect, test, type Locator } from "@playwright/test";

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

test.describe("cases on a phone", () => {
  const desk = seed.desk;
  const base = `/i/${desk.institution.id}`;
  const title = `Phone on the desk has no dial tone (${seed.tag})`;
  /** Pages that were left stay alive, hidden: only what can be seen counts. */
  const seen = (locator: Locator) => locator.filter({ visible: true });
  let caseUrl = "";

  test("a member of staff reports a problem and follows it", async ({ page }) => {
    await signInFromStart(page, desk.reporter.email);
    const own = page.getByRole("region", { name: "Your open cases" });
    await expect(own).toBeVisible();
    await expect(own.getByRole("status")).toHaveCount(0);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-home-staff");

    await page.getByRole("button", { name: "Report a problem" }).click();
    const form = page.getByRole("dialog", { name: "Report a case" });
    await form.getByRole("radio", { name: "Something is broken" }).check();
    await form.getByRole("button", { name: new RegExp(desk.laptop.assetNumber) }).click();
    await expect(form.getByTestId("chosen-equipment")).toBeVisible();
    await form.getByRole("button", { name: "Choose something else" }).click();
    await form.getByLabel("Describe the equipment (optional)").fill("Desk telephone, Finance Division");
    await form.getByLabel("In a few words").fill(title);
    await form.getByLabel("What happened?").fill("There is no sound at all when the handset is lifted.");
    await form.getByLabel("Category").selectOption({ label: "Something else" });
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-case-report-form");
    // The buttons stay in reach under a long form.
    await expect(form.getByRole("button", { name: "Send report" })).toBeInViewport();
    await form.getByRole("button", { name: "Send report" }).click();

    await expect(seen(page.getByRole("heading", { level: 1, name: title }))).toBeVisible();
    await expect(seen(page.getByTestId("case-history"))).toContainText("reported this case");
    caseUrl = new URL(page.url()).pathname;
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-case-own");

    await seen(page.getByRole("button", { name: "Withdraw this case" })).click();
    await expect(page.getByRole("alertdialog")).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await page.getByRole("alertdialog").getByRole("button", { name: "Cancel", exact: true }).click();

    await page.goto(`${base}/cases`);
    await expect(seen(page.getByTestId("case-row")).first()).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-cases-own");
  });

  test("IT staff see their numbers, the list with its filters, and a case with its steps", async ({ page }) => {
    expect(caseUrl, "the case reported in the test before this one").not.toBe("");
    await signInFromStart(page, desk.officer.email);
    await expect(page.getByRole("heading", { name: "Cases right now" })).toBeVisible();
    await expect(page.getByTestId("number-open")).not.toHaveText("");
    await expect(
      page.getByRole("region", { name: "Waiting for someone to take them" }).getByTestId("case-row").first(),
    ).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-home-officer");

    await page.goto(`${base}/cases?view=all`);
    await expect(seen(page.getByTestId("case-row")).first()).toBeVisible();
    await seen(page.getByRole("button", { name: "More filters" })).click();
    await expect(seen(page.getByRole("combobox", { name: "Kind" }))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-cases");

    await page.goto(caseUrl);
    await expect(seen(page.getByRole("heading", { level: 1, name: title }))).toBeVisible();
    await expect(seen(page.getByRole("button", { name: "Inspect it here" }))).toBeVisible();
    await expect(seen(page.getByTestId("case-progress"))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-case-officer");

    await seen(page.getByRole("button", { name: "More actions" })).click();
    await expect(page.getByRole("menuitem", { name: "Cancel case" })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await page.keyboard.press("Escape");

    await seen(page.getByRole("button", { name: "Send away for repair" })).click();
    await expect(page.getByRole("alertdialog", { name: "Send the equipment away for repair?" })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-case-question");
  });
});
