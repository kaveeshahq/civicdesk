import { expect, test, type Locator, type Page } from "@playwright/test";

import { panel, question, seriousProblems, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();
const desk = seed.desk;
const base = `/i/${desk.institution.id}`;

/** Pages that were left stay alive, hidden: "on the page" means on the part that can be seen. */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name }));
const rows = (page: Page) => seen(page.getByTestId("case-row"));
const state = (page: Page) => seen(page.getByTestId("case-state"));
const facts = (page: Page) => seen(page.getByTestId("case-facts"));
const history = (page: Page) => seen(page.getByTestId("case-history"));

const NUMBER = /^IT-\d{4}-\d{4,}$/;

/** Fills in the report form that is open, ready to be sent. */
async function fillReport(page: Page, title: string) {
  const form = panel(page, "Report a case");
  await form.getByRole("radio", { name: "Something is broken" }).check();
  await form.getByRole("button", { name: new RegExp(desk.laptop.assetNumber) }).click();
  await form.getByLabel("In a few words").fill(title);
  await form.getByLabel("What happened?").fill("The keys in the top row do nothing when pressed.");
  await form.getByLabel("Category").selectOption({ label: "Computer" });
  return form;
}

test.describe.configure({ mode: "serial" });

test.describe("the case screens are usable by everyone", () => {
  /** The case each colour scheme reported for itself: where it lives, and its number. */
  const reported: Record<string, { url: string; number: string; title: string }> = {};

  for (const colorScheme of ["light", "dark"] as const) {
    test(`no serious accessibility problems where a case is reported and followed (${colorScheme})`, async ({ page }) => {
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, desk.reporter.email);

      const own = page.getByRole("region", { name: "Your open cases" });
      await expect(own).toBeVisible();
      await expect(own.getByRole("status")).toHaveCount(0);
      expect(await seriousProblems(page), "home of someone who reports").toEqual([]);
      await snap(page, `home-staff-${colorScheme}`);

      await page.getByRole("button", { name: "Report a problem" }).click();
      const form = panel(page, "Report a case");
      await form.getByRole("button", { name: "Send report" }).click();
      await expect(form.getByText("Choose what it is about.")).toBeVisible();
      expect(await seriousProblems(page), "report form with errors").toEqual([]);

      const title = `Keyboard keys do not answer (${colorScheme} ${seed.tag})`;
      await fillReport(page, title);
      await expect(form.getByTestId("chosen-equipment")).toBeVisible();
      expect(await seriousProblems(page), "report form filled in").toEqual([]);
      await snap(page, `case-report-form-${colorScheme}`);
      await form.getByRole("button", { name: "Send report" }).click();

      await expect(heading(page, title)).toBeVisible();
      await expect(history(page)).toContainText("reported this case");
      const number = (await seen(page.getByText(NUMBER)).first().innerText()).trim();
      reported[colorScheme] = { url: new URL(page.url()).pathname, number, title };
      // The message that it was sent has gone; what stays is the page itself.
      await page.reload();
      await expect(heading(page, title)).toBeVisible();
      await expect(history(page)).toContainText("reported this case");
      expect(await seriousProblems(page), "own case").toEqual([]);
      await snap(page, `case-own-${colorScheme}`);

      await button(page, "Withdraw this case").click();
      const withdrawing = question(page, `Withdraw ${number}?`);
      await withdrawing.getByRole("button", { name: "Withdraw the case" }).click();
      await expect(withdrawing.getByText("Please say why. The reason is kept on record.")).toBeVisible();
      expect(await seriousProblems(page), "question with a missing reason").toEqual([]);
      await withdrawing.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(withdrawing).toBeHidden();

      await page.goto(`${base}/cases`);
      await expect(rows(page).first()).toBeVisible();
      expect(await seriousProblems(page), "own list").toEqual([]);
      await snap(page, `cases-own-${colorScheme}`);
    });

    test(`no serious accessibility problems where cases are worked on and decided (${colorScheme})`, async ({
      page,
      browser,
    }) => {
      const mine = reported[colorScheme];
      expect(mine, "the case reported in the test before this one").toBeTruthy();
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, desk.officer.email);

      await expect(page.getByRole("heading", { name: "Cases right now" })).toBeVisible();
      await expect(page.getByRole("region", { name: "Waiting for someone to take them" }).getByTestId("case-row").first()).toBeVisible();
      expect(await seriousProblems(page), "home of IT staff").toEqual([]);
      await snap(page, `home-officer-${colorScheme}`);

      await page.goto(`${base}/cases?view=all&priority=NORMAL`);
      await expect(rows(page).first()).toBeVisible();
      await expect(seen(page.getByRole("combobox", { name: "Priority" }))).toHaveValue("NORMAL");
      expect(await seriousProblems(page), "list with filters").toEqual([]);
      await snap(page, `cases-${colorScheme}`);

      await page.goto(`${base}/cases?view=all&q=nothing-like-this`);
      await expect(page.getByRole("heading", { name: "No case matches" })).toBeVisible();
      expect(await seriousProblems(page), "empty list").toEqual([]);

      await page.goto(mine.url);
      await expect(heading(page, mine.title)).toBeVisible();
      await button(page, "Take this case").click();
      await expect(facts(page)).toContainText(`${desk.officer.displayName} (you)`);
      await expect(history(page)).toContainText("took this case");
      await page.reload();
      await expect(heading(page, mine.title)).toBeVisible();
      await expect(history(page)).toContainText("took this case");
      expect(await seriousProblems(page), "case page of IT staff").toEqual([]);
      await snap(page, `case-officer-${colorScheme}`);

      await button(page, "More actions").click();
      await expect(page.getByRole("menuitem", { name: "Cancel case" })).toBeVisible();
      expect(await seriousProblems(page), "more actions").toEqual([]);
      await page.keyboard.press("Escape");

      await button(page, "Give to someone else").click();
      const giving = page.getByRole("dialog", { name: `Who looks after ${mine.number}?` });
      await expect(giving.getByLabel("Give it to").locator("option")).toHaveCount(4);
      expect(await seriousProblems(page), "giving a case").toEqual([]);
      await giving.getByRole("button", { name: "Cancel" }).click();
      await expect(giving).toBeHidden();

      // On to the point where somebody else has to decide.
      await button(page, "Inspect it here").click();
      const inspecting = question(page, "Start the inspection?");
      await expect(inspecting).toBeVisible();
      expect(await seriousProblems(page), "question before a step").toEqual([]);
      await inspecting.getByRole("button", { name: "Inspect it here", exact: true }).click();
      await expect(state(page)).toContainText("Being inspected");
      await button(page, "Ask for approval").click();
      const asking = question(page, "Ask for approval?");
      await asking.getByLabel("Anything to add? (optional)").fill("The keyboard has to be replaced.");
      await asking.getByRole("button", { name: "Ask for approval", exact: true }).click();
      await expect(state(page)).toContainText("Waiting for approval");
      await page.reload();
      await expect(heading(page, mine.title)).toBeVisible();
      await expect(history(page)).toContainText("The keyboard has to be replaced.");
      expect(await seriousProblems(page), "case that waits for approval").toEqual([]);

      // The person who decides.
      const context = await browser.newContext({ colorScheme });
      const deciding = await context.newPage();
      await signInFromStart(deciding, desk.manager.email);
      await expect(deciding.getByRole("region", { name: "Waiting for your decision" }).getByTestId("case-row").first()).toBeVisible();
      expect(await seriousProblems(deciding), "home of a department manager").toEqual([]);
      await snap(deciding, `home-manager-${colorScheme}`);

      await deciding.goto(mine.url);
      await expect(seen(deciding.getByRole("heading", { name: "This repair needs your decision" }))).toBeVisible();
      await expect(history(deciding)).toContainText("The keyboard has to be replaced.");
      expect(await seriousProblems(deciding), "case to decide").toEqual([]);
      await snap(deciding, `case-approval-${colorScheme}`);

      await button(deciding, "Refuse").click();
      const refusing = question(deciding, `Refuse the repair for ${mine.number}?`);
      await refusing.getByLabel("Why is it refused?").fill("The laptop is due to be replaced next month.");
      expect(await seriousProblems(deciding), "refusing").toEqual([]);
      await refusing.getByRole("button", { name: "Refuse the repair" }).click();
      await expect(refusing).toBeHidden();
      // It never left the building, so refusing ends it; what was decided is kept as the outcome.
      await expect(state(deciding)).toContainText("Closed");
      await deciding.reload();
      await expect(heading(deciding, mine.title)).toBeVisible();
      await expect(seen(deciding.getByRole("heading", { name: "What was done" }))).toBeVisible();
      expect(await seriousProblems(deciding), "finished case").toEqual([]);
      await snap(deciding, `case-closed-${colorScheme}`);
      await context.close();
    });
  }

  test("the keyboard alone reports a case, and closing a form or a question puts the focus back", async ({ page }) => {
    await signInFromStart(page, desk.reporter.email);
    await page.goto(`${base}/cases`);
    await expect(heading(page, "My cases")).toBeVisible();

    const report = button(page, "Report a case").first();
    await report.focus();
    await page.keyboard.press("Enter");
    const form = panel(page, "Report a case");
    await expect(form).toBeVisible();
    // Tab goes round inside the form: nothing behind it can be reached by accident.
    for (let presses = 0; presses < 20; presses++) {
      await page.keyboard.press("Tab");
    }
    expect(await form.evaluate((element) => element.contains(document.activeElement))).toBe(true);
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();
    await expect(report).toBeFocused();

    // The whole report, without touching the mouse.
    const title = `Mouse pointer jumps about (${seed.tag})`;
    await page.keyboard.press("Enter");
    await expect(form).toBeVisible();
    await form.getByRole("radio", { name: "I need help with something" }).focus();
    await page.keyboard.press("Space");
    await expect(form.getByRole("radio", { name: "I need help with something" })).toBeChecked();
    // The arrow keys move between the two kinds, as in any group of choices.
    await page.keyboard.press("ArrowDown");
    await expect(form.getByRole("radio", { name: "Something is broken" })).toBeChecked();
    await page.keyboard.press("ArrowUp");
    await expect(form.getByRole("radio", { name: "I need help with something" })).toBeChecked();
    await form.getByLabel("In a few words").focus();
    await page.keyboard.type(title);
    await page.keyboard.press("Tab");
    await expect(form.getByLabel("What happened?")).toBeFocused();
    await page.keyboard.type("It jumps to the corner of the screen every few seconds.");
    await page.keyboard.press("Tab");
    await expect(form.getByLabel("Category")).toBeFocused();
    await form.getByLabel("Category").selectOption({ label: "Computer" });
    await form.getByRole("button", { name: "Send report" }).focus();
    await page.keyboard.press("Enter");
    await expect(heading(page, title)).toBeVisible();
    const number = (await seen(page.getByText(NUMBER)).first().innerText()).trim();

    // A comment goes off with Ctrl+Enter.
    await seen(page.getByLabel("Add a comment")).focus();
    await page.keyboard.type("It also happens with another mouse.");
    await page.keyboard.press("Control+Enter");
    await expect(history(page).locator('[data-kind="comment"]')).toContainText("It also happens with another mouse.");

    // A question that is answered with Escape leaves the person where they were.
    const withdraw = button(page, "Withdraw this case");
    await withdraw.focus();
    await page.keyboard.press("Enter");
    const withdrawing = question(page, `Withdraw ${number}?`);
    await expect(withdrawing).toBeVisible();
    await expect(withdrawing.getByLabel("Why?")).toBeFocused();
    await page.keyboard.press("Escape");
    await expect(withdrawing).toBeHidden();
    await expect(withdraw).toBeFocused();

    // In the list, a case is a link: Enter opens it.
    await page.goto(`${base}/cases`);
    const row = rows(page).filter({ hasText: title });
    await row.focus();
    await page.keyboard.press("Enter");
    await expect(heading(page, title)).toBeVisible();
  });

  test("the keyboard alone opens the further actions of a case, and Escape puts the focus back", async ({ page }) => {
    await signInFromStart(page, desk.officer.email);
    await page.goto(`${base}/cases?view=unassigned`);
    await rows(page).filter({ hasText: "Mouse pointer jumps about" }).click();
    await expect(heading(page, /Mouse pointer jumps about/)).toBeVisible();
    const number = (await seen(page.getByText(NUMBER)).first().innerText()).trim();

    const more = button(page, "More actions");
    await more.focus();
    await page.keyboard.press("Enter");
    await expect(page.getByRole("menuitem").first()).toBeFocused();
    await page.keyboard.press("End");
    await expect(page.getByRole("menuitem", { name: "Cancel case" })).toBeFocused();
    await page.keyboard.press("Enter");
    const cancelling = question(page, `Cancel ${number}?`);
    await expect(cancelling).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(cancelling).toBeHidden();
    await expect(more).toBeFocused();

    // Nothing is left blocking clicks afterwards.
    await button(page, "Take this case").click();
    await expect(facts(page)).toContainText(`${desk.officer.displayName} (you)`);
  });
});
