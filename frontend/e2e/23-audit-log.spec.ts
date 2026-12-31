import { readFileSync } from "node:fs";

import { expect, test, type Locator, type Page } from "@playwright/test";

import { callApi, menuLabels, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";
import { dayFromToday } from "./watch-data";

const seed = loadSeed();
const tally = seed.tally;
const base = `/i/${tally.institution.id}`;
const api = `/institutions/${tally.institution.id}`;

/** Pages that were left stay alive, hidden: "on the page" means on the part that can be seen. */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name, exact: true }));
const log = (page: Page) => seen(page.getByRole("region", { name: "Audit log", exact: true }));
const lines = (page: Page) => seen(page.getByTestId("audit-line"));
const filters = (page: Page) => seen(page.getByRole("group", { name: "Narrow the log" }));
const pages = (page: Page) => seen(page.getByRole("navigation", { name: "Pages" }));

/** A day the way the app writes it: 27 December 2026. */
function longDay(day: string): string {
  const [year, month, date] = day.split("-").map(Number);
  return new Intl.DateTimeFormat("en-GB", { dateStyle: "long" }).format(new Date(year, month - 1, date));
}

/** The log on screen has been read, and is not about to change. */
async function settled(page: Page) {
  await expect(log(page)).toHaveAttribute("aria-busy", "false");
}

async function openLog(page: Page, query = "") {
  await page.goto(`${base}/audit-log${query}`);
  await expect(heading(page, "Audit log")).toBeVisible();
  await settled(page);
}

/** What every line on screen says in one of its parts, top to bottom. */
async function each(page: Page, part: "audit-who" | "audit-what"): Promise<string[]> {
  return (await lines(page).getByTestId(part).allInnerTexts()).map((said) => said.trim());
}

interface Line {
  occurredAt: string;
  area: string;
  action: string;
  actor: { membershipId: string; displayName: string } | null;
  subject: { id: string | null; reference: string | null } | null;
  summary: string;
}
interface LogPage {
  content: Line[];
  page: { totalElements: number; totalPages: number };
}

