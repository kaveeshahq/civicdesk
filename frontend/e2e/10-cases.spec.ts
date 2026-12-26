import { expect, test, type Browser, type Locator, type Page } from "@playwright/test";

import { panel, question, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();
const desk = seed.desk;
const base = `/i/${desk.institution.id}`;

/**
 * A page that was left stays alive, hidden, so that coming back is instant. Whatever is
 * looked for on "the page" therefore means: on the part of it that can be seen.
 */
const seen = (locator: Locator) => locator.filter({ visible: true });
const state = (page: Page) => seen(page.getByTestId("case-state"));
const facts = (page: Page) => seen(page.getByTestId("case-facts"));
const history = (page: Page) => seen(page.getByTestId("case-history"));
const progress = (page: Page) => seen(page.getByTestId("case-progress"));
const rows = (page: Page) => seen(page.getByTestId("case-row"));
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name }));
const view = (page: Page, name: string) => seen(page.getByRole("group", { name: "Show" })).getByRole("button", { name, exact: true });

/** A case number, such as IT-2026-0001. */
const NUMBER = /^IT-\d{4}-\d{4,}$/;

const REPAIR = `Laptop screen flickers (${seed.tag})`;
const REQUEST = `Need access to the shared drive (${seed.tag})`;
const PAYROLL = `Payroll program will not open (${seed.tag})`;
const PROJECTOR = `Projector shows no picture (${seed.tag})`;

/** Opens the app as one more person, next to whoever is already signed in elsewhere. */
async function another(browser: Browser, email: string): Promise<Page> {
  const context = await browser.newContext();
  const page = await context.newPage();
  await signInFromStart(page, email);
  return page;
}

/** Answers the question on screen, writing what it asks for. */
async function answer(page: Page, title: string | RegExp, confirm: string, written?: { label: string; text: string }) {
  const asked = question(page, title);
  await expect(asked).toBeVisible();
  if (written) {
    await asked.getByLabel(written.label).fill(written.text);
  }
  await asked.getByRole("button", { name: confirm, exact: true }).click();
  await expect(asked).toBeHidden();
}

test.describe.configure({ mode: "serial" });

