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
const report = (page: Page) => seen(page.getByTestId("report"));
const figure = (page: Page, name: string) => seen(page.getByTestId(`figure-${name}`));
const card = (page: Page, name: string) => seen(page.getByTestId(name));
const tabs = (page: Page) => seen(page.getByRole("navigation", { name: "Reports" }));
const periods = (page: Page) => seen(page.getByRole("group", { name: "Period" }));
const splits = (page: Page) => seen(page.getByRole("group", { name: "Split by" }));
const covers = (page: Page) => seen(page.getByTestId("report-covers"));
/** A line of a table, by everything it says: its name and its numbers. */
const line = (within: Locator, says: string) => within.getByRole("row", { name: says, exact: true });

/** A day the way the reports write it: 27 December 2026. */
function longDay(day: string): string {
  const [year, month, date] = day.split("-").map(Number);
  return new Intl.DateTimeFormat("en-GB", { dateStyle: "long" }).format(new Date(year, month - 1, date));
}

/** The report on screen has been counted, and is not about to change. */
async function counted(page: Page) {
  await expect(report(page)).toHaveAttribute("aria-busy", "false");
}

async function openReports(page: Page, query = "") {
  await page.goto(`${base}/reports${query}`);
  await expect(heading(page, "Reports")).toBeVisible();
}