test.describe("the audit log of an institution", () => {
  test("the administrator reads who did what, the newest first, and follows a line to its record", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.admin.email);
    await page.getByRole("navigation", { name: "Main menu" }).getByRole("link", { name: "Audit log" }).click();
    await expect(page).toHaveURL(new RegExp(`${base}/audit-log$`));
    await expect(heading(page, "Audit log")).toBeVisible();
    await expect(page).toHaveTitle(/Audit log/);
    await settled(page);

    // What it is, and that it is only read.
    await expect(seen(page.getByText(`Who did what in ${tally.institution.name}, and when. The newest line comes first.`))).toBeVisible();
    await expect(seen(page.getByText("This is a record. Nothing in it can be changed or removed, by anyone."))).toBeVisible();
    await expect(log(page).getByRole("button")).toHaveCount(0);
    await expect(log(page).getByRole("textbox")).toHaveCount(0);

    // The newest first: every line is as old as the one above it, or older.
    const times = await lines(page).locator("time").evaluateAll((all) => all.map((one) => one.getAttribute("datetime") ?? ""));
    expect(times.length).toBeGreaterThan(20);
    expect(times.length).toBeLessThanOrEqual(50);
    expect([...times].sort().reverse()).toEqual(times);
    const whole = await callApi<LogPage>(page, "GET", `${api}/audit-log`);
    expect(times[0]).toBe(whole.content[0].occurredAt);
    await expect(pages(page)).toContainText(`of ${whole.page.totalElements}`);
    await snap(page, "audit-log");

    // A line says when, who, in which area and what happened, and names the record.
    const closed = lines(page).filter({ hasText: "The fuser unit was replaced on site." });
    await expect(closed).toHaveCount(1);
    await expect(closed.getByTestId("audit-who")).toHaveText(tally.officer.displayName);
    await expect(closed).toContainText("Cases");
    await expect(closed.getByTestId("audit-what")).toHaveText(
      "Status changed: Under inspection to Closed. The fuser unit was replaced on site.",
    );
    await expect(closed.locator("time")).toHaveText(/\d{1,2} \w+ \d{4}/);
    const number = (await closed.getByRole("link").first().innerText()).trim();
    expect(number).toMatch(/^IT-\d{4}-\d{4}$/);

    // What the platform's administration did has no member's name on it.
    await page.goto(`${base}/audit-log?area=MEMBER`);
    await settled(page);
    const invited = lines(page).filter({ hasText: tally.admin.email }).filter({ hasText: "Platform administration" });
    await expect(invited).toHaveCount(1);
    // A person has no page of their own: the email is written, not linked.
    await expect(invited.getByRole("link", { name: tally.admin.email, exact: true })).toHaveCount(0);

    // The record is one click away.
    await openLog(page, "?area=CASE");
    await lines(page).filter({ hasText: "The fuser unit was replaced on site." }).getByRole("link", { name: number, exact: true }).click();
    await expect(page).toHaveURL(new RegExp(`${base}/cases/[0-9a-f-]+$`));
    await expect(seen(page.getByRole("heading", { level: 1 }))).toContainText("Printer prints grey pages");

    // A department has no page of its own: its code leads to the list, searched for it.
    await openLog(page, "?area=STRUCTURE");
    await expect(lines(page)).toHaveCount(4);
    await lines(page).filter({ hasText: "Records Branch" }).getByRole("link", { name: "REC", exact: true }).click();
    await expect(page).toHaveURL(new RegExp(`${base}/departments\\?q=REC$`));
    await expect(heading(page, "Departments")).toBeVisible();
    await expect(seen(page.getByText("Records Branch", { exact: true }))).toBeVisible();
    await expect(seen(page.getByText("Finance Division", { exact: true }))).toHaveCount(0);
    await openLog(page, "?area=STRUCTURE");
    await lines(page).filter({ hasText: "Kandy District Office" }).getByRole("link", { name: "KDY", exact: true }).click();
    await expect(page).toHaveURL(new RegExp(`${base}/locations\\?q=KDY$`));
    await expect(seen(page.getByText("Kandy District Office", { exact: true }))).toBeVisible();
  });

  test("the log is narrowed by area, person and period, and the address remembers it", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.admin.email);
    await openLog(page);

    // One area.
    await filters(page).getByRole("combobox", { name: "Area" }).selectOption({ label: "Assets" });
    await expect(page).toHaveURL(/[?&]area=ASSET\b/);
    await settled(page);
    const assets = await callApi<LogPage>(page, "GET", `${api}/audit-log?area=ASSET`);
    await expect(lines(page)).toHaveCount(assets.content.length);
    expect(await lines(page).evaluateAll((all) => [...new Set(all.map((one) => one.getAttribute("data-area")))])).toEqual(["ASSET"]);
    // A day inside a sentence is written the way the rest of the app writes days.
    await expect(
      lines(page).filter({ hasText: "Beyond economical repair, as the board of survey found." }).getByTestId("audit-what"),
    ).toHaveText(
      `Disposed: Condemned on ${longDay(dayFromToday(-3))}. Beyond economical repair, as the board of survey found. (CEN/BOS/2026/02)`,
    );
    await snap(page, "audit-log-assets");

    // And one person in it: the people of the institution, by name.
    const person = filters(page).getByRole("combobox", { name: "Person" });
    expect((await person.locator("option").allInnerTexts()).map((name) => name.trim())).toEqual([
      "Anyone",
      tally.officer.displayName,
      tally.floating.displayName,
      tally.teller.displayName,
      tally.admin.displayName,
      tally.keeper.displayName,
      tally.clerk.displayName,
      tally.manager.displayName,
    ]);
    await person.selectOption({ label: tally.officer.displayName });
    await expect(page).toHaveURL(/[?&]actor=[0-9a-f-]+/);
    await settled(page);
    await expect(lines(page)).toHaveCount(assets.content.length);
    expect([...new Set(await each(page, "audit-who"))]).toEqual([tally.officer.displayName]);

    // Somebody who did nothing there: said in words, with the way back.
    await person.selectOption({ label: tally.clerk.displayName });
    await expect(seen(page.getByRole("heading", { name: "No line matches" }))).toBeVisible();
    await expect(seen(page.getByText("Try a longer period, another person or another area."))).toBeVisible();
    await expect(lines(page)).toHaveCount(0);

    // The same person in every area: the two cases they reported, and their joining.
    await filters(page).getByRole("combobox", { name: "Area" }).selectOption({ label: "Every area" });
    await settled(page);
    expect([...new Set(await each(page, "audit-who"))]).toEqual([tally.clerk.displayName]);
    expect(await lines(page).evaluateAll((all) => all.map((one) => one.getAttribute("data-action")))).toEqual([
      "REPORTED",
      "REPORTED",
      "JOINED",
    ]);

    // A reload, or a link sent to somebody else, shows the same lines.
    const narrowedTo = await each(page, "audit-what");
    await page.reload();
    await expect(heading(page, "Audit log")).toBeVisible();
    await settled(page);
    await expect(filters(page).getByRole("combobox", { name: "Person" })).toHaveValue(/[0-9a-f-]{36}/);
    expect(await each(page, "audit-what")).toEqual(narrowedTo);

    // "Clear filters" brings everything back.
    await button(page, "Clear filters").click();
    await expect(page).toHaveURL(new RegExp(`${base}/audit-log$`));
    await settled(page);
    await expect(filters(page).getByRole("combobox", { name: "Person" })).toHaveValue("");
    await expect(button(page, "Clear filters")).toHaveCount(0);

    // A period: everything was done today, nothing tomorrow and nothing before yesterday.
    await filters(page).getByLabel("From").fill(dayFromToday(-1));
    await filters(page).getByLabel("To").fill(dayFromToday(0));
    await expect(page).toHaveURL(new RegExp(`from=${dayFromToday(-1)}&to=${dayFromToday(0)}`));
    await settled(page);
    expect(await lines(page).count()).toBeGreaterThan(20);
    await filters(page).getByLabel("From").fill(dayFromToday(-30));
    await filters(page).getByLabel("To").fill(dayFromToday(-2));
    await expect(seen(page.getByRole("heading", { name: "No line matches" }))).toBeVisible();

    // Two days the wrong way round are said next to the fields, and nothing is asked for or handed out.
    await filters(page).getByLabel("To").fill(dayFromToday(-40));
    await expect(filters(page).getByRole("alert")).toHaveText("The last day is before the first day. Please check the two days.");
    await expect(filters(page).getByLabel("To")).toHaveAttribute("aria-invalid", "true");
    await expect(seen(page.getByRole("region", { name: "Audit log", exact: true }))).toHaveCount(0);
    await expect(button(page, "Download as CSV")).toBeDisabled();
    await snap(page, "audit-log-wrong-period");
    await button(page, "Clear filters").click();
    await settled(page);
    expect(await lines(page).count()).toBeGreaterThan(20);
  });

  test("everything done to one record is one click from any of its lines", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.admin.email);
    await openLog(page, "?area=CASE");

    const closed = lines(page).filter({ hasText: "The fuser unit was replaced on site." });
    const number = (await closed.getByRole("link").first().innerText()).trim();
    // The link says which record, also to somebody who hears the page instead of seeing it.
    await closed.getByRole("link", { name: `Everything done to this: ${number}`, exact: true }).click();
    await expect(page).toHaveURL(/[?&]subject=[0-9a-f-]{36}/);
    await settled(page);
    await expect(seen(page.getByText(`Everything done to ${number}`, { exact: true }))).toBeVisible();

    // Reported, given to the officer, inspected and closed: the whole story, newest first.
    const story = await lines(page).evaluateAll((all) => all.map((one) => one.getAttribute("data-action")));
    expect(story[story.length - 1]).toBe("REPORTED");
    expect(story.filter((action) => action === "STATUS_CHANGED")).toHaveLength(2);
    expect(story).toContain("ASSIGNED");
    for (const line of await lines(page).all()) {
      await expect(line.getByRole("link", { name: number, exact: true })).toBeVisible();
      // On the page of one record's lines, the way to them is not offered again.
      await expect(line.getByRole("link", { name: /Everything done to this/ })).toHaveCount(0);
    }
    await expect(lines(page)).toHaveCount(4);
    await snap(page, "audit-log-one-record");

    // And back to everything.
    await seen(page.getByRole("link", { name: "Show the whole log" })).click();
    await expect(page).toHaveURL(new RegExp(`${base}/audit-log$`));
    await settled(page);
    await expect(seen(page.getByText(`Everything done to ${number}`, { exact: true }))).toHaveCount(0);
    expect(await lines(page).count()).toBeGreaterThan(20);
  });

  test("the log is downloaded as a CSV file with the same narrowing, and taking it is written down", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.admin.email);
    await openLog(page, "?area=CASE");
    const cases = await callApi<LogPage>(page, "GET", `${api}/audit-log?area=CASE`);

    const started = page.waitForEvent("download");
    await button(page, "Download as CSV").click();
    const saved = await started;
    const name = saved.suggestedFilename();
    expect(name).toMatch(/\.csv$/);
    // Said at once, since a browser may save a file without showing anything. (Looked at first: it fades.)
    await expect(page.getByText(`${name} was downloaded. That it was taken is now a line in the log.`)).toBeVisible();
    const text = readFileSync(await saved.path(), "utf8");
    const rows = text.trim().split(/\r?\n/);
    expect(rows[0].replace(/^\uFEFF/, "")).toBe("When,Who,Area,Action,Record,What happened");
    // One row per line of the search on screen, and nothing from the other areas.
    expect(rows.length - 1).toBe(cases.page.totalElements);
    expect(text).toContain("The fuser unit was replaced on site.");
    expect(text).not.toContain("Beyond economical repair");

    // Taking the log is itself a line, with who took it.
    await openLog(page, "?area=AUDIT");
    const taken = lines(page).first();
    await expect(taken).toHaveAttribute("data-action", "LOG_DOWNLOADED");
    await expect(taken.getByTestId("audit-who")).toHaveText(tally.admin.displayName);
    await expect(taken.getByTestId("audit-what")).toContainText(String(cases.page.totalElements));
    await expect(taken.getByRole("link")).toHaveCount(0);
    await snap(page, "audit-log-downloaded");

    // More lines than a file may hold: the backend refuses, and the message says what to do.
    // (The one answer that is made up in these tests: the real one takes more than 10,000 lines.)
    await page.route("**/audit-log.csv*", (route) =>
      route.fulfill({
        status: 400,
        contentType: "application/problem+json",
        body: JSON.stringify({
          type: "about:blank",
          title: "Bad Request",
          status: 400,
          detail: "The search finds more than 10000 lines.",
          code: "audit.download-too-large",
        }),
      }),
    );
    await openLog(page);
    await button(page, "Download as CSV").click();
    await expect(page.getByText("The file could not be downloaded")).toBeVisible();
    await expect(page.getByText(/More than 10,000 lines match/)).toBeVisible();
    await expect(page.getByText(/Narrow it down \(a shorter period, one person or one area\) and download again\./)).toBeVisible();
    await snap(page, "audit-log-too-large");
    await page.unroute("**/audit-log.csv*");
  });

  test("an IT Officer and ordinary staff are shut out", async ({ page }) => {
    test.setTimeout(240_000);
    for (const who of [tally.officer, tally.clerk]) {
      await page.context().clearCookies();
      await signInFromStart(page, who.email);
      expect(await menuLabels(page), who.displayName).not.toContain("Audit log");
      await page.goto(`${base}/audit-log`);
      await expect(seen(page.getByRole("heading", { name: "We could not find that page" }))).toBeVisible();
      await expect(lines(page)).toHaveCount(0);
      await expect(button(page, "Download as CSV")).toHaveCount(0);
      for (const name of ["audit-log", "audit-log.csv"]) {
        const refused = await page.request.get(`/api/v1${api}/${name}`);
        expect(refused.status(), `${who.displayName}: ${name}`).toBe(403);
      }
    }
  });

  test("an administrator of another institution, and the platform's, see nothing of it", async ({ page }) => {
    test.setTimeout(240_000);
    // With every permission there is, but in another institution.
    await signInFromStart(page, seed.admin.email);
    for (const name of ["audit-log", "audit-log.csv", "audit-log?area=MEMBER"]) {
      const answer = await page.request.get(`/api/v1${api}/${name}`);
      expect([403, 404], name).toContain(answer.status());
      expect(await answer.text()).not.toContain(tally.clerk.displayName);
    }
    await page.goto(`${base}/audit-log`);
    await expect(page.getByRole("heading", { name: "This institution cannot be opened" })).toBeVisible();
    await expect(lines(page)).toHaveCount(0);

    // And their own log holds nothing of the other institution.
    const own = await page.request.get(`/api/v1/institutions/${seed.institution.id}/audit-log?size=200`);
    expect(own.status()).toBe(200);
    expect(await own.text()).not.toContain(tally.clerk.email);

    // The platform's administration runs institutions, and does not read inside them.
    await page.context().clearCookies();
    await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);
    const refused = await page.request.get(`/api/v1${api}/audit-log`);
    expect([403, 404]).toContain(refused.status());
    expect(await refused.text()).not.toContain(tally.clerk.displayName);
  });

  test("more lines than a page holds are reached page by page", async ({ page }) => {
    test.setTimeout(240_000);
    // Another institution, so that the lines made here do not push the others off their page.
    const store = seed.store;
    const storeApi = `/institutions/${store.institution.id}`;
    await signInFromStart(page, store.admin.email);
    // Every download of the log leaves a line: a quick way to more than fifty of them.
    for (let taken = 0; taken < 55; taken += 1) {
      const file = await page.request.get(`/api/v1${storeApi}/audit-log.csv?area=AUDIT`);
      expect(file.status()).toBe(200);
    }
    const whole = await callApi<LogPage>(page, "GET", `${storeApi}/audit-log`);
    expect(whole.page.totalElements).toBeGreaterThan(55);

    await page.goto(`/i/${store.institution.id}/audit-log`);
    await expect(heading(page, "Audit log")).toBeVisible();
    await settled(page);
    await expect(lines(page)).toHaveCount(50);
    await expect(pages(page)).toContainText(`Showing 1 to 50 of ${whole.page.totalElements}`);
    await expect(pages(page).getByRole("button", { name: "Previous" })).toBeDisabled();
    const newest = await lines(page).first().locator("time").getAttribute("datetime");

    await pages(page).getByRole("button", { name: "Next" }).click();
    await expect(page).toHaveURL(/[?&]page=2\b/);
    await settled(page);
    await expect(pages(page)).toContainText("Showing 51 to ");
    const older = await lines(page).first().locator("time").getAttribute("datetime");
    expect(older! < newest!).toBe(true);

    // A page that does not exist (a link from when the log was narrowed differently) lands on the last one.
    await page.goto(`/i/${store.institution.id}/audit-log?area=AUDIT&page=9`);
    await expect(page).toHaveURL(/[?&]page=2\b/);
    await settled(page);
    expect(await lines(page).evaluateAll((all) => [...new Set(all.map((one) => one.getAttribute("data-action")))])).toEqual([
      "LOG_DOWNLOADED",
    ]);
  });
});
