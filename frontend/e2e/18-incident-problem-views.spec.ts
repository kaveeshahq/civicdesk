import { expect, test, type Locator, type Page } from "@playwright/test";

import { panel, question, seriousProblems, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";
import { prepareOngoing, type Ongoing } from "./watch-data";

const seed = loadSeed();
const watch = seed.watch;
const base = `/i/${watch.institution.id}`;

/** Pages that were left stay alive, hidden: "on the page" means on the part that can be seen. */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name }));
const standing = (page: Page) => seen(page.getByTestId("incident-standing"));
const timeline = (page: Page) => seen(page.getByTestId("timeline"));

/** Closes a form without saving. Where something was typed, leaving asks first. */
async function cancel(form: Locator, typed = false) {
  await form.getByRole("button", { name: "Cancel", exact: true }).click();
  if (typed) {
    const leaving = form.page().getByRole("alertdialog", { name: "Leave without saving?" });
    await leaving.getByRole("button", { name: "Leave without saving" }).click();
  }
  await expect(form).toBeHidden();
}

/** Made once, by whichever test comes first, through the IT Officer signed in on its page. */
let ongoing: Ongoing | undefined;
async function prepared(page: Page): Promise<Ongoing> {
  ongoing ??= await prepareOngoing(page, seed, "views");
  return ongoing;
}

test.describe.configure({ mode: "serial" });