test.describe("a case, from the report to being closed", () => {
  let repairUrl = "";
  let repairNumber = "";

  test("a member of staff reports broken equipment from the home page, in a minute", async ({ page }) => {
    await signInFromStart(page, desk.reporter.email);
    await expect(page).toHaveURL(new RegExp(`${base}$`));

    // The home page of someone who reports: one big thing to do, and their own cases.
    await expect(page.getByText("Something not working, or need something from IT?")).toBeVisible();
    const own = page.getByRole("region", { name: "Your open cases" });
    await expect(own).toContainText("You have nothing open.");
    await expect(page.getByRole("heading", { name: "Cases right now" })).toHaveCount(0);
    await expect(page.getByRole("region", { name: "Assigned to you" })).toHaveCount(0);
    await snap(page, "home-staff");

    await page.getByRole("button", { name: "Report a problem" }).click();
    const form = panel(page, "Report a case");
    await expect(form).toBeVisible();

    // Sending it empty says what is missing, each next to its own field.
    await form.getByRole("button", { name: "Send report" }).click();
    await expect(form.getByText("Choose what it is about.")).toBeVisible();
    await expect(form.getByText("Say in a few words what it is about.")).toBeVisible();
    await expect(form.getByText("Describe what happened, so IT staff know where to start.")).toBeVisible();
    await expect(form.getByText("Choose a category.")).toBeVisible();

    // A request for help does not press anyone about equipment; a repair is about a piece of it.
    await form.getByRole("radio", { name: "I need help with something" }).check();
    await expect(form.getByRole("button", { name: "Say which equipment this is about" })).toBeVisible();
    await form.getByRole("radio", { name: "Something is broken" }).check();
    await expect(form.getByText("Choose what it is about.")).toHaveCount(0);

    // The equipment in their own care is offered, so no serial number has to be copied.
    const laptop = form.getByRole("button", { name: new RegExp(desk.laptop.assetNumber) });
    await expect(laptop).toContainText(desk.laptop.description);
    await expect(form.getByLabel("Find in the asset register")).toHaveCount(0);
    await laptop.click();
    await expect(form.getByTestId("chosen-equipment")).toContainText(desk.laptop.assetNumber);
    await expect(form.getByLabel("Describe the equipment (optional)")).toHaveCount(0);
    await form.getByRole("button", { name: "Choose something else" }).click();
    await expect(form.getByLabel("Describe the equipment (optional)")).toBeVisible();
    await form.getByRole("button", { name: new RegExp(desk.laptop.assetNumber) }).click();

    await form.getByLabel("In a few words").fill(REPAIR);
    await form.getByLabel("What happened?").fill("The screen flickers whenever the lid is moved.\nIt started on Monday.");
    await form.getByLabel("Category").selectOption({ label: "Computer" });
    await expect(form.getByLabel("How pressing is it?")).toHaveValue("NORMAL");
    // Filed under their own department and location unless they say otherwise.
    await expect(form.getByLabel("Department").locator("option:checked")).toHaveText(
      `My own department (${desk.finance.name})`,
    );
    await expect(form.getByLabel("Location").locator("option:checked")).toHaveText(
      `My own location (${desk.headOffice.name})`,
    );
    await snap(page, "case-report-form");
    await form.getByRole("button", { name: "Send report" }).click();

    // Straight to the case, which says where it stands.
    await expect(page).toHaveURL(new RegExp(`${base}/cases/[0-9a-f-]{36}$`));
    await expect(heading(page, REPAIR)).toBeVisible();
    await expect(page.getByText(/Your case IT-\d{4}-\d+ was reported\. IT staff have been told\./)).toBeVisible();
    repairUrl = new URL(page.url()).pathname;
    await expect(state(page)).toHaveText("Reported");
    await expect(progress(page).locator('[data-state="current"]')).toContainText("Reported");
    await expect(facts(page)).toContainText("Nobody yet");
    await expect(facts(page)).toContainText(desk.finance.name);
    await expect(facts(page)).toContainText(desk.headOffice.name);
    await expect(facts(page)).toContainText(desk.laptop.assetNumber);
    await expect(facts(page)).toContainText(desk.laptop.description);
    await expect(facts(page)).toContainText(`${desk.reporter.displayName} (you)`);
    await expect(history(page)).toContainText(`${desk.reporter.displayName} reported this case`);
    await expect(page.getByText("You can correct or withdraw this case until IT staff start on it.")).toBeVisible();
    repairNumber = (await seen(page.getByText(NUMBER)).first().innerText()).trim();

    // Nothing to move, nobody to assign: those are for IT staff.
    await expect(button(page, "Take this case")).toHaveCount(0);
    await expect(button(page, "Inspect it here")).toHaveCount(0);

    // A slip in the report can be put right while nobody has started.
    await button(page, "Correct details").click();
    const correction = panel(page, `Correct ${repairNumber}`);
    await expect(correction.getByText("The kind of case cannot be changed after it was reported.")).toBeVisible();
    await expect(correction.getByTestId("chosen-equipment")).toContainText(desk.laptop.assetNumber);
    await expect(correction.getByLabel("Department").locator("option:checked")).toHaveText(desk.finance.name);
    await correction.getByLabel("How pressing is it?").selectOption({ label: "High" });
    await expect(correction.getByText("It holds up important work.")).toBeVisible();
    await correction.getByRole("button", { name: "Save changes" }).click();
    await expect(correction).toBeHidden();
    await expect(state(page)).toContainText("High priority");
    await expect(history(page)).toContainText(`${desk.reporter.displayName} corrected the details`);
    await snap(page, "case-reported");
  });

  test("a report made by mistake can be withdrawn, with a reason, and leaves the open list", async ({ page }) => {
    await signInFromStart(page, desk.reporter.email);
    await page.getByRole("navigation", { name: "Main menu" }).getByRole("link", { name: "My cases" }).click();
    await expect(heading(page, "My cases")).toBeVisible();
    await expect(rows(page)).toHaveCount(1);

    await button(page, "Report a case").first().click();
    const form = panel(page, "Report a case");
    await form.getByRole("radio", { name: "I need help with something" }).check();
    await form.getByLabel("In a few words").fill(REQUEST);
    await form.getByLabel("What happened?").fill("I moved to Finance and cannot open the Finance folder.");
    await form.getByLabel("Category").selectOption({ label: "Network or internet" });
    await form.getByRole("button", { name: "Send report" }).click();
    await expect(heading(page, REQUEST)).toBeVisible();
    await expect(progress(page).getByRole("listitem")).toHaveCount(4);

    await button(page, "Withdraw this case").click();
    const asked = question(page, /^Withdraw IT-/);
    await expect(asked).toContainText("It cannot be opened again.");
    await asked.getByRole("button", { name: "Withdraw the case" }).click();
    await expect(asked.getByText("Please say why. The reason is kept on record.")).toBeVisible();
    await asked.getByLabel("Why?").fill("A colleague showed me where it is.");
    await asked.getByRole("button", { name: "Withdraw the case" }).click();
    await expect(asked).toBeHidden();

    await expect(state(page)).toHaveText("Cancelled");
    await expect(page.getByText("This case was cancelled. The reason is in the history below.")).toBeVisible();
    await expect(progress(page)).toHaveCount(0);
    await expect(history(page)).toContainText("from \u201cReported\u201d to \u201cCancelled\u201d");
    await expect(history(page)).toContainText("A colleague showed me where it is.");
    await expect(button(page, "Withdraw this case")).toHaveCount(0);
    await expect(button(page, "Correct details")).toHaveCount(0);

    // The list opens on what is still open. Everything else is one click away.
    await seen(page.getByRole("link", { name: "My cases" })).first().click();
    await expect(view(page, "Open")).toHaveAttribute("aria-pressed", "true");
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText(REPAIR);
    // Someone who only sees their own cases is not shown views about who has a case.
    await expect(view(page, "Unassigned")).toHaveCount(0);
    await expect(view(page, "Reported by me")).toHaveCount(0);
    await view(page, "All").click();
    await expect(page).toHaveURL(/\/cases\?view=all$/);
    await expect(rows(page)).toHaveCount(2);
    await expect(rows(page).filter({ hasText: REQUEST })).toContainText("Cancelled");
    await snap(page, "cases-own");
  });

  test("a colleague in another department cannot see it, by list or by address", async ({ page }) => {
    await signInFromStart(page, desk.colleague.email);
    await page.goto(`${base}/cases?view=all`);
    await expect(heading(page, "My cases")).toBeVisible();
    await expect(page.getByRole("heading", { name: "No cases yet" })).toBeVisible();
    await expect(page.getByText(REPAIR)).toHaveCount(0);

    await page.goto(repairUrl);
    await expect(page.getByRole("heading", { name: "We could not find this case" })).toBeVisible();
    await expect(page.getByText(REPAIR)).toHaveCount(0);

    // Nor a case of another institution, or an address that is no case at all.
    await page.goto(`${base}/cases/not-a-case`);
    await expect(page.getByRole("heading", { name: "We could not find this case" })).toBeVisible();
  });

  test("IT staff find it in their queue, take it, and say what happens next", async ({ page }) => {
    await signInFromStart(page, desk.officer.email);

    // The home page of someone who works on cases: the numbers, their own work, and the queue.
    await expect(page.getByRole("heading", { name: "Cases right now" })).toBeVisible();
    await expect(page.getByTestId("number-open")).toHaveText("1");
    await expect(page.getByTestId("number-unassigned")).toHaveText("1");
    await expect(page.getByTestId("number-approval")).toHaveText("0");
    await expect(page.getByRole("region", { name: "Assigned to you" })).toContainText("You have no open cases.");
    const queue = page.getByRole("region", { name: "Waiting for someone to take them" });
    await expect(queue.getByTestId("case-row")).toContainText(REPAIR);
    await expect(queue.getByTestId("case-row")).toContainText("High priority");
    await expect(queue.getByTestId("case-row")).toContainText(`Reported by ${desk.reporter.displayName}`);
    await expect(page.getByText("Something not working, or need something from IT?")).toHaveCount(0);
    await snap(page, "home-officer");

    // A number leads to exactly the cases it counts.
    await page.getByRole("link", { name: /Nobody has taken yet/ }).click();
    await expect(page).toHaveURL(/\/cases\?view=unassigned$/);
    await expect(heading(page, "Cases")).toBeVisible();
    await expect(view(page, "Unassigned")).toHaveAttribute("aria-pressed", "true");
    await expect(rows(page)).toHaveCount(1);
    await rows(page).first().click();
    await expect(heading(page, REPAIR)).toBeVisible();

    // One click to take it.
    await button(page, "Take this case").click();
    await expect(page.getByText(`${repairNumber} is yours now.`)).toBeVisible();
    await expect(facts(page)).toContainText(`${desk.officer.displayName} (you)`);
    await expect(button(page, "Take this case")).toHaveCount(0);
    await expect(history(page)).toContainText(`${desk.officer.displayName} took this case`);

    // It can be handed to a colleague, and only to people who work on cases.
    await button(page, "Give to someone else").click();
    const giving = page.getByRole("dialog", { name: `Who looks after ${repairNumber}?` });
    const people = giving.getByLabel("Give it to");
    await expect(people.locator("option")).toHaveText([
      "Nobody for now",
      desk.admin.displayName,
      desk.secondOfficer.displayName,
      `${desk.officer.displayName} (you)`,
    ]);
    await people.selectOption({ label: desk.secondOfficer.displayName });
    await giving.getByRole("button", { name: "Save" }).click();
    await expect(giving).toBeHidden();
    await expect(page.getByText(`${repairNumber} is now with ${desk.secondOfficer.displayName}.`)).toBeVisible();
    await expect(history(page)).toContainText(
      `${desk.officer.displayName} passed this case from ${desk.officer.displayName} to ${desk.secondOfficer.displayName}`,
    );
    await button(page, "Take this case").click();
    await expect(facts(page)).toContainText(`${desk.officer.displayName} (you)`);

    // A few words about what the case is waiting for.
    await button(page, "Say what happens next").click();
    const next = question(page, `What happens next on ${repairNumber}?`);
    await next.getByLabel("Next step (optional)").fill("Look at the hinge cable on Thursday");
    await next.getByRole("button", { name: "Save" }).click();
    await expect(next).toBeHidden();
    await expect(facts(page)).toContainText("Look at the hinge cable on Thursday");
    await expect(history(page)).toContainText(`${desk.officer.displayName} said what happens next`);

    // A comment, which the reporter will be told about.
    const comment = seen(page.getByLabel("Add a comment"));
    await button(page, "Add comment").click();
    await expect(page.getByText("Write something first.").filter({ visible: true })).toBeVisible();
    await comment.fill("Please bring the laptop to the IT room on Thursday morning.");
    await button(page, "Add comment").click();
    await expect(history(page).locator('[data-kind="comment"]')).toContainText(
      "Please bring the laptop to the IT room on Thursday morning.",
    );
    await expect(comment).toHaveValue("");
    await snap(page, "case-officer");
  });

  test("a repair done on the spot skips the travelling, and waits where it needs approval", async ({ page }) => {
    await signInFromStart(page, desk.officer.email);
    await page.goto(repairUrl);
    await expect(heading(page, REPAIR)).toBeVisible();

    // The two ways a repair can go are both in plain sight; cancelling is tucked away.
    await expect(button(page, "Inspect it here")).toBeVisible();
    await expect(button(page, "Send away for repair")).toBeVisible();
    await button(page, "More actions").click();
    await expect(page.getByRole("menuitem", { name: "Correct details" })).toBeVisible();
    await expect(page.getByRole("menuitem", { name: "Cancel case" })).toBeVisible();
    await page.keyboard.press("Escape");

    // Every step of a repair asks first, because a repair never moves backwards.
    await button(page, "Inspect it here").click();
    const inspecting = question(page, "Start the inspection?");
    await expect(inspecting).toContainText("A repair never moves backwards.");
    await inspecting.getByRole("button", { name: "Cancel" }).click();
    await expect(state(page)).toContainText("Reported");
    await button(page, "Inspect it here").click();
    await answer(page, "Start the inspection?", "Inspect it here");
    await expect(state(page)).toContainText("Being inspected");
    await expect(page.getByText(`${repairNumber} is now \u201cBeing inspected\u201d.`)).toBeVisible();

    // The line of steps shows that this equipment does not travel.
    await expect(progress(page).locator('[data-state="current"]')).toContainText("Inspection");
    await expect(progress(page).locator('[data-state="skipped"]')).toHaveCount(2);
    await expect(progress(page).locator('[data-state="skipped"]').first()).toContainText("Sent for repair");
    await snap(page, "case-inspection");

    await button(page, "Ask for approval").click();
    await answer(page, "Ask for approval?", "Ask for approval", {
      label: "Anything to add? (optional)",
      text: "The screen has to be replaced. A new one costs Rs. 45,000.",
    });
    await expect(state(page)).toContainText("Waiting for approval");
    await expect(history(page)).toContainText("The screen has to be replaced. A new one costs Rs. 45,000.");

    // IT staff cannot decide it themselves, and cannot move it past the decision.
    await expect(seen(page.getByText("The repair goes ahead once a Department Manager or an Institution Administrator has approved it."))).toBeVisible();
    await expect(button(page, "Approve")).toHaveCount(0);
    await expect(button(page, "Start repair")).toHaveCount(0);
    await expect(button(page, "More actions")).toHaveCount(0);
    await expect(button(page, "Correct details")).toBeVisible();

    await seen(page.getByRole("link", { name: "All cases" })).click();
    await view(page, "Waiting for approval").click();
    await expect(page).toHaveURL(/\/cases\?view=approval$/);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText("Waiting for approval");
  });

  test("the department manager sees their department's cases and decides the approval", async ({ page }) => {
    await signInFromStart(page, desk.manager.email);

    // Their numbers are those of their own department, and what waits for them comes first.
    await expect(page.getByRole("heading", { name: `Cases of ${desk.finance.name} right now` })).toBeVisible();
    await expect(page.getByTestId("number-open")).toHaveText("1");
    await expect(page.getByTestId("number-approval")).toHaveText("1");
    const waiting = page.getByRole("region", { name: "Waiting for your decision" });
    await expect(waiting.getByTestId("case-row")).toContainText(REPAIR);
    await expect(page.getByRole("region", { name: "Your open cases" })).toContainText("You have nothing open.");
    await expect(page.getByRole("region", { name: "Assigned to you" })).toHaveCount(0);
    await snap(page, "home-manager");

    await waiting.getByTestId("case-row").click();
    await expect(heading(page, REPAIR)).toBeVisible();
    await expect(seen(page.getByRole("heading", { name: "This repair needs your decision" }))).toBeVisible();
    // They decide; working the case is not theirs.
    await expect(button(page, "Take this case")).toHaveCount(0);
    await expect(button(page, "Correct details")).toHaveCount(0);
    await snap(page, "case-approval");

    // Refusing needs a reason, and says what it leads to.
    await button(page, "Refuse").click();
    const refusing = question(page, `Refuse the repair for ${repairNumber}?`);
    await expect(refusing).toContainText("if it never left, the case is closed");
    await refusing.getByRole("button", { name: "Refuse the repair" }).click();
    await expect(refusing.getByText("Please say why. The reason is kept on record.")).toBeVisible();
    await refusing.getByRole("button", { name: "Cancel" }).click();
    await expect(refusing).toBeHidden();

    await button(page, "Approve").click();
    await answer(page, `Approve the repair for ${repairNumber}?`, "Approve the repair", {
      label: "Anything to add? (optional)",
      text: "Approved from this year's maintenance vote.",
    });
    await expect(page.getByText(`The repair for ${repairNumber} was approved.`)).toBeVisible();
    await expect(state(page)).toContainText("Being repaired");
    await expect(seen(page.getByRole("heading", { name: "This repair needs your decision" }))).toHaveCount(0);
    await expect(history(page)).toContainText("Approved from this year's maintenance vote.");

    // The views of someone who follows a department: no handing out of cases.
    await seen(page.getByRole("link", { name: "All cases" })).click();
    await expect(seen(page.getByRole("group", { name: "Show" })).getByRole("button")).toHaveText([
      "Open",
      "Waiting for approval",
      "Reported by me",
      "All",
    ]);
    await expect(rows(page)).toHaveCount(1);
    await view(page, "Waiting for approval").click();
    await expect(page.getByRole("heading", { name: "Nothing is waiting for approval" })).toBeVisible();
  });

  test("closing asks what was done, and the person who reported it can read that", async ({ page, browser }) => {
    await signInFromStart(page, desk.officer.email);
    await page.goto(`${base}/cases?view=assigned`);
    await expect(rows(page)).toHaveCount(1);
    await rows(page).first().click();
    await expect(state(page)).toContainText("Being repaired");

    // The equipment never left, so there is nothing to return: the case can be closed.
    await expect(button(page, "Mark as returned")).toHaveCount(0);
    await button(page, "Close case").click();
    const closing = question(page, `Close ${repairNumber}?`);
    await closing.getByRole("button", { name: "Close case" }).click();
    await expect(closing.getByText("Say what was done. The person who reported the case will see this.")).toBeVisible();
    await closing.getByLabel("What was done?").fill("Replaced the screen and the hinge cable. Tested for an hour.");
    await closing.getByRole("button", { name: "Close case" }).click();
    await expect(closing).toBeHidden();

    await expect(state(page)).toContainText("Closed");
    await expect(seen(page.getByRole("region", { name: "What was done" }))).toContainText("Replaced the screen and the hinge cable.");
    await expect(progress(page).locator('[data-state="current"]')).toHaveCount(0);
    await expect(progress(page).locator('[data-state="done"]')).toHaveCount(4);
    await expect(progress(page).locator('[data-state="skipped"]')).toHaveCount(2);
    await expect(facts(page)).toContainText("Closed on");
    // A finished case can no longer be changed, by anyone.
    await expect(button(page, "Take this case")).toHaveCount(0);
    await expect(button(page, "Correct details")).toHaveCount(0);
    await expect(button(page, "More actions")).toHaveCount(0);
    await expect(button(page, /Say what happens next|Change/)).toHaveCount(0);
    await snap(page, "case-closed");

    // It has left every list of open work, and is still there under "All".
    await seen(page.getByRole("link", { name: "All cases" })).click();
    await view(page, "Open").click();
    await expect(page.getByRole("heading", { name: "No open cases" })).toBeVisible();
    await view(page, "All").click();
    await expect(rows(page)).toHaveCount(2);
    await button(page, "More filters").click();
    await seen(page.getByRole("combobox", { name: "Stage" })).selectOption({ label: "Closed" });
    await expect(page).toHaveURL(/view=all&status=CLOSED$/);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText(REPAIR);

    // The reporter was told, reads what was done, and can still say thank you.
    const theirs = await another(browser, desk.reporter.email);
    await expect(theirs.getByRole("region", { name: "Your open cases" })).toContainText("You have nothing open.");
    await expect(theirs.getByRole("region", { name: "New for you" })).toContainText(repairNumber);
    await theirs.goto(repairUrl);
    await expect(seen(theirs.getByRole("region", { name: "What was done" }))).toContainText("Replaced the screen");
    await expect(theirs.getByText("This case is finished. You can still add a comment.")).toBeVisible();
    await seen(theirs.getByLabel("Add a comment")).fill("Works perfectly again. Thank you!");
    await button(theirs, "Add comment").click();
    await expect(history(theirs)).toContainText("Works perfectly again. Thank you!");
    await theirs.context().close();
  });
});

