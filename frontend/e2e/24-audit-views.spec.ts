import { expect, test, type Browser, type Locator, type Page } from "@playwright/test";

import { callApi, question, rowAction, seriousProblems, signIn, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";
import { dayFromToday } from "./watch-data";

const seed = loadSeed();
const tally = seed.tally;
const base = `/i/${tally.institution.id}`;

/** Pages that were left stay alive, hidden: "on the page" means on the part that can be seen. */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name, exact: true }));
const log = (page: Page) => seen(page.getByRole("region", { name: "Audit log", exact: true }));
const lines = (page: Page) => seen(page.getByTestId("audit-line"));
const filters = (page: Page) => seen(page.getByRole("group", { name: "Narrow the log" }));

/** The log on screen has been read, and is not about to change. */
async function settled(page: Page) {
  await expect(log(page)).toHaveAttribute("aria-busy", "false");
}

async function openPlatformLog(page: Page, query = "") {
  await page.goto(`/platform/audit-log${query}`);
  await expect(heading(page, "Audit log")).toBeVisible();
  await settled(page);
}

async function openLog(page: Page, query = "") {
  await page.goto(`${base}/audit-log${query}`);
  await expect(heading(page, "Audit log")).toBeVisible();
  await settled(page);
}

/** The kinds of action on screen, each once. */
async function kinds(page: Page): Promise<string[]> {
  return lines(page).evaluateAll((all) => [...new Set(all.map((one) => one.getAttribute("data-action") ?? ""))]);
}

/** Somebody at the door with the wrong password, once for each address given. */
async function knock(browser: Browser, emails: string[]) {
  const context = await browser.newContext();
  const door = await context.newPage();
  for (const email of emails) {
    await door.goto("/login");
    await signIn(door, email, "not-the-password-at-all");
    await expect(door.getByRole("alert").first()).toBeVisible();
  }
  await context.close();
}

interface PlatformLine {
  occurredAt: string;
  action: string;
  actor: { email: string } | null;
  subject: { type: string; reference: string | null } | null;
  ipAddress: string | null;
}
interface PlatformPage {
  content: PlatformLine[];
  page: { totalElements: number };
}