test.describe("reports", () => {
  test("the administrator gets every report, and the cases add up", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.admin.email);
    await page.getByRole("navigation", { name: "Main menu" }).getByRole("link", { name: "Reports" }).click();
    await expect(page).toHaveURL(new RegExp(`${base}/reports$`));
    await expect(heading(page, "Reports")).toBeVisible();
    await expect(page).toHaveTitle(/Reports/);

    expect((await tabs(page).getByRole("link").allInnerTexts()).map((label) => label.trim())).toEqual([
      "Cases",
      "Repair times",
      "Breakdowns",
      "Workload",
      "Assets",
      "Maintenance",
    ]);
    await expect(tabs(page).getByRole("link", { name: "Cases" })).toHaveAttribute("aria-current", "page");

    // The last 30 days, both ends counted, without having been asked for.
    await counted(page);
    await expect(covers(page)).toHaveText(`Counted from ${longDay(dayFromToday(-29))} to ${longDay(dayFromToday(0))}.`);
    await expect(periods(page).getByRole("button", { name: "Last 30 days" })).toHaveAttribute("aria-pressed", "true");

    // Headline numbers first, each with what was counted in plain words.
    await expect(figure(page, "opened")).toContainText("4");
    await expect(figure(page, "opened")).toContainText("Cases reported in this period");
    await expect(figure(page, "closed")).toContainText("1");
    await expect(figure(page, "open-now")).toContainText("3");
    await expect(figure(page, "open-now")).toContainText("At this moment, whatever the period");

    // Then a chart, and the same numbers as a table under it, in the words the cases use.
    const movement = card(page, "chart-movement");
    await expect(movement.getByRole("heading", { name: "Opened and closed, by type" })).toBeVisible();
    await expect(movement.getByRole("img", { name: /Bar chart: Opened and closed, by type/ })).toBeVisible();
    await expect(movement.getByTestId("chart").locator("svg")).toBeVisible();
    await expect(movement).toContainText("Opened");
    await expect(line(movement, "Type Opened Closed Open now")).toBeVisible();
    await expect(line(movement, "Equipment repair 3 1 2")).toBeVisible();
    await expect(line(movement, "Request for help 1 0 1")).toBeVisible();
    await snap(page, "reports-cases");

    // Split another way: the address remembers, the chart and the table follow.
    await splits(page).getByRole("button", { name: "Department" }).click();
    await expect(page).toHaveURL(/by=department/);
    await expect(movement.getByRole("heading", { name: "Opened and closed, by department" })).toBeVisible();
    await expect(line(movement, "Finance Division 2 0 2")).toBeVisible();
    await expect(line(movement, "Records Branch 2 1 1")).toBeVisible();
    await splits(page).getByRole("button", { name: "Category" }).click();
    await expect(line(movement, "Printer 2 1 1")).toBeVisible();
    await expect(line(movement, "Network or internet 1 0 1")).toBeVisible();

    // What is open now, by stage and by age. Their charts say everything, so their tables
    // are for screen readers only.
    const stage = card(page, "chart-stage");
    await expect(stage.getByRole("img", { name: /Bar chart: Open now, by stage/ })).toBeVisible();
    await expect(line(stage, "Reported 2")).toHaveCount(1);
    await expect(line(stage, "Being inspected 1")).toHaveCount(1);
    const age = card(page, "chart-age");
    await expect(line(age, "Less than 7 days ago 3")).toHaveCount(1);
    await expect(line(age, "More than 30 days ago 0")).toHaveCount(1);
  });

  test("the period and what a report is narrowed to live in the address", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.officer.email);
    await openReports(page);
    await counted(page);

    // --- a quick choice
    await periods(page).getByRole("button", { name: "Last 90 days" }).click();
    await expect(page).toHaveURL(/period=90d/);
    await expect(covers(page)).toHaveText(`Counted from ${longDay(dayFromToday(-89))} to ${longDay(dayFromToday(0))}.`);
    await expect(figure(page, "opened")).toContainText("4");

    // --- days chosen by hand start at the days on screen
    await periods(page).getByRole("button", { name: "Choose days" }).click();
    const from = seen(page.getByLabel("From", { exact: true }));
    const to = seen(page.getByLabel("To", { exact: true }));
    await expect(from).toHaveValue(dayFromToday(-89));
    await expect(to).toHaveValue(dayFromToday(0));
    await expect(page.getByText("Both days are counted.")).toBeVisible();
    await expect(page).toHaveURL(new RegExp(`period=own&from=${dayFromToday(-89)}&to=${dayFromToday(0)}`));

    // A period that ends before it begins is said next to the fields, and nothing is asked for.
    await to.fill(dayFromToday(-100));
    await expect(page.getByRole("alert").filter({ hasText: "The last day is before the first day." })).toBeVisible();
    await expect(from).toHaveAttribute("aria-invalid", "true");
    await expect(report(page)).toHaveCount(0);
    await expect(button(page, "Download as CSV")).toBeDisabled();
    await snap(page, "reports-period-wrong");

    // More than a year is too much.
    await from.fill(dayFromToday(-500));
    await expect(page.getByRole("alert").filter({ hasText: "A report covers one year at most." })).toBeVisible();
    await expect(report(page)).toHaveCount(0);

    // Days long before anything happened: nothing was opened then, but what is open now is open.
    await from.fill(dayFromToday(-110));
    await counted(page);
    await expect(covers(page)).toHaveText(`Counted from ${longDay(dayFromToday(-110))} to ${longDay(dayFromToday(-100))}.`);
    await expect(figure(page, "opened")).toContainText("0");
    await expect(figure(page, "open-now")).toContainText("3");
    await expect(card(page, "chart-movement")).toContainText("No case was opened or closed in this period.");
    await expect(card(page, "chart-movement").getByTestId("chart")).toHaveCount(0);

    // --- another report keeps the period, and an empty one says so instead of drawing nothing
    await tabs(page).getByRole("link", { name: "Breakdowns" }).click();
    await expect(page).toHaveURL(/report=breakdowns/);
    await expect(page).toHaveURL(new RegExp(`from=${dayFromToday(-110)}&to=${dayFromToday(-100)}`));
    await counted(page);
    await expect(report(page).getByRole("heading", { name: "No equipment repair was reported in this period" })).toBeVisible();
    await expect(report(page).getByTestId("chart")).toHaveCount(0);
    await snap(page, "reports-empty");
    await tabs(page).getByRole("link", { name: "Repair times" }).click();
    await counted(page);
    await expect(report(page).getByRole("heading", { name: "No repair was closed in this period" })).toBeVisible();
    await tabs(page).getByRole("link", { name: "Maintenance" }).click();
    await counted(page);
    await expect(report(page).getByRole("heading", { name: "No maintenance was done in this period" })).toBeVisible();

    // --- back to the last 30 days, narrowed to one department
    await tabs(page).getByRole("link", { name: "Breakdowns" }).click();
    await periods(page).getByRole("button", { name: "Last 30 days" }).click();
    await expect(page).not.toHaveURL(/from=|period=/);
    await counted(page);
    await expect(figure(page, "repairs")).toContainText("3");
    await expect(splits(page).getByRole("button")).toHaveText(["Category", "Department", "Location"]);

    const department = seen(page.getByRole("combobox", { name: "Department" }));
    await department.selectOption({ label: tally.records.name });
    await expect(page).toHaveURL(new RegExp(`department=${tally.records.id}`));
    await counted(page);
    await expect(figure(page, "repairs")).toContainText("2");
    // One department has one line by department, which says nothing: that split is gone.
    await expect(splits(page).getByRole("button")).toHaveText(["Category", "Location"]);

    // The narrowing goes along to the next report, and survives a reload: a link can be shared.
    await tabs(page).getByRole("link", { name: "Cases" }).click();
    await counted(page);
    await expect(figure(page, "opened")).toContainText("2");
    await expect(figure(page, "open-now")).toContainText("1");
    await page.reload();
    await counted(page);
    await expect(figure(page, "opened")).toContainText("2");
    await expect(seen(page.getByRole("combobox", { name: "Department" }))).toHaveValue(tally.records.id);

    // And one location on top of it.
    await seen(page.getByRole("combobox", { name: "Location" })).selectOption({ label: tally.branch.name });
    // Nothing at all there: said in words, without a row of zeros and empty charts.
    await expect(report(page).getByRole("heading", { name: "Nothing was reported in this period" })).toBeVisible();
    await expect(figure(page, "opened")).toHaveCount(0);
    await expect(report(page).getByTestId("chart")).toHaveCount(0);

    // A department that is not of this institution is refused in plain words.
    await openReports(page, `?department=${seed.desk.finance.id}`);
    await expect(report(page).getByRole("heading", { name: "This report could not be loaded" })).toBeVisible();
    await expect(report(page)).toContainText("That department is not part of this institution.");
  });

  test("repair times, breakdowns and workload say what happened", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.officer.email);

    // --- repair times: one repair, closed the day it was reported
    await openReports(page, "?report=repair-turnaround");
    await counted(page);
    await expect(figure(page, "closed")).toContainText("1");
    await expect(figure(page, "median")).toContainText("0 days");
    await expect(figure(page, "median")).toContainText("half took less, half took more");
    await expect(figure(page, "longest")).toContainText("0 days");
    const times = card(page, "chart-turnaround");
    // No time at all is still a time: the chart is drawn, not swapped for "nothing".
    await expect(times.getByRole("img", { name: /Bar chart: Median time, by category/ })).toBeVisible();
    await expect(line(times, "Printer 1 0 days 0 days 0 days")).toBeVisible();
    await expect(times).toContainText("Service requests, cancelled cases and repairs that are still open are left out.");
    await snap(page, "reports-repair-times");

    // --- breakdowns: what, where, and which equipment
    await tabs(page).getByRole("link", { name: "Breakdowns" }).click();
    await counted(page);
    await expect(figure(page, "repairs")).toContainText("3");
    const broken = card(page, "chart-breakdowns");
    await expect(line(broken, "Printer 2 67%")).toBeVisible();
    await expect(line(broken, "Computer 1 33%")).toBeVisible();
    await splits(page).getByRole("button", { name: "Location" }).click();
    await expect(line(broken, "Head Office 2 67%")).toBeVisible();
    await expect(line(broken, "Kandy District Office 1 33%")).toBeVisible();

    const most = card(page, "most-repaired");
    await expect(most.getByRole("listitem")).toHaveCount(2);
    await expect(most.getByRole("listitem").first()).toContainText(tally.printer.assetNumber);
    await expect(most.getByRole("listitem").first()).toContainText(tally.printer.description);
    await expect(most.getByRole("listitem").first()).toContainText("2 repairs");
    await expect(most.getByRole("listitem").nth(1)).toContainText("1 repair");
    await expect(most.getByRole("listitem").nth(1)).not.toContainText("1 repairs");
    await snap(page, "reports-breakdowns");

    // The equipment that keeps breaking is one click away.
    await most.getByRole("link", { name: tally.printer.assetNumber }).click();
    await expect(page).toHaveURL(new RegExp(`${base}/assets/${tally.printer.id}$`));
    await expect(heading(page, tally.printer.description)).toBeVisible();

    // --- workload: everyone who may work on cases, also with nothing
    await openReports(page, "?report=workload");
    await counted(page);
    // No department or location here: it is about the IT staff as a whole.
    await expect(seen(page.getByRole("combobox"))).toHaveCount(0);
    await expect(figure(page, "with-someone")).toContainText("2");
    await expect(figure(page, "with-no-one")).toContainText("1");
    await expect(figure(page, "closed")).toContainText("1");
    const work = card(page, "chart-workload");
    await expect(line(work, "Person Open now Closed in this period Average time to close")).toBeVisible();
    await expect(line(work, `${tally.officer.displayName} 2 1 0 days`)).toBeVisible();
    // Nothing closed means no time to speak of: a dash, not a zero.
    await expect(line(work, `${tally.admin.displayName} 0 0 \u2013`)).toBeVisible();
    await expect(line(work, "Not given to anyone 1 0 \u2013")).toBeVisible();
    await snap(page, "reports-workload");
  });

  test("an Asset Manager gets the register and the maintenance, with the money", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.keeper.email);
    expect(await menuLabels(page)).toContain("Reports");
    await openReports(page);

    expect((await tabs(page).getByRole("link").allInnerTexts()).map((label) => label.trim())).toEqual([
      "Assets",
      "Maintenance",
    ]);
    await counted(page);
    // The register is as it is today: there is no period to choose.
    await expect(periods(page)).toHaveCount(0);
    await expect(covers(page)).toHaveText(`The register as it is today, ${longDay(dayFromToday(0))}.`);

    await expect(figure(page, "in-register")).toContainText("4");
    await expect(figure(page, "disposed")).toContainText("1");
    await expect(figure(page, "value")).toContainText("Rs. 381,500.50");
    await expect(figure(page, "value")).toContainText("2 assets have no cost written down, so the real value is higher.");

    const assets = card(page, "chart-assets");
    await expect(assets.getByRole("heading", { name: "Assets, by status" })).toBeVisible();
    await expect(line(assets, "Status Assets Share Purchase value")).toBeVisible();
    await expect(line(assets, "In use 2 50% Rs. 381,500.50")).toBeVisible();
    await expect(line(assets, "In store 2 50% Rs. 0.00")).toBeVisible();

    await splits(page).getByRole("button", { name: "Department" }).click();
    await expect(line(assets, "No department 2 50% Rs. 0.00")).toBeVisible();
    await expect(line(assets, `${tally.finance.name} 1 25% Rs. 285,000.50`)).toBeVisible();
    await expect(line(assets, `${tally.records.name} 1 25% Rs. 96,500.00`)).toBeVisible();

    // The same lines, measured by what they cost.
    const show = seen(page.getByRole("group", { name: "Show" }));
    await show.getByRole("button", { name: "Purchase value" }).click();
    await expect(page).toHaveURL(/measure=value/);
    await expect(show.getByRole("button", { name: "Purchase value" })).toHaveAttribute("aria-pressed", "true");
    await expect(assets.getByTestId("chart")).toBeVisible();
    await snap(page, "reports-assets-value");
    await show.getByRole("button", { name: "Number of assets" }).click();
    await expect(page).not.toHaveURL(/measure=/);

    const warranty = card(page, "chart-warranty");
    await expect(line(warranty, "Already ended 1")).toHaveCount(1);
    await expect(line(warranty, "Ends within 30 days 1")).toHaveCount(1);
    await expect(line(warranty, "Runs longer than that 1")).toHaveCount(1);
    await expect(line(warranty, "Not written down 1")).toHaveCount(1);
    await snap(page, "reports-assets");

    // One location only.
    await seen(page.getByRole("combobox", { name: "Location" })).selectOption({ label: tally.branch.name });
    await counted(page);
    await expect(figure(page, "in-register")).toContainText("1");
    await expect(figure(page, "value")).toContainText("Rs. 285,000.50");
    await expect(figure(page, "value")).toContainText("Every asset has its cost written down.");
    await expect(splits(page).getByRole("button")).toHaveText(["Status", "Category", "Condition", "Department"]);

    // --- maintenance, which has a period again and keeps the location
    await tabs(page).getByRole("link", { name: "Maintenance" }).click();
    await counted(page);
    await expect(periods(page)).toBeVisible();
    await expect(figure(page, "records")).toContainText("1");
    await expect(figure(page, "cost")).toContainText("Rs. 0.00");
    await expect(figure(page, "cost")).toContainText("1 record has no cost written down, so the real cost is higher.");
    await seen(page.getByRole("combobox", { name: "Location" })).selectOption({ label: "All locations" });
    await counted(page);
    await expect(figure(page, "records")).toContainText("2");
    await expect(figure(page, "cost")).toContainText("Rs. 4,500.00");
    const upkeep = card(page, "chart-maintenance");
    await expect(line(upkeep, "Kind of work Records Cost")).toBeVisible();
    await expect(line(upkeep, "Repair 1 Rs. 4,500.00")).toBeVisible();
    await expect(line(upkeep, "Service 1 Rs. 0.00")).toBeVisible();
    await seen(page.getByRole("group", { name: "Show" })).getByRole("button", { name: "Cost" }).click();
    await expect(upkeep.getByTestId("chart")).toBeVisible();
    await snap(page, "reports-maintenance");

    // The reports about cases are not theirs, in the menu of tabs or by address.
    await openReports(page, "?report=workload");
    await expect(tabs(page).getByRole("link", { name: "Assets" })).toHaveAttribute("aria-current", "page");
    const refused = await page.request.get(`/api/v1${api}/reports/workload`);
    expect(refused.status()).toBe(403);
    expect((await refused.json()).code).toBe("report.not-allowed");
  });

  test("a Department Manager gets the department they are placed in, and no money", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.manager.email);
    await openReports(page);

    expect((await tabs(page).getByRole("link").allInnerTexts()).map((label) => label.trim())).toEqual([
      "Cases",
      "Repair times",
      "Breakdowns",
      "Assets",
    ]);
    await counted(page);
    // The page says whose numbers these are, and there is no other department to choose.
    await expect(report(page).getByText(`For ${tally.records.name}`, { exact: true })).toBeVisible();
    await expect(report(page)).toContainText("You see the numbers of your own department.");
    await expect(seen(page.getByRole("combobox", { name: "Department" }))).toHaveCount(0);
    await expect(seen(page.getByRole("combobox", { name: "Location" }))).toBeVisible();
    await expect(figure(page, "opened")).toContainText("2");
    await expect(figure(page, "closed")).toContainText("1");
    await expect(figure(page, "open-now")).toContainText("1");
    await expect(splits(page).getByRole("button")).toHaveText(["Type", "Category", "Priority", "Location"]);
    await expect(report(page)).not.toContainText(tally.finance.name);
    await snap(page, "reports-manager-cases");

    await tabs(page).getByRole("link", { name: "Breakdowns" }).click();
    await counted(page);
    await expect(figure(page, "repairs")).toContainText("2");
    await expect(card(page, "most-repaired").getByRole("listitem")).toHaveCount(1);
    await expect(card(page, "most-repaired")).not.toContainText(tally.laptop.assetNumber);

    // The register: how much there is, not what it cost or how long its warranty runs.
    await tabs(page).getByRole("link", { name: "Assets" }).click();
    await counted(page);
    await expect(report(page).getByText(`For ${tally.records.name}`, { exact: true })).toBeVisible();
    await expect(report(page)).toContainText("What equipment cost and how long its warranty runs is not part of them.");
    await expect(figure(page, "in-register")).toContainText("1");
    await expect(figure(page, "value")).toHaveCount(0);
    await expect(card(page, "chart-warranty")).toHaveCount(0);
    await expect(seen(page.getByRole("group", { name: "Show" }))).toHaveCount(0);
    const assets = card(page, "chart-assets");
    await expect(line(assets, "Status Assets Share")).toBeVisible();
    await expect(line(assets, "In use 1 100%")).toBeVisible();
    await expect(report(page)).not.toContainText("Rs.");
    await snap(page, "reports-manager-assets");

    // Another department in the address changes nothing: it is not even asked for.
    await openReports(page, `?department=${tally.finance.id}`);
    await counted(page);
    await expect(figure(page, "opened")).toContainText("2");
    await expect(report(page).getByText(`For ${tally.records.name}`, { exact: true })).toBeVisible();
    // Asked of the backend directly, it is refused, not quietly swapped for their own.
    const other = await page.request.get(`/api/v1${api}/reports/cases?departmentId=${tally.finance.id}`);
    expect(other.status()).toBe(403);
    expect((await other.json()).code).toBe("report.other-department");
    for (const name of ["workload", "maintenance"]) {
      const refused = await page.request.get(`/api/v1${api}/reports/${name}`);
      expect(refused.status(), name).toBe(403);
    }
    // Their file has no money in it either.
    const file = await page.request.get(`/api/v1${api}/reports/assets.csv`);
    expect(file.status()).toBe(200);
    const text = await file.text();
    expect(text).toContain("In use");
    expect(text).not.toMatch(/96,?500|381,?500/);
  });

  test("a manager placed in no department is told why there is nothing", async ({ page }) => {
    await signInFromStart(page, tally.floating.email);
    await openReports(page);

    await expect(report(page).getByRole("heading", { name: "This report could not be loaded" })).toBeVisible();
    await expect(report(page)).toContainText(
      "This report is not open to you. If you are a Department Manager, ask your administrator to place you in a department first.",
    );
    await expect(seen(page.getByTestId("figure-opened"))).toHaveCount(0);
    await snap(page, "reports-no-department");
  });

  test("a report is downloaded as a CSV file with the same period and narrowing", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.admin.email);
    await openReports(page, `?period=90d&department=${tally.records.id}`);
    await counted(page);
    await expect(figure(page, "opened")).toContainText("2");

    const started = page.waitForEvent("download");
    await button(page, "Download as CSV").click();
    const saved = await started;
    const name = `civicdesk-cases-REC-${dayFromToday(-89)}-to-${dayFromToday(0)}.csv`;
    expect(saved.suggestedFilename()).toBe(name);
    expect(await saved.failure()).toBeNull();
    const text = readFileSync(await saved.path(), "utf8");
    expect(text).toContain("Group,Item,Opened,Closed,Open now");
    // The numbers of the file are those on the screen.
    expect(text).toContain("Total,All cases,2,1,1");
    expect(text).not.toContain(tally.finance.name);
    await expect(page.getByText(`${name} was downloaded.`)).toBeVisible();
    await expect(button(page, "Download as CSV")).toBeEnabled();

    // The register has no period, so its file is named after the day.
    await tabs(page).getByRole("link", { name: "Assets" }).click();
    await counted(page);
    const second = page.waitForEvent("download");
    await button(page, "Download as CSV").click();
    const register = await second;
    expect(register.suggestedFilename()).toMatch(/^civicdesk-assets-REC-.*\.csv$/);
    expect(readFileSync(await register.path(), "utf8")).toContain("96500");

    // Taking numbers out of the system is itself on record.
    const log = await callApi<{ content: { action: string; area: string }[] }>(page, "GET", `${api}/audit-log?area=REPORT`);
    expect(log.content.length).toBeGreaterThanOrEqual(2);
    expect(log.content[0].action).toBe("REPORT_DOWNLOADED");
  });

  test("ordinary staff and other institutions are shut out", async ({ page }) => {
    await signInFromStart(page, tally.clerk.email);
    expect(await menuLabels(page)).not.toContain("Reports");
    await page.goto(`${base}/reports`);
    await expect(seen(page.getByRole("heading", { name: "We could not find that page" }))).toBeVisible();
    await expect(seen(page.getByTestId("report"))).toHaveCount(0);
    for (const name of ["cases", "repair-turnaround", "breakdowns", "workload", "assets", "maintenance", "cases.csv"]) {
      const refused = await page.request.get(`/api/v1${api}/reports/${name}`);
      expect(refused.status(), name).toBe(403);
    }
  });

  test("an administrator of another institution sees nothing of it", async ({ page }) => {
    // With every permission there is, but in another institution.
    await signInFromStart(page, seed.admin.email);
    for (const name of ["cases", "workload", "assets", "maintenance", "assets.csv"]) {
      const answer = await page.request.get(`/api/v1${api}/reports/${name}`);
      expect([403, 404], name).toContain(answer.status());
      expect(await answer.text()).not.toContain(tally.records.name);
    }
    await page.goto(`${base}/reports`);
    await expect(page.getByRole("heading", { name: "This institution cannot be opened" })).toBeVisible();
    await expect(page.getByText(tally.institution.name)).toHaveCount(0);

    // Under their own institution, a department of the other one is unknown.
    const own = await page.request.get(
      `/api/v1/institutions/${seed.institution.id}/reports/cases?departmentId=${tally.records.id}`,
    );
    expect(own.status()).toBe(400);
    expect((await own.json()).code).toBe("report.unknown-department");
  });
});