test.describe("the other ways a case can go", () => {
  test("a request for help can pause, resume, be resolved, be taken up again, and be closed", async ({ page }) => {
    await signInFromStart(page, desk.officer.email);

    // IT staff report too, now and then: for them it is a button, not the main thing.
    await page.getByRole("button", { name: "Report a problem" }).click();
    const form = panel(page, "Report a case");
    await form.getByRole("radio", { name: "I need help with something" }).check();
    await form.getByLabel("In a few words").fill(PAYROLL);
    await form.getByLabel("What happened?").fill("It closes straight after the splash screen.");
    await form.getByLabel("Category").selectOption({ label: "Software" });
    await form.getByLabel("How pressing is it?").selectOption({ label: "Urgent" });
    await form.getByRole("button", { name: "Send report" }).click();
    await expect(heading(page, PAYROLL)).toBeVisible();
    await expect(state(page)).toContainText("Urgent");
    const number = (await seen(page.getByText(NUMBER)).first().innerText()).trim();

    // Starting is one click, and whoever starts becomes the one who looks after it.
    await button(page, "Start work").click();
    await expect(state(page)).toContainText("In progress");
    await expect(facts(page)).toContainText(`${desk.officer.displayName} (you)`);
    await expect(progress(page).locator('[data-state="current"]')).toContainText("In progress");

    await button(page, "Put on hold").click();
    await answer(page, `Put ${number} on hold?`, "Put on hold", {
      label: "Anything to add? (optional)",
      text: "Waiting for the supplier to send a new licence key.",
    });
    await expect(state(page)).toContainText("On hold");
    await expect(progress(page).locator('[data-state="current"]')).toContainText("In progress");

    await button(page, "Resume work").click();
    await expect(state(page)).toContainText("In progress");

    await button(page, "Mark as resolved").click();
    await answer(page, `Mark ${number} as resolved?`, "Mark as resolved", {
      label: "What was done?",
      text: "Entered the new licence key.",
    });
    await expect(state(page)).toContainText("Resolved");
    await expect(seen(page.getByRole("region", { name: "What was done" }))).toContainText("Entered the new licence key.");

    // The fix did not hold: back to work, and the old account no longer stands.
    await button(page, "Take up again").click();
    await answer(page, `Take ${number} up again?`, "Take up again", {
      label: "Anything to add? (optional)",
      text: "It closes again after the update.",
    });
    await expect(state(page)).toContainText("In progress");
    await expect(seen(page.getByRole("region", { name: "What was done" }))).toHaveCount(0);

    await button(page, "Mark as resolved").click();
    await answer(page, `Mark ${number} as resolved?`, "Mark as resolved", {
      label: "What was done?",
      text: "Reinstalled the program and entered the key again.",
    });
    // What was done is already said, so closing only asks whether there is anything to add.
    await button(page, "Close case").click();
    const closing = question(page, `Close ${number}?`);
    await expect(closing.getByLabel("Anything to add? (optional)")).toBeVisible();
    await closing.getByRole("button", { name: "Close case" }).click();
    await expect(closing).toBeHidden();
    await expect(state(page)).toContainText("Closed");
    await expect(progress(page).locator('[data-state="done"]')).toHaveCount(4);
    await expect(history(page)).toContainText("It closes again after the update.");
  });

  test("equipment that is sent away is followed until it is back", async ({ page }) => {
    await signInFromStart(page, desk.officer.email);
    await page.goto(`${base}/cases`);
    await button(page, "Report a case").first().click();
    const form = panel(page, "Report a case");
    await form.getByRole("radio", { name: "Something is broken" }).check();

    // IT staff can name anything in the register, by searching it.
    const search = form.getByLabel("Find in the asset register");
    await search.fill("E");
    await expect(form.getByText("Type at least 2 characters.")).toBeVisible();
    await search.fill("no such thing anywhere");
    await expect(form.getByText("Nothing in the register matches.")).toBeVisible();
    await search.fill(`Epson projector ${seed.tag}`);
    await form.getByRole("button", { name: new RegExp(desk.projector.assetNumber) }).click();
    await expect(form.getByTestId("chosen-equipment")).toContainText(desk.projector.description);

    await form.getByLabel("In a few words").fill(PROJECTOR);
    await form.getByLabel("What happened?").fill("The lamp comes on but the wall stays dark.");
    await form.getByLabel("Category").selectOption({ label: "Something else" });
    await form.getByLabel("Department").selectOption({ label: desk.records.name });
    await form.getByRole("button", { name: "Send report" }).click();
    await expect(heading(page, PROJECTOR)).toBeVisible();
    await expect(facts(page)).toContainText(desk.projector.assetNumber);
    await expect(facts(page)).toContainText(desk.records.name);

    await button(page, "Send away for repair").click();
    await answer(page, "Send the equipment away for repair?", "Send away for repair");
    await expect(state(page)).toContainText("Letter prepared");
    await expect(progress(page).locator('[data-state="current"]')).toContainText("Sent for repair");

    await button(page, "Ready for transport").click();
    await answer(page, "Is the equipment ready for transport?", "Ready for transport");
    await expect(state(page)).toContainText("Waiting for transport");
    // Until it leaves, the case can still be cancelled.
    await button(page, "More actions").click();
    await expect(page.getByRole("menuitem", { name: "Cancel case" })).toBeVisible();
    await page.keyboard.press("Escape");

    await button(page, "Mark as sent away").click();
    await answer(page, "Has the equipment been sent away?", "Mark as sent away", {
      label: "Anything to add? (optional)",
      text: "Sent with the driver to the regional workshop.",
    });
    await expect(state(page)).toContainText("Sent away");
    // Once it has left, it has to be followed until it is back.
    await button(page, "More actions").click();
    await expect(page.getByRole("menuitem", { name: "Correct details" })).toBeVisible();
    await expect(page.getByRole("menuitem", { name: "Cancel case" })).toHaveCount(0);
    await page.keyboard.press("Escape");

    await button(page, "Mark as arrived").click();
    await answer(page, "Has the equipment arrived for repair?", "Mark as arrived");
    await button(page, "Start inspection").click();
    await answer(page, "Start the inspection?", "Start inspection");
    await expect(state(page)).toContainText("Being inspected");
    await button(page, "Start repair").click();
    await answer(page, "Start the repair?", "Start repair");
    await expect(state(page)).toContainText("Being repaired");

    // It went away, so it has to come back before the case can be closed.
    await expect(button(page, "Close case")).toHaveCount(0);
    await expect(progress(page).locator('[data-state="skipped"]')).toHaveCount(0);
    await button(page, "Mark as returned").click();
    await answer(page, "Has the equipment been returned?", "Mark as returned");
    await expect(state(page)).toContainText("Returned");
    await snap(page, "case-returned");

    await button(page, "Close case").click();
    await answer(page, /^Close IT-/, "Close case", { label: "What was done?", text: "The workshop replaced the lamp unit." });
    await expect(state(page)).toContainText("Closed");
    await expect(progress(page).locator('[data-state="done"]')).toHaveCount(6);
  });

  test("an administrator may both work a case and decide its approval", async ({ page }) => {
    await signInFromStart(page, desk.admin.email);
    await expect(page.getByRole("region", { name: "Waiting for your decision" })).toContainText(
      "Nothing is waiting for your approval.",
    );
    await expect(page.getByRole("region", { name: "Assigned to you" })).toBeVisible();
    await expect(page.getByRole("region", { name: "Waiting for someone to take them" })).toBeVisible();

    await page.goto(`${base}/cases?view=all`);
    await expect(seen(page.getByRole("group", { name: "Show" })).getByRole("button")).toHaveCount(6);
    await expect(rows(page)).toHaveCount(4);
    // Everyone's cases, with who reported them and where.
    await expect(rows(page).filter({ hasText: REPAIR })).toContainText(`Reported by ${desk.reporter.displayName}`);
    await expect(rows(page).filter({ hasText: REPAIR })).toContainText(desk.finance.name);
  });
});