test.describe("the audit log of the platform", () => {
  test("the Platform Administrator reads who signed in, who was turned away, and what was done to institutions", async ({
    page,
    browser,
  }) => {
    test.setTimeout(240_000);

    // First, trouble at the door: a wrong password for an account, an address nobody has,
    // and five wrong passwords in a row for one account, which locks its door for a while.
    await knock(browser, [tally.keeper.email, `nobody.${seed.tag}@example.test`]);
    await knock(browser, Array<string>(5).fill(tally.teller.email));

    await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);
    await page.getByRole("navigation", { name: "Main menu" }).getByRole("link", { name: "Audit log" }).click();
    await expect(page).toHaveURL(/\/platform\/audit-log$/);
    await expect(heading(page, "Audit log")).toBeVisible();
    await expect(page).toHaveTitle(/Audit log/);
    await settled(page);
    await expect(seen(page.getByText("Sign-ins, and what was done to institutions. The newest line comes first."))).toBeVisible();
    await expect(seen(page.getByText(/Nothing in it can be changed or removed\./))).toBeVisible();
    // The backend has no file of this log, so none is offered.
    await expect(button(page, "Download as CSV")).toHaveCount(0);
    await expect(log(page).getByRole("button")).toHaveCount(0);

    // The newest first, fifty to a page: the first line is this very sign-in.
    const times = await lines(page).locator("time").evaluateAll((all) => all.map((one) => one.getAttribute("datetime") ?? ""));
    expect(times).toHaveLength(50);
    expect([...times].sort().reverse()).toEqual(times);
    await expect(seen(page.getByRole("navigation", { name: "Pages" }))).toContainText("Showing 1 to 50 of ");
    const own = lines(page).first();
    await expect(own).toHaveAttribute("data-action", "SIGNED_IN");
    await expect(own).toContainText("Signed in");
    await expect(own).toContainText(seed.platformAdmin.email);
    await expect(own).toContainText(/from [0-9a-f.:]+/);
    // "Signed in" is said once, by the badge: the sentence under it would only repeat it.
    await expect(own.getByTestId("audit-what")).toHaveCount(0);
    await snap(page, "platform-audit-log");

    // One kind of action: the sign-ins that failed.
    await filters(page).getByRole("combobox", { name: "Kind of action" }).selectOption({ label: "Sign-in failed" });
    await expect(page).toHaveURL(/[?&]action=SIGN_IN_FAILED\b/);
    await settled(page);
    expect(await kinds(page)).toEqual(["SIGN_IN_FAILED"]);
    const failed = await callApi<PlatformPage>(page, "GET", "/platform/audit-log?action=SIGN_IN_FAILED");
    await expect(lines(page)).toHaveCount(Math.min(failed.content.length, 50));
    // Nobody was signed in. The account is named; an address nobody has is not kept at all.
    const wrongPassword = lines(page).filter({ hasText: tally.keeper.email });
    await expect(wrongPassword).toHaveCount(1);
    await expect(wrongPassword).toContainText("Sign-in failed");
    await expect(wrongPassword).toContainText("Nobody was signed in");
    // The badge and the address say it all: no sentence repeats them.
    await expect(wrongPassword.getByTestId("audit-what")).toHaveCount(0);
    const unknown = lines(page).filter({ hasText: "An address that no account has" }).first();
    await expect(unknown).toContainText("Nobody was signed in");
    await expect(unknown.getByTestId("audit-what")).toHaveCount(0);
    await expect(log(page)).not.toContainText(`nobody.${seed.tag}@example.test`);
    await snap(page, "platform-audit-log-failed");

    // The fifth wrong password in a row is said once more, as what it led to.
    await filters(page).getByRole("combobox", { name: "Kind of action" }).selectOption({ label: "Sign-in blocked" });
    await settled(page);
    expect(await kinds(page)).toEqual(["SIGN_IN_BLOCKED"]);
    // Written once, however many more attempts are turned away while the door stays locked.
    const blocked = lines(page).filter({ hasText: tally.teller.email });
    await expect(blocked).toHaveCount(1);
    await expect(blocked).toContainText("Sign-in blocked");
    await expect(blocked.getByTestId("audit-what")).toContainText(/after too many failed attempts/);
    await expect(blocked).toContainText(tally.teller.email);
    await snap(page, "platform-audit-log-blocked");
    await filters(page).getByRole("combobox", { name: "Kind of action" }).selectOption({ label: "Sign-in failed" });
    await settled(page);

    // Everything about that account, one click from its line: the failure, and no sign-in after it.
    await wrongPassword.getByRole("link", { name: `Everything about this: ${tally.keeper.email}`, exact: true }).click();
    await expect(page).toHaveURL(/[?&]ref=/);
    await settled(page);
    await expect(filters(page).getByRole("searchbox", { name: "Email or institution code" })).toHaveValue(tally.keeper.email);
    await expect(lines(page).first()).toHaveAttribute("data-action", "SIGN_IN_FAILED");
    for (const line of await lines(page).all()) {
      await expect(line).toContainText(tally.keeper.email);
    }

    // An institution, by its code: created, its administrator invited, switched on.
    await button(page, "Clear filters").click();
    await settled(page);
    await filters(page).getByRole("searchbox", { name: "Email or institution code" }).fill(tally.institution.code);
    await expect(page).toHaveURL(new RegExp(`[?&]ref=${tally.institution.code}\\b`));
    await settled(page);
    expect((await kinds(page)).sort()).toEqual(["ADMINISTRATOR_INVITED", "INSTITUTION_ACTIVATED", "INSTITUTION_CREATED"]);
    const created = lines(page).filter({ hasText: "Institution created" });
    await expect(created).toContainText(seed.platformAdmin.email);
    await expect(lines(page).filter({ hasText: "Institution switched on" })).toHaveCount(1);
    await expect(lines(page).filter({ hasText: "Administrator invited" })).toHaveCount(1);
    await snap(page, "platform-audit-log-institution");

    // Half a code finds nothing, and the page says why.
    await filters(page).getByRole("searchbox", { name: "Email or institution code" }).fill(tally.institution.code.slice(0, 3));
    await expect(seen(page.getByRole("heading", { name: "No line matches" }))).toBeVisible();
    await expect(seen(page.getByText(/An email or a code has to be written in full\./))).toBeVisible();

    // The code on a line leads to the institution.
    await filters(page).getByRole("searchbox", { name: "Email or institution code" }).fill(tally.institution.code);
    await settled(page);
    await lines(page).filter({ hasText: "Institution created" }).getByRole("link", { name: tally.institution.code, exact: true }).click();
    await expect(page).toHaveURL(new RegExp(`/platform/institutions/${tally.institution.id}$`));
    await expect(heading(page, tally.institution.name)).toBeVisible();
  });

  test("a period narrows it, and two days the wrong way round are said next to the fields", async ({ page, browser }) => {
    test.setTimeout(240_000);
    // Enough lines for a second page, whatever ran before this.
    await knock(browser, [1, 2, 3].map((nth) => `stranger${nth}.${seed.tag}@example.test`));
    await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);
    await openPlatformLog(page);

    await filters(page).getByLabel("From").fill(dayFromToday(-30));
    await filters(page).getByLabel("To").fill(dayFromToday(-2));
    await expect(page).toHaveURL(new RegExp(`from=${dayFromToday(-30)}&to=${dayFromToday(-2)}`));
    await expect(seen(page.getByRole("heading", { name: "No line matches" }))).toBeVisible();

    await filters(page).getByLabel("To").fill(dayFromToday(-40));
    await expect(filters(page).getByRole("alert")).toHaveText("The last day is before the first day. Please check the two days.");
    await expect(log(page)).toHaveCount(0);

    await button(page, "Clear filters").click();
    await expect(page).toHaveURL(/\/platform\/audit-log$/);
    await settled(page);
    await expect(lines(page)).toHaveCount(50);

    // More than a page: the next one holds older lines.
    const whole = await callApi<PlatformPage>(page, "GET", "/platform/audit-log");
    expect(whole.page.totalElements).toBeGreaterThan(50);
    const pages = seen(page.getByRole("navigation", { name: "Pages" }));
    await expect(pages).toContainText("Showing 1 to 50 of ");
    const newest = await lines(page).first().locator("time").getAttribute("datetime");
    await pages.getByRole("button", { name: "Next" }).click();
    await expect(page).toHaveURL(/[?&]page=2\b/);
    await settled(page);
    const older = await lines(page).first().locator("time").getAttribute("datetime");
    expect(older! < newest!).toBe(true);
  });

  test("nobody but a Platform Administrator reads it", async ({ page }) => {
    test.setTimeout(240_000);
    // An institution's administrator: every permission there is, inside an institution.
    await signInFromStart(page, tally.admin.email);
    const refused = await page.request.get("/api/v1/platform/audit-log");
    expect(refused.status()).toBe(403);
    expect(await refused.text()).not.toContain(seed.platformAdmin.email);
    await page.goto("/platform/audit-log");
    await expect(page.getByRole("heading", { name: "This area is for Platform Administrators" })).toBeVisible();
    await expect(lines(page)).toHaveCount(0);

    // And nothing about signing in is in an institution's own log.
    const own = await callApi<{ content: { action: string }[] }>(page, "GET", `/institutions/${tally.institution.id}/audit-log?size=200`);
    expect(own.content.map((line) => line.action)).not.toContain("SIGNED_IN");
    expect(own.content.map((line) => line.action)).not.toContain("SIGN_IN_FAILED");
  });
});

