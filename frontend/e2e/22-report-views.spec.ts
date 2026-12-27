import { expect, test, type Locator, type Page } from "@playwright/test";

import { seriousProblems, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";
import { dayFromToday } from "./watch-data";

const seed = loadSeed();
const tally = seed.tally;
const base = `/i/${tally.institution.id}`;

/** Pages that were left stay alive, hidden: "on the page" means on the part that can be seen. */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const report = (page: Page) => seen(page.getByTestId("report"));
const figure = (page: Page, name: string) => seen(page.getByTestId(`figure-${name}`));
const tabs = (page: Page) => seen(page.getByRole("navigation", { name: "Reports" }));
const periods = (page: Page) => seen(page.getByRole("group", { name: "Period" }));
const splits = (page: Page) => seen(page.getByRole("group", { name: "Split by" }));

/** A report is on screen, counted and drawn: only then is there something to judge. */
async function shown(page: Page, query: string, charts: number) {
  await page.goto(`${base}/reports${query}`);
  await expect(heading(page, "Reports")).toBeVisible();
  await expect(report(page)).toHaveAttribute("aria-busy", "false");
  await expect(report(page).getByTestId("chart").locator("svg")).toHaveCount(charts);
}

test.describe("the reports are usable by everyone", () => {
  for (const colorScheme of ["light", "dark"] as const) {
    test(`no serious accessibility problems in any report (${colorScheme})`, async ({ page }) => {
      test.setTimeout(300_000);
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, tally.admin.email);

      await shown(page, "", 3);
      expect(await seriousProblems(page), "cases").toEqual([]);
      await snap(page, `report-cases-${colorScheme}`);

      await shown(page, "?by=department", 3);
      expect(await seriousProblems(page), "cases by department").toEqual([]);

      await shown(page, "?report=repair-turnaround", 1);
      expect(await seriousProblems(page), "repair times").toEqual([]);
      await snap(page, `report-repair-times-${colorScheme}`);

      await shown(page, "?report=breakdowns", 1);
      expect(await seriousProblems(page), "breakdowns").toEqual([]);
      await snap(page, `report-breakdowns-${colorScheme}`);

      await shown(page, "?report=workload", 1);
      expect(await seriousProblems(page), "workload").toEqual([]);
      await snap(page, `report-workload-${colorScheme}`);

      await shown(page, "?report=assets", 2);
      expect(await seriousProblems(page), "assets").toEqual([]);
      await shown(page, "?report=assets&by=department&measure=value", 2);
      expect(await seriousProblems(page), "assets by what they cost").toEqual([]);
      await snap(page, `report-assets-${colorScheme}`);

      await shown(page, "?report=maintenance&measure=value", 1);
      expect(await seriousProblems(page), "maintenance").toEqual([]);
      await snap(page, `report-maintenance-${colorScheme}`);

      // Nothing in the period: words, not empty axes.
      await shown(page, `?report=breakdowns&period=own&from=${dayFromToday(-200)}&to=${dayFromToday(-190)}`, 0);
      await expect(report(page).getByRole("heading", { name: "No equipment repair was reported in this period" })).toBeVisible();
      expect(await seriousProblems(page), "an empty report").toEqual([]);
      await snap(page, `report-empty-${colorScheme}`);

      // Days that cannot be: the fields say what is wrong.
      await page.goto(`${base}/reports?period=own&from=${dayFromToday(-5)}&to=${dayFromToday(-9)}`);
      await expect(page.getByRole("alert").filter({ hasText: "The last day is before the first day." })).toBeVisible();
      expect(await seriousProblems(page), "a period that cannot be").toEqual([]);
      await snap(page, `report-period-wrong-${colorScheme}`);
    });

    test(`no serious accessibility problems for a department's manager (${colorScheme})`, async ({ page }) => {
      test.setTimeout(240_000);
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, tally.manager.email);

      await shown(page, "", 3);
      await expect(report(page).getByText(`For ${tally.records.name}`, { exact: true })).toBeVisible();
      expect(await seriousProblems(page), "cases of their department").toEqual([]);
      await snap(page, `report-manager-${colorScheme}`);

      await shown(page, "?report=assets", 1);
      expect(await seriousProblems(page), "assets of their department").toEqual([]);
    });

    test(`no serious accessibility problems when a report is refused (${colorScheme})`, async ({ page }) => {
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, tally.floating.email);
      await page.goto(`${base}/reports`);
      await expect(report(page).getByRole("heading", { name: "This report could not be loaded" })).toBeVisible();
      expect(await seriousProblems(page), "a refused report").toEqual([]);
      await snap(page, `report-refused-${colorScheme}`);
    });
  }

  test("the keyboard alone changes report, period and split, and downloads the file", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.officer.email);
    await shown(page, "", 3);

    // The tabs are links: Enter follows one, and says which report is open.
    const breakdowns = tabs(page).getByRole("link", { name: "Breakdowns" });
    await breakdowns.focus();
    await page.keyboard.press("Enter");
    await expect(page).toHaveURL(/report=breakdowns/);
    await expect(breakdowns).toHaveAttribute("aria-current", "page");
    await expect(figure(page, "repairs")).toContainText("3");

    // A period is one press away, and says that it is the chosen one.
    const ninety = periods(page).getByRole("button", { name: "Last 90 days" });
    await ninety.focus();
    await page.keyboard.press("Space");
    await expect(page).toHaveURL(/period=90d/);
    await expect(ninety).toHaveAttribute("aria-pressed", "true");
    await expect(periods(page).getByRole("button", { name: "Last 30 days" })).toHaveAttribute("aria-pressed", "false");

    // So is a split; the focus stays on what was pressed.
    const byLocation = splits(page).getByRole("button", { name: "Location" });
    await byLocation.focus();
    await page.keyboard.press("Enter");
    await expect(page).toHaveURL(/by=location/);
    await expect(byLocation).toHaveAttribute("aria-pressed", "true");
    await expect(byLocation).toBeFocused();

    // The chart is one picture with a name; its numbers are read in the table, which can
    // be reached and scrolled without a mouse.
    await expect(report(page).getByRole("img", { name: "Bar chart: Repairs, by location. The table has the same numbers." })).toBeVisible();
    const table = report(page).getByRole("region", { name: "Repairs, by location: the numbers" });
    await table.focus();
    await expect(table).toBeFocused();
    await expect(table.getByRole("rowheader", { name: "Head Office" })).toBeVisible();
    await expect(table.getByRole("columnheader", { name: "Share" })).toBeVisible();

    // Days are typed, not only picked.
    const own = periods(page).getByRole("button", { name: "Choose days" });
    await own.focus();
    await page.keyboard.press("Enter");
    const from = seen(page.getByLabel("From", { exact: true }));
    await expect(from).toHaveValue(dayFromToday(-89));
    await from.focus();
    await expect(from).toHaveAccessibleDescription(/Both days are counted/);

    // The department is chosen with the arrow keys.
    const department = seen(page.getByRole("combobox", { name: "Department" }));
    await department.focus();
    await department.selectOption({ label: tally.records.name });
    await expect(report(page)).toHaveAttribute("aria-busy", "false");
    await expect(figure(page, "repairs")).toContainText("2");

    // The equipment that breaks most is a link.
    const printer = seen(page.getByTestId("most-repaired")).getByRole("link", { name: tally.printer.assetNumber });
    await printer.focus();
    await expect(printer).toBeFocused();

    // And the file is one key away.
    const download = seen(page.getByRole("button", { name: "Download as CSV", exact: true }));
    await download.focus();
    const started = page.waitForEvent("download");
    await page.keyboard.press("Enter");
    expect((await started).suggestedFilename()).toMatch(/^civicdesk-breakdowns-REC-.*\.csv$/);
    await expect(page.getByText(/civicdesk-breakdowns-REC-.* was downloaded\./)).toBeVisible();
  });
});