test.describe("the list of cases", () => {
  test("search, quick views and filters live in the address, and Back undoes them", async ({ page }) => {
    await signInFromStart(page, desk.officer.email);

    // Opened from a link somebody shared.
    await page.goto(`${base}/cases?view=all&type=EQUIPMENT_REPAIR&priority=HIGH`);
    await expect(view(page, "All")).toHaveAttribute("aria-pressed", "true");
    // Filters that narrow the list are in sight from the start.
    await expect(seen(page.getByRole("combobox", { name: "Kind" }))).toHaveValue("EQUIPMENT_REPAIR");
    await expect(seen(page.getByRole("combobox", { name: "Priority" }))).toHaveValue("HIGH");
    await expect(button(page, "More filters")).toContainText("2 on");
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText(REPAIR);

    await seen(page.getByRole("combobox", { name: "Priority" })).selectOption({ label: "Any priority" });
    await expect(page).toHaveURL(/view=all&type=EQUIPMENT_REPAIR$/);
    await expect(rows(page)).toHaveCount(2);
    await page.goBack();
    await expect(seen(page.getByRole("combobox", { name: "Priority" }))).toHaveValue("HIGH");
    await expect(rows(page)).toHaveCount(1);

    await button(page, "Clear filters").click();
    await expect(page).toHaveURL(/\/cases\?view=all$/);
    await expect(rows(page)).toHaveCount(4);

    // By department, for those who see more than their own.
    await seen(page.getByRole("combobox", { name: "Department" })).selectOption({ label: desk.records.name });
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText(PROJECTOR);
    await button(page, "Clear filters").click();

    // Search by a word of the title, or by the number.
    await seen(page.getByRole("searchbox", { name: "Find a case" })).fill("payroll");
    await expect(page).toHaveURL(/q=payroll/);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page)).toContainText(PAYROLL);
    await seen(page.getByRole("searchbox", { name: "Find a case" })).fill("nothing like this");
    await expect(page.getByRole("heading", { name: "No case matches" })).toBeVisible();
    await button(page, "Clear filters").last().click();
    await expect(rows(page)).toHaveCount(4);

    // Oldest first, when the longest wait matters.
    await seen(page.getByRole("combobox", { name: "Order" })).selectOption({ label: "Oldest first" });
    await expect(page).toHaveURL(/sort=oldest/);
    await expect(rows(page).first()).toContainText(REPAIR);

    // The stage filter belongs to "All"; the other views choose the stage themselves.
    await seen(page.getByRole("combobox", { name: "Stage" })).selectOption({ label: "Cancelled" });
    await expect(rows(page)).toHaveCount(1);
    await view(page, "Open").click();
    await expect(page).not.toHaveURL(/status=/);
    await expect(seen(page.getByRole("combobox", { name: "Stage" }))).toHaveCount(0);
    await expect(page.getByRole("heading", { name: "No open cases" })).toBeVisible();
  });

  test("a view that is not a person's to use, or nonsense in the address, simply shows their open cases", async ({
    page,
  }) => {
    await signInFromStart(page, desk.reporter.email);
    await page.goto(`${base}/cases?view=unassigned&status=CLOSED&type=NONSENSE&department=${desk.records.id}&page=7`);
    await expect(heading(page, "My cases")).toBeVisible();
    await expect(view(page, "Open")).toHaveAttribute("aria-pressed", "true");
    await expect(page.getByRole("heading", { name: "You have no open cases" })).toBeVisible();
    await expect(seen(page.getByRole("combobox", { name: "Department" }))).toHaveCount(0);
  });

  test("when two people correct the same case, the second is told and loses nobody's work", async ({ page, browser }) => {
    await signInFromStart(page, desk.officer.email);
    await button(page, "Report a problem").click();
    const form = panel(page, "Report a case");
    await form.getByRole("radio", { name: "I need help with something" }).check();
    await form.getByLabel("In a few words").fill(`Email signature is wrong (${seed.tag})`);
    await form.getByLabel("What happened?").fill("It still shows my old designation.");
    await form.getByLabel("Category").selectOption({ label: "Email or account" });
    await form.getByRole("button", { name: "Send report" }).click();
    await expect(heading(page, /Email signature is wrong/)).toBeVisible();
    const url = new URL(page.url()).pathname;

    await button(page, "More actions").click();
    await page.getByRole("menuitem", { name: "Correct details" }).click();
    const mine = panel(page, /^Correct IT-/);
    await mine.getByLabel("What happened?").fill("It still shows my old designation and phone number.");

    // Meanwhile a colleague changes the same case.
    const other = await another(browser, desk.secondOfficer.email);
    await other.goto(url);
    await button(other, "More actions").click();
    await other.getByRole("menuitem", { name: "Correct details" }).click();
    const theirs = panel(other, /^Correct IT-/);
    await theirs.getByLabel("How pressing is it?").selectOption({ label: "Low" });
    await theirs.getByRole("button", { name: "Save changes" }).click();
    await expect(state(other)).toContainText("Low priority");
    await other.context().close();

    await mine.getByRole("button", { name: "Save changes" }).click();
    await expect(mine.getByText("Someone else changed this while you were editing")).toBeVisible();
    await mine.getByRole("button", { name: "Load the latest version" }).click();
    await expect(mine.getByLabel("How pressing is it?")).toHaveValue("LOW");
    await expect(mine.getByLabel("What happened?")).toHaveValue("It still shows my old designation.");
    await mine.getByLabel("What happened?").fill("It still shows my old designation and phone number.");
    await mine.getByRole("button", { name: "Save changes" }).click();
    await expect(mine).toBeHidden();
    await expect(seen(page.getByRole("region", { name: "What was reported" }))).toContainText("and phone number");
    await expect(state(page)).toContainText("Low priority");

    // A step somebody else already took is explained, not just refused.
    const late = await another(browser, desk.secondOfficer.email);
    await late.goto(url);
    await expect(button(late, "Start work")).toBeVisible();
    await button(page, "Start work").click();
    await expect(state(page)).toContainText("In progress");
    await button(late, "Start work").click();
    await expect(late.getByText("That step is no longer possible: the case has moved on in the meantime.")).toBeVisible();
    await expect(state(late)).toContainText("In progress");
    await late.context().close();
  });
});