test.describe("the screens for incidents and problems are usable by everyone", () => {
  for (const colorScheme of ["light", "dark"] as const) {
    test(`no serious accessibility problems around incidents (${colorScheme})`, async ({ page, browser }) => {
      test.setTimeout(300_000);
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, watch.officer.email);
      const { outage, eased } = await prepared(page);

      await page.goto(base);
      await expect(seen(page.getByTestId("number-incidents-current"))).not.toHaveText("");
      expect(await seriousProblems(page), "home with the disruptions counted").toEqual([]);

      await page.goto(`${base}/incidents`);
      await expect(seen(page.getByTestId("incident-row")).first()).toBeVisible();
      await button(page, "More filters").click();
      await expect(seen(page.getByRole("combobox", { name: "Place" }))).toBeVisible();
      await expect(seen(page.getByRole("region", { name: "Incidents" }))).toHaveAttribute("aria-busy", "false");
      expect(await seriousProblems(page), "incidents going on, with the filters").toEqual([]);
      await snap(page, `incidents-list-${colorScheme}`);
      await seen(page.getByRole("searchbox", { name: "Find an incident" })).fill("nothing is called this");
      await expect(seen(page.getByText("No incident matches"))).toBeVisible();
      expect(await seriousProblems(page), "incidents, nothing found").toEqual([]);

      await button(page, "Write down an incident").first().click();
      const form = panel(page, "Write down an incident");
      await form.getByRole("button", { name: "Write it down" }).click();
      await expect(form.getByText("Choose how bad it is.")).toBeVisible();
      expect(await seriousProblems(page), "incident form with errors").toEqual([]);
      await snap(page, `incident-form-errors-${colorScheme}`);
      await cancel(form);

      // Something that is down: the box that says so, the facts, the cases, the timeline.
      await page.goto(`${base}/incidents/${outage.id}`);
      await expect(heading(page, outage.title)).toBeVisible();
      await expect(standing(page)).toContainText("Down for 1 h 3");
      await expect(timeline(page).locator("li").first()).toBeVisible();
      await expect(seen(page.getByTestId("incident-cases")).getByRole("button", { name: /^Take off IT-/ })).toBeVisible();
      await expect(seen(page.getByTestId("problems-behind"))).toBeVisible();
      expect(await seriousProblems(page), "incident that is down").toEqual([]);
      await snap(page, `incident-down-${colorScheme}`);

      await button(page, "More actions").click();
      await expect(page.getByRole("menuitem", { name: "Correct the details" })).toBeVisible();
      expect(await seriousProblems(page), "further actions of an incident").toEqual([]);
      await page.getByRole("menuitem", { name: "Correct the details" }).click();
      const correcting = panel(page, `Correct ${outage.number}`);
      await expect(correcting.getByTestId("chosen-equipment")).toContainText(watch.switch.assetNumber);
      expect(await seriousProblems(page), "correcting an incident").toEqual([]);
      await cancel(correcting);

      await button(page, "It works again with a workaround").click();
      const meanwhile = panel(page, `${outage.number} works again with a workaround`);
      await meanwhile.getByRole("button", { name: "Record the workaround" }).click();
      await expect(meanwhile.getByText("Say what the workaround is.", { exact: true })).toBeVisible();
      expect(await seriousProblems(page), "workaround form with an error").toEqual([]);
      await snap(page, `incident-workaround-errors-${colorScheme}`);
      await cancel(meanwhile);

      await button(page, "More actions").click();
      await page.getByRole("menuitem", { name: "Withdraw, it was entered by mistake" }).click();
      const withdrawing = question(page, `Withdraw ${outage.number}?`);
      await expect(withdrawing.getByLabel("Why is it being withdrawn?")).toBeVisible();
      expect(await seriousProblems(page), "withdrawing an incident").toEqual([]);
      await withdrawing.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(withdrawing).toBeHidden();

      await seen(page.getByTestId("incident-facts")).getByRole("button", { name: "Give to someone else" }).click();
      const giving = page.getByRole("dialog", { name: `Who is responsible for ${outage.number}?` });
      await expect(giving.getByRole("combobox", { name: /^Person/ }).locator("option", { hasText: watch.secondOfficer.displayName })).toHaveCount(1);
      expect(await seriousProblems(page), "choosing who is responsible").toEqual([]);
      await giving.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(giving).toBeHidden();

      await seen(page.getByTestId("incident-cases")).getByRole("button", { name: "Add a case" }).click();
      const picker = page.getByRole("dialog", { name: `Which case is part of ${outage.number}?` });
      await picker.getByLabel("Find a case").fill(seed.tag);
      await expect(picker.getByText("Already part of it")).toBeVisible();
      expect(await seriousProblems(page), "choosing a case for an incident").toEqual([]);
      await snap(page, `incident-case-picker-${colorScheme}`);
      await picker.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(picker).toBeHidden();

      // Working again for now, and one that was put right.
      await page.goto(`${base}/incidents/${eased.id}`);
      await expect(standing(page)).toContainText("Working again with a workaround after 1 day");
      await expect(seen(page.getByTestId("incident-workaround"))).toContainText("Urgent letters go by fax");
      expect(await seriousProblems(page), "incident with a workaround").toEqual([]);
      await snap(page, `incident-eased-${colorScheme}`);
      await page.goto(`${base}/incidents/${watch.powerCuts[0].id}`);
      await expect(standing(page)).toContainText("Worked again after 3 h");
      expect(await seriousProblems(page), "incident that was put right").toEqual([]);

      await page.goto(`${base}/incidents/${watch.institution.id}`);
      await expect(page.getByRole("heading", { name: "We could not find that incident" })).toBeVisible();
      expect(await seriousProblems(page), "incident that is not there").toEqual([]);

      // What everyone sees, in a browser of their own.
      const context = await browser.newContext({ colorScheme });
      const theirs = await context.newPage();
      try {
        await signInFromStart(theirs, watch.reporter.email);
        await expect(seen(theirs.getByTestId("disruption-notice"))).toContainText(outage.title);
        expect(await seriousProblems(theirs), "home of staff with a disruption").toEqual([]);
        await snap(theirs, `home-staff-disruptions-${colorScheme}`);
        await button(theirs, "Report a problem").click();
        const reporting = panel(theirs, "Report a case");
        await expect(reporting.getByTestId("disruption-notice")).toBeVisible();
        expect(await seriousProblems(theirs), "reporting while something is disrupted").toEqual([]);
        await reporting.getByRole("button", { name: "Cancel", exact: true }).click();
        await expect(reporting).toBeHidden();
        await theirs.goto(`${base}/incidents`);
        await expect(seen(theirs.getByTestId("disruption")).first()).toBeVisible();
        expect(await seriousProblems(theirs), "service status with disruptions").toEqual([]);
        await snap(theirs, `service-status-${colorScheme}`);
      } finally {
        await context.close();
      }
    });

    test(`no serious accessibility problems around problems (${colorScheme})`, async ({ page }) => {
      test.setTimeout(300_000);
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, watch.officer.email);
      const { problem, action, outage } = await prepared(page);

      await page.goto(`${base}/problems`);
      await expect(seen(page.getByTestId("problem-row")).first()).toBeVisible();
      await expect(seen(page.getByTestId("shortcut-actions"))).toContainText("open");
      expect(await seriousProblems(page), "problems being worked on").toEqual([]);
      await snap(page, `problems-list-${colorScheme}`);
      await seen(page.getByRole("group", { name: "Show" })).getByRole("button", { name: "Known issues", exact: true }).click();
      await expect(seen(page.getByTestId("problem-row")).first()).toContainText("Meanwhile:");
      // While a list is fetched again it is dimmed: wait until it has settled.
      await expect(seen(page.getByRole("region", { name: "Problems" }))).toHaveAttribute("aria-busy", "false");
      expect(await seriousProblems(page), "known issues").toEqual([]);
      await seen(page.getByRole("searchbox", { name: "Find a problem" })).fill("nothing is called this");
      await expect(seen(page.getByText("No problem matches"))).toBeVisible();
      expect(await seriousProblems(page), "problems, nothing found").toEqual([]);

      await button(page, "Write down a problem").first().click();
      const form = panel(page, "Write down a problem");
      await form.getByRole("checkbox", { name: /This is a known issue/ }).check();
      await form.getByRole("button", { name: "Write it down" }).click();
      await expect(form.getByText("Choose the kind of problem.")).toBeVisible();
      expect(await seriousProblems(page), "problem form with errors").toEqual([]);
      await snap(page, `problem-form-errors-${colorScheme}`);
      await cancel(form, true);

      await page.goto(`${base}/problems/${problem.id}`);
      await expect(heading(page, problem.title)).toBeVisible();
      await expect(seen(page.getByTestId("problem-action"))).toHaveCount(2);
      await expect(seen(page.getByTestId("resolve-blocked"))).toBeVisible();
      await expect(seen(page.getByTestId("problem-incidents"))).toContainText(outage.number);
      await expect(timeline(page).locator("li").first()).toBeVisible();
      expect(await seriousProblems(page), "problem whose cause is known").toEqual([]);
      await snap(page, `problem-detail-${colorScheme}`);

      await seen(page.getByTestId("problem-actions")).getByRole("button", { name: "Add an action" }).click();
      const asking = panel(page, "Add a corrective action");
      await asking.getByRole("button", { name: "Add the action" }).click();
      await expect(asking.getByText("Choose who does it.")).toBeVisible();
      expect(await seriousProblems(page), "action form with errors").toEqual([]);
      await snap(page, `problem-action-errors-${colorScheme}`);
      await cancel(asking);

      await button(page, `Give up the action: ${action}`).click();
      const giving = question(page, "Give this action up?");
      await expect(giving.getByLabel("Why is it given up?")).toBeVisible();
      expect(await seriousProblems(page), "giving an action up").toEqual([]);
      await giving.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(giving).toBeHidden();

      await button(page, "More actions").click();
      await page.getByRole("menuitem", { name: "That was not the cause" }).click();
      const back = question(page, `That was not the cause of ${problem.number}?`);
      await expect(back.getByLabel("What happened?")).toBeVisible();
      expect(await seriousProblems(page), "taking the cause back").toEqual([]);
      await back.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(back).toBeHidden();

      await button(page, "More actions").click();
      await page.getByRole("menuitem", { name: "Correct the details" }).click();
      const correcting = panel(page, `Correct ${problem.number}`);
      await expect(correcting.getByLabel(/^The cause/)).toHaveValue(/no ventilation/);
      expect(await seriousProblems(page), "correcting a problem").toEqual([]);
      await cancel(correcting);

      await seen(page.getByTestId("problem-incidents")).getByRole("button", { name: "Add an incident" }).click();
      const picker = page.getByRole("dialog", { name: `Which incident is ${problem.number} behind?` });
      await picker.getByLabel("Find an incident").fill(seed.tag);
      await expect(picker.getByText("Already linked")).toBeVisible();
      expect(await seriousProblems(page), "choosing an incident for a problem").toEqual([]);
      await picker.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(picker).toBeHidden();

      await page.goto(`${base}/problems/repeats`);
      await expect(seen(page.getByTestId("repeat-line")).first()).toBeVisible();
      await seen(page.getByTestId("repeat-line")).first().getByText("Show them").click();
      expect(await seriousProblems(page), "where trouble repeats").toEqual([]);
      await snap(page, `problem-repeats-${colorScheme}`);

      await page.goto(`${base}/problems/actions`);
      await expect(seen(page.getByTestId("open-action")).first()).toBeVisible();
      expect(await seriousProblems(page), "actions still to do").toEqual([]);
      await snap(page, `problem-open-actions-${colorScheme}`);

      await page.goto(`${base}/problems/${watch.institution.id}`);
      await expect(page.getByRole("heading", { name: "We could not find that problem" })).toBeVisible();
      expect(await seriousProblems(page), "problem that is not there").toEqual([]);

      // The switch tells of the incident and the problem in its own story.
      await page.goto(`${base}/assets/${watch.switch.id}`);
      const story = seen(page.getByTestId("asset-story"));
      await expect(story.locator('li[data-kind="INCIDENT"]').first()).toBeVisible();
      await expect(story.locator('li[data-kind="PROBLEM"]').first()).toBeVisible();
      await expect(story.getByRole("link", { name: new RegExp(outage.number) }).first()).toBeVisible();
      expect(await seriousProblems(page), "asset with an incident and a problem in its story").toEqual([]);
    });
  }

  test("the keyboard alone moves an incident on and adds an update, and the focus returns", async ({ page }) => {
    await signInFromStart(page, watch.officer.email);
    const { outage } = await prepared(page);
    await page.goto(`${base}/incidents/${outage.id}`);
    await expect(heading(page, outage.title)).toBeVisible();

    const step = button(page, "It works again with a workaround");
    await step.focus();
    await page.keyboard.press("Enter");
    const form = panel(page, `${outage.number} works again with a workaround`);
    await expect(form).toBeVisible();
    // The first thing to fill in has the focus, and Tab goes round inside the form.
    await expect(form.getByLabel("What is the workaround?")).toBeFocused();
    for (let presses = 0; presses < 10; presses++) {
      await page.keyboard.press("Tab");
    }
    expect(await form.evaluate((element) => element.contains(document.activeElement))).toBe(true);
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();
    await expect(step).toBeFocused();

    // The menu of further actions opens, moves and closes by keyboard.
    const more = button(page, "More actions");
    await more.focus();
    await page.keyboard.press("Enter");
    await expect(page.getByRole("menuitem", { name: "Correct the details" })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("menuitem", { name: "Correct the details" })).toBeHidden();
    await expect(more).toBeFocused();

    // An update is written and sent without leaving the keyboard.
    const box = seen(page.getByRole("textbox", { name: "Add an update" }));
    await box.focus();
    await page.keyboard.type("The engineer has arrived.");
    await page.keyboard.press("Control+Enter");
    await expect(timeline(page).locator('li[data-kind="update"]').last()).toContainText("The engineer has arrived.");
    await expect(box).toHaveValue("");
    await expect(box).toBeFocused();

    // A question that needs words: Enter in the box does not send it half written.
    await more.focus();
    await page.keyboard.press("Enter");
    await page.getByRole("menuitem", { name: "Withdraw, it was entered by mistake" }).focus();
    await page.keyboard.press("Enter");
    const withdrawing = question(page, `Withdraw ${outage.number}?`);
    await expect(withdrawing).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(withdrawing).toBeHidden();
    await expect(heading(page, outage.title)).toBeVisible();
    await expect(standing(page)).toContainText("Down for");
  });

  test("the keyboard alone asks for a corrective action and opens what repeats", async ({ page }) => {
    await signInFromStart(page, watch.officer.email);
    const { problem } = await prepared(page);
    await page.goto(`${base}/problems/${problem.id}`);
    await expect(heading(page, problem.title)).toBeVisible();

    // The step that is switched off says why to a screen reader too.
    const resolve = button(page, "It is resolved");
    await expect(resolve).toBeDisabled();
    await expect(resolve).toHaveAccessibleDescription(/still to do/);

    const add = seen(page.getByTestId("problem-actions")).getByRole("button", { name: "Add an action" });
    await add.focus();
    await page.keyboard.press("Enter");
    const asking = panel(page, "Add a corrective action");
    await expect(asking.getByLabel("What is to be done?")).toBeFocused();
    await page.keyboard.type("Clean the dust filters");
    await page.keyboard.press("Tab");
    await expect(asking.getByRole("combobox", { name: /^Who does it/ })).toBeFocused();
    await page.keyboard.press("Escape");
    // Something was typed: leaving asks first, and "Keep editing" goes back to the form.
    const leaving = page.getByRole("alertdialog", { name: "Leave without saving?" });
    await expect(leaving).toBeVisible();
    await leaving.getByRole("button", { name: "Leave without saving" }).focus();
    await page.keyboard.press("Enter");
    await expect(asking).toBeHidden();
    await expect(add).toBeFocused();

    await page.goto(`${base}/problems/repeats`);
    const line = seen(page.getByTestId("repeat-line")).filter({ hasText: watch.switch.description });
    await line.locator("summary").focus();
    await page.keyboard.press("Enter");
    await expect(line.getByRole("link", { name: new RegExp(watch.switchCases[0].caseNumber) })).toBeVisible();
  });
});