test.describe("the audit logs are usable by everyone", () => {
  for (const colorScheme of ["light", "dark"] as const) {
    test(`no serious accessibility problems in either log (${colorScheme})`, async ({ page }) => {
      test.setTimeout(300_000);
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, tally.admin.email);

      await openLog(page);
      expect(await seriousProblems(page), "the log").toEqual([]);
      await snap(page, `audit-log-${colorScheme}`);

      await openLog(page, "?area=CASE");
      await lines(page).first().getByRole("link", { name: /Everything done to this/ }).click();
      await expect(page).toHaveURL(/[?&]subject=/);
      await settled(page);
      expect(await seriousProblems(page), "everything done to one record").toEqual([]);
      await snap(page, `audit-log-one-record-${colorScheme}`);

      await openLog(page, `?from=${dayFromToday(-30)}&to=${dayFromToday(-2)}`);
      await expect(seen(page.getByRole("heading", { name: "No line matches" }))).toBeVisible();
      expect(await seriousProblems(page), "no line matches").toEqual([]);

      await page.goto(`${base}/audit-log?from=${dayFromToday(-2)}&to=${dayFromToday(-30)}`);
      await expect(filters(page).getByRole("alert")).toBeVisible();
      expect(await seriousProblems(page), "days the wrong way round").toEqual([]);
      await snap(page, `audit-log-wrong-period-${colorScheme}`);

      // An address that leads nowhere, inside an institution.
      await page.goto(`${base}/no-such-section`);
      await expect(seen(page.getByRole("heading", { name: "We could not find that page" }))).toBeVisible();
      expect(await seriousProblems(page), "page not found").toEqual([]);
      await snap(page, `not-found-${colorScheme}`);

      await page.context().clearCookies();
      await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);
      await openPlatformLog(page);
      expect(await seriousProblems(page), "the platform's log").toEqual([]);
      await snap(page, `platform-audit-log-${colorScheme}`);

      // Every colour a kind of action can have: trouble at the door, and what was done to institutions.
      await openPlatformLog(page, "?action=SIGN_IN_FAILED");
      expect(await seriousProblems(page), "failed sign-ins").toEqual([]);
      await openPlatformLog(page, "?action=SIGN_IN_BLOCKED");
      expect(await seriousProblems(page), "blocked sign-ins").toEqual([]);
      await openPlatformLog(page, `?ref=${seed.pending.code}`);
      expect(await seriousProblems(page), "one institution").toEqual([]);
      await snap(page, `platform-audit-log-institution-${colorScheme}`);

      await page.goto("/platform/no-such-section");
      await expect(seen(page.getByRole("heading", { name: "We could not find that page" }))).toBeVisible();
      expect(await seriousProblems(page), "page not found in the console").toEqual([]);
    });
  }

  test("the keyboard alone narrows the log, follows a line and takes the file", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.admin.email);
    await openLog(page);

    // The area is an ordinary list: typing its first letters chooses it.
    const area = filters(page).getByRole("combobox", { name: "Area" });
    await area.focus();
    await area.selectOption({ label: "Cases" });
    await expect(page).toHaveURL(/[?&]area=CASE\b/);
    await settled(page);
    // Narrowing does not throw the reader out of the filter they are in.
    await expect(area).toBeFocused();

    // A line's links are reached with Tab, in the order they are read: the record, then its story.
    const first = lines(page).first();
    const record = first.getByRole("link").first();
    await record.focus();
    await page.keyboard.press("Tab");
    await expect(first.getByRole("link", { name: /Everything done to this/ })).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(page).toHaveURL(/[?&]subject=/);
    await settled(page);

    // The way back is a link as well.
    const whole = seen(page.getByRole("link", { name: "Show the whole log" }));
    await whole.focus();
    await page.keyboard.press("Enter");
    await expect(page).toHaveURL(new RegExp(`${base}/audit-log$`));
    await settled(page);

    // And the file is a button: Enter takes it.
    const started = page.waitForEvent("download");
    await button(page, "Download as CSV").focus();
    await page.keyboard.press("Enter");
    expect((await started).suggestedFilename()).toMatch(/\.csv$/);
  });

  test("a question about cancelling says what is kept, not \u201cCancel\u201d twice", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.admin.email);
    await callApi(page, "POST", `/institutions/${tally.institution.id}/members/invitations`, {
      email: `sent.in.error.${seed.tag.toLowerCase()}@e2e.civicdesk.test`,
      displayName: "Sent In Error",
      roles: ["STAFF"],
    });
    await page.goto(`${base}/members?status=INVITED`);
    await expect(heading(page, "People")).toBeVisible();

    await rowAction(page, "Sent In Error", "Cancel invitation");
    const sure = question(page, /Sent In Error/);
    await expect(sure).toBeVisible();
    await expect(sure.getByRole("button", { name: "Cancel", exact: true })).toHaveCount(0);
    expect(await seriousProblems(page), "cancelling an invitation").toEqual([]);
    await snap(page, "cancel-question");
    // The way out says what stays as it is.
    await sure.getByRole("button", { name: "Keep the invitation", exact: true }).click();
    await expect(sure).toBeHidden();
    await expect(seen(page.getByText("Sent In Error", { exact: true }))).toBeVisible();

    // And the other button does what it says.
    await rowAction(page, "Sent In Error", "Cancel invitation");
    await question(page, /Sent In Error/).getByRole("button", { name: "Cancel invitation", exact: true }).click();
    await expect(seen(page.getByText("Sent In Error", { exact: true }))).toHaveCount(0);

    // Both the invitation and taking it back are lines in the log, about the same person.
    await openLog(page, "?area=MEMBER");
    const first = lines(page).first();
    await expect(first).toContainText(`sent.in.error.${seed.tag.toLowerCase()}@e2e.civicdesk.test`);
    await first.getByRole("link", { name: /Everything done to this/ }).click();
    await settled(page);
    await expect(lines(page)).toHaveCount(2);
    await expect(lines(page).last()).toHaveAttribute("data-action", "INVITED");
  });
});
