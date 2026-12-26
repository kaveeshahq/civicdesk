import { expect, test, type Locator, type Page } from "@playwright/test";

import { panel, question, seriousProblems, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();
const store = seed.store;
const base = `/i/${store.institution.id}`;

/** Pages that were left stay alive, hidden: "on the page" means on the part that can be seen. */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name }));
const assetRows = (page: Page) => seen(page.getByTestId("asset-row"));
const where = (page: Page) => seen(page.getByTestId("whereabouts"));

/** Closes a form without saving. Where something was typed, leaving asks first. */
async function cancel(form: Locator, typed = false) {
  await form.getByRole("button", { name: "Cancel", exact: true }).click();
  if (typed) {
    const leaving = form.page().getByRole("alertdialog", { name: "Leave without saving?" });
    await leaving.getByRole("button", { name: "Leave without saving" }).click();
  }
  await expect(form).toBeHidden();
}

test.describe.configure({ mode: "serial" });

test.describe("the screens for assets are usable by everyone", () => {
  for (const colorScheme of ["light", "dark"] as const) {
    test(`no serious accessibility problems in the register and on an asset (${colorScheme})`, async ({ page }) => {
      test.slow();
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, store.officer.email);

      await expect(seen(page.getByTestId("number-assets-in-register"))).not.toHaveText("");
      expect(await seriousProblems(page), "home with the numbers of the register").toEqual([]);

      await page.goto(`${base}/assets?view=all`);
      await expect(assetRows(page).first()).toBeVisible();
      await button(page, "More filters").click();
      await expect(seen(page.getByRole("combobox", { name: "Warranty" }))).toBeVisible();
      expect(await seriousProblems(page), "register with its filters, everything shown").toEqual([]);
      await snap(page, `assets-list-all-${colorScheme}`);

      await seen(page.getByRole("searchbox", { name: "Find equipment" })).fill("nothing is called this");
      await expect(seen(page.getByText("No equipment matches"))).toBeVisible();
      expect(await seriousProblems(page), "register with nothing found").toEqual([]);

      await button(page, "Enter equipment").first().click();
      const entering = panel(page, "Enter equipment");
      await entering.getByLabel("Cost in rupees").fill("a lot");
      await entering.getByRole("button", { name: "Enter in register" }).click();
      await expect(entering.getByText("Choose what kind of equipment it is.")).toBeVisible();
      expect(await seriousProblems(page), "entry form with errors").toEqual([]);
      await snap(page, `asset-form-errors-${colorScheme}`);
      await cancel(entering, true);

      // Equipment somebody holds, under warranty.
      await page.goto(`${base}/assets/${store.printer.id}`);
      await expect(heading(page, store.printer.description)).toBeVisible();
      await expect(seen(page.getByTestId("record-history"))).toBeVisible();
      await expect(seen(page.getByTestId("asset-story"))).toBeVisible();
      expect(await seriousProblems(page), "asset that somebody holds").toEqual([]);
      await snap(page, `asset-detail-${colorScheme}`);

      await button(page, "More actions").click();
      await expect(page.getByRole("menuitem", { name: "Record disposal" })).toBeVisible();
      expect(await seriousProblems(page), "further actions of an asset").toEqual([]);
      await snap(page, `asset-actions-${colorScheme}`);
      await page.getByRole("menuitem", { name: "Pass on to someone else" }).click();
      const passing = panel(page, /Pass AST-.* on/);
      await passing.getByRole("button", { name: "Give", exact: true }).click();
      await expect(passing.getByText("Choose the person.")).toBeVisible();
      expect(await seriousProblems(page), "passing on, with an error").toEqual([]);
      await passing.getByRole("radio", { name: /A department as a whole/ }).check();
      expect(await seriousProblems(page), "passing on to a department").toEqual([]);
      await cancel(passing, true);

      await button(page, "More actions").click();
      await page.getByRole("menuitem", { name: "Change what it is used for" }).click();
      const using = panel(page, /What is AST-.* used for now\?/);
      await expect(using.getByRole("radio", { name: /In store/ })).toBeDisabled();
      expect(await seriousProblems(page), "what it is used for, one answer closed").toEqual([]);
      await snap(page, `asset-status-form-${colorScheme}`);
      await cancel(using);

      await button(page, "More actions").click();
      await page.getByRole("menuitem", { name: "Change condition" }).click();
      const judging = panel(page, /What state is AST-.* in\?/);
      await judging.getByRole("button", { name: "Save", exact: true }).click();
      await expect(judging.getByText("That is what it already is. Choose another, or cancel.")).toBeVisible();
      expect(await seriousProblems(page), "condition, unchanged").toEqual([]);
      await cancel(judging);

      await button(page, "More actions").click();
      await page.getByRole("menuitem", { name: "Record disposal" }).click();
      const disposing = panel(page, /Record that AST-.* left for good/);
      await disposing.getByRole("button", { name: "Record disposal" }).click();
      await expect(disposing.getByText("Choose how it left.")).toBeVisible();
      expect(await seriousProblems(page), "disposal form with errors").toEqual([]);
      await snap(page, `asset-dispose-errors-${colorScheme}`);
      await cancel(disposing);

      await button(page, "More actions").click();
      await page.getByRole("menuitem", { name: "Withdraw entry" }).click();
      const withdrawing = question(page, /Withdraw AST-.*\?/);
      await expect(withdrawing.getByLabel("Why was it a mistake?")).toBeVisible();
      expect(await seriousProblems(page), "withdrawing an entry").toEqual([]);
      await withdrawing.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(withdrawing).toBeHidden();

      await seen(page.getByTestId("asset-work")).getByRole("button", { name: "Write down work" }).click();
      const writing = panel(page, /Write down work on AST-/);
      await writing.getByRole("button", { name: "Write down", exact: true }).click();
      await expect(writing.getByText("Say what was done.")).toBeVisible();
      expect(await seriousProblems(page), "work form with errors").toEqual([]);
      await cancel(writing);

      await button(page, "Take back").click();
      const taking = panel(page, /Take AST-.* back/);
      await expect(taking.getByLabel("Taken back on")).toBeVisible();
      expect(await seriousProblems(page), "taking back").toEqual([]);
      await cancel(taking);

      // Under repair, with a warranty about to end.
      await page.goto(`${base}/assets/${store.ups.id}`);
      await expect(heading(page, store.ups.description)).toBeVisible();
      await expect(seen(page.getByTestId("asset-warranty"))).toContainText("10 days left");
      await expect(seen(page.getByTestId("asset-state"))).toContainText("Warranty ends soon");
      expect(await seriousProblems(page), "asset under repair, warranty ending").toEqual([]);
      await snap(page, `asset-detail-warranty-${colorScheme}`);

      // What the institution no longer has.
      await page.goto(`${base}/assets/${store.disposed.id}`);
      await expect(seen(page.getByText("This equipment left the institution"))).toBeVisible();
      await expect(seen(page.getByText("Approval reference: ARC/BOS/2026/07"))).toBeVisible();
      expect(await seriousProblems(page), "disposed asset").toEqual([]);
      await page.goto(`${base}/assets/${store.withdrawn.id}`);
      await expect(seen(page.getByText("This entry was withdrawn"))).toBeVisible();
      expect(await seriousProblems(page), "withdrawn entry").toEqual([]);

      // An address that leads to nothing.
      await page.goto(`${base}/assets/${store.institution.id}`);
      await expect(page.getByRole("heading", { name: "We could not find this equipment" })).toBeVisible();
      expect(await seriousProblems(page), "asset that is not there").toEqual([]);

      // The officer holds nothing themselves.
      await page.goto(`${base}/assets/mine`);
      await expect(heading(page, "My equipment")).toBeVisible();
      await expect(seen(page.getByText("Nothing is in your care"))).toBeVisible();
      await expect(seen(page.getByRole("link", { name: "Open the asset register" }))).toBeVisible();
      expect(await seriousProblems(page), "my equipment, empty").toEqual([]);
    });

    test(`no serious accessibility problems in what people hold (${colorScheme})`, async ({ page, browser }) => {
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, store.clerk.email);
      await expect(seen(page.getByTestId("your-equipment"))).toBeVisible();
      expect(await seriousProblems(page), "home of staff with their equipment").toEqual([]);

      await page.goto(`${base}/assets`);
      await expect(seen(page.getByTestId("held-asset"))).toHaveCount(1);
      expect(await seriousProblems(page), "my equipment").toEqual([]);
      await snap(page, `my-equipment-${colorScheme}`);
      await button(page, /Report a problem with/).click();
      const reporting = panel(page, "Report a case");
      await expect(reporting.getByTestId("chosen-equipment")).toContainText(store.printer.assetNumber);
      expect(await seriousProblems(page), "reporting a problem with equipment").toEqual([]);
      await cancel(reporting);

      // The manager of the department, in a browser of their own.
      const context = await browser.newContext({ colorScheme });
      const second = await context.newPage();
      try {
        await signInFromStart(second, store.manager.email);
        await expect(seen(second.getByTestId("number-assets-in-register"))).not.toHaveText("");
        expect(await seriousProblems(second), "home of a department manager").toEqual([]);
        await second.goto(`${base}/assets`);
        await expect(seen(second.getByTestId("department-equipment")).getByTestId("held-asset")).toHaveCount(2);
        expect(await seriousProblems(second), "my department's equipment").toEqual([]);
        await snap(second, `my-equipment-department-${colorScheme}`);
      } finally {
        await context.close();
      }
    });
  }

  test("the keyboard alone gives equipment out and takes it back, and the focus returns", async ({ page }) => {
    await signInFromStart(page, store.officer.email);
    await page.goto(`${base}/assets/${store.ups.id}`);
    await expect(heading(page, store.ups.description)).toBeVisible();

    const give = button(page, "Give to someone");
    await give.focus();
    await page.keyboard.press("Enter");
    const form = panel(page, /Give AST-.* to someone/);
    await expect(form).toBeVisible();
    // Tab goes round inside the form: nothing behind it can be reached by accident.
    for (let presses = 0; presses < 12; presses++) {
      await page.keyboard.press("Tab");
    }
    expect(await form.evaluate((element) => element.contains(document.activeElement))).toBe(true);
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();
    await expect(give).toBeFocused();

    // The whole step, without touching the mouse.
    await page.keyboard.press("Enter");
    await expect(form).toBeVisible();
    await form.getByRole("radio", { name: /A person who uses CivicDesk/ }).focus();
    // The arrow keys move between the answers, as in any group of choices.
    await page.keyboard.press("ArrowDown");
    await expect(form.getByRole("radio", { name: /A person without an account/ })).toBeChecked();
    await page.keyboard.press("Tab");
    await expect(form.getByRole("textbox", { name: "Their name" })).toBeFocused();
    await page.keyboard.type("P. Jayasinghe, Record Keeper");
    await page.keyboard.press("Enter");
    await expect(form).toBeHidden();
    await expect(where(page)).toContainText("P. Jayasinghe, Record Keeper has it.");

    // The menu of further actions opens, moves and closes by keyboard.
    const more = button(page, "More actions");
    await more.focus();
    await page.keyboard.press("Enter");
    await expect(page.getByRole("menuitem", { name: "Pass on to someone else" })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("menuitem", { name: "Pass on to someone else" })).toBeHidden();
    await expect(more).toBeFocused();

    const takeBack = button(page, "Take back");
    await takeBack.focus();
    await page.keyboard.press("Enter");
    const taking = panel(page, /Take AST-.* back/);
    await expect(taking).toBeVisible();
    await taking.getByRole("button", { name: "Take back", exact: true }).focus();
    await page.keyboard.press("Enter");
    await expect(taking).toBeHidden();
    await expect(where(page)).toContainText("Nobody holds it.");
  });
});
