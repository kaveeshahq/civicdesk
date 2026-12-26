import { expect, test, type Locator, type Page } from "@playwright/test";

import { callApi, menuLabels, panel, question, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";
import { dayFromToday } from "./watch-data";

const seed = loadSeed();
const watch = seed.watch;
const base = `/i/${watch.institution.id}`;
const api = `/institutions/${watch.institution.id}`;

/** Pages that were left stay alive, hidden: "on the page" means on the part that can be seen. */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name }));
const rows = (page: Page) => seen(page.getByTestId("problem-row"));
const state = (page: Page) => seen(page.getByTestId("problem-state"));
const progress = (page: Page) => seen(page.getByTestId("problem-progress"));
const facts = (page: Page) => seen(page.getByTestId("problem-facts"));
const timeline = (page: Page) => seen(page.getByTestId("timeline"));
const actions = (page: Page) => seen(page.getByTestId("problem-actions"));
const actionRows = (page: Page) => actions(page).getByTestId("problem-action");
const itsIncidents = (page: Page) => seen(page.getByTestId("problem-incidents"));
const itsCases = (page: Page) => seen(page.getByTestId("problem-cases"));
const behind = (page: Page) => seen(page.getByTestId("problems-behind"));
const repeats = (page: Page) => seen(page.getByTestId("repeat-line"));
const blocked = (page: Page) => seen(page.getByTestId("resolve-blocked"));
const view = (page: Page, name: string) => seen(page.getByRole("group", { name: "Show" })).getByRole("button", { name, exact: true });
const menu = (page: Page, name: string) =>
  page.getByRole("navigation", { name: "Main menu" }).first().getByRole("link", { name, exact: true });

async function more(page: Page, action: string) {
  await button(page, "More actions").click();
  await page.getByRole("menuitem", { name: action, exact: true }).click();
}

const switchTitle = `The switch at Matara drops the network (${seed.tag})`;
const generatorTitle = `The generator at Matara does not take over (${seed.tag})`;
const meanwhile = "Start the generator by hand from the panel beside the gate.";
const firstAction = "Replace the power supply of the switch";
const changedAction = "Replace the power supply and the fan";
const secondAction = "Move the switch to a cooler room";

/** The problem about the switch, followed from the first notice to closed. */
const about = { id: "", number: "" };
/** The known issue about the generator. */
const known = { id: "", number: "" };

interface Found {
  content: { id: string; problemNumber: string }[];
}

async function find(page: Page, words: string) {
  const found = await callApi<Found>(page, "GET", `${api}/problems?q=${encodeURIComponent(words)}`);
  expect(found.content).toHaveLength(1);
  return { id: found.content[0].id, number: found.content[0].problemNumber };
}

test.describe.configure({ mode: "serial" });

test.describe("problems", () => {
  test("where trouble repeats is pointed out, and a problem is written down from it", async ({ page }) => {
    await signInFromStart(page, watch.officer.email);
    await menu(page, "Problems").click();
    await expect(heading(page, "Problems")).toBeVisible();
    await expect(view(page, "Being worked on")).toHaveAttribute("aria-pressed", "true");
    await expect(seen(page.getByText("No problem is being worked on"))).toBeVisible();
    await expect(seen(page.getByTestId("shortcut-repeats"))).toContainText("2 without a problem yet");
    await snap(page, "problems-empty");

    await seen(page.getByTestId("shortcut-repeats")).click();
    await expect(heading(page, "Where trouble repeats")).toBeVisible();
    await expect(repeats(page)).toHaveCount(2);
    const switchLine = repeats(page).filter({ hasText: watch.switch.description });
    await expect(switchLine).toContainText("3 cases");
    await expect(switchLine).toContainText(watch.switch.assetNumber);
    const powerLine = repeats(page).filter({ hasText: `Power at ${watch.branch.name}` });
    await expect(powerLine).toContainText("3 incidents");
    // What it was is one click away, without leaving the page.
    await switchLine.getByText("Show them").click();
    for (const reported of watch.switchCases) {
      await expect(switchLine.getByRole("link", { name: new RegExp(reported.caseNumber) })).toBeVisible();
    }
    await snap(page, "problem-repeats");

    // Everything known is filled in: a title to reword, the kind, the equipment, the cases.
    await switchLine.getByRole("button", { name: `Write down a problem about ${watch.switch.description}` }).click();
    const form = panel(page, "Write down a problem");
    await expect(form.getByLabel("What keeps happening?")).toHaveValue(`${watch.switch.description} keeps having trouble`);
    await expect(form.getByRole("combobox", { name: /^What kind of problem/ }).locator("option:checked")).toHaveText("Equipment");
    await expect(form.getByTestId("chosen-equipment")).toContainText(watch.switch.assetNumber);
    await expect(form.getByText("The 3 cases it was noticed from will be linked to it.")).toBeVisible();
    await snap(page, "problem-form-from-repeat");
    await form.getByLabel("What keeps happening?").fill(switchTitle);
    await form.getByRole("button", { name: "Write it down" }).click();
    await expect(form).toBeHidden();

    await expect(heading(page, switchTitle)).toBeVisible();
    await expect(state(page)).toContainText("New");
    await expect(progress(page).locator('li[aria-current="step"]')).toContainText("Written down");
    await expect(facts(page)).toContainText(watch.switch.assetNumber);
    await expect(facts(page)).toContainText(watch.officer.displayName);
    for (const reported of watch.switchCases) {
      await expect(itsCases(page)).toContainText(reported.caseNumber);
    }
    await expect(itsIncidents(page)).toContainText("No incident is linked yet.");
    await snap(page, "problem-new");

    Object.assign(about, await find(page, "drops the network"));
    expect(about.number).toMatch(/^PRB-\d{4}-\d{4}$/);
    expect(page.url()).toContain(about.id);

    // The line no longer asks for a problem: it says which one looks at it.
    await page.goto(`${base}/problems/repeats`);
    const looked = repeats(page).filter({ hasText: watch.switch.description });
    await expect(looked.getByTestId("repeat-problems")).toContainText(about.number);
    await expect(looked.getByRole("button", { name: /Write down a problem/ })).toHaveCount(0);
    await expect(repeats(page).filter({ hasText: "Power at" }).getByRole("button", { name: /Write down a problem/ })).toHaveCount(1);
    await snap(page, "problem-repeats-covered");
  });

  test("the problem goes from looking for the cause to closed, with its corrective actions", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, watch.officer.email);
    await page.goto(`${base}/problems/${about.id}`);
    await expect(heading(page, switchTitle)).toBeVisible();

    await button(page, "Start looking for the cause").click();
    await expect(state(page)).toContainText("Looking for the cause");
    await expect(progress(page).locator('li[aria-current="step"]')).toContainText("Looking for the cause");
    await expect(timeline(page)).toContainText(`${watch.officer.displayName} started looking for the cause`);

    // The cause: the step asks for it.
    await button(page, "The cause is known").click();
    const cause = question(page, `The cause of ${about.number} is known`);
    await cause.getByRole("button", { name: "Record the cause" }).click();
    await expect(cause.getByText("Say what the cause is.", { exact: true })).toBeVisible();
    await cause.getByLabel("What is the cause?").fill("The power supply overheats: the rack has no ventilation.");
    await cause.getByRole("button", { name: "Record the cause" }).click();
    await expect(cause).toBeHidden();
    await expect(state(page)).toContainText("Cause known");
    await expect(seen(page.getByTestId("problem-cause"))).toContainText("The power supply overheats");
    await expect(button(page, "It is resolved")).toBeEnabled();

    // A corrective action: what, who, by when.
    await expect(actions(page)).toContainText("Nothing has been asked for yet.");
    await actions(page).getByRole("button", { name: "Add an action" }).click();
    const asking = panel(page, "Add a corrective action");
    await asking.getByRole("button", { name: "Add the action" }).click();
    await expect(asking.getByText("Say what is to be done.", { exact: true })).toBeVisible();
    await expect(asking.getByText("Choose who does it.")).toBeVisible();
    await expect(asking.getByText("Say by when, as a day.")).toBeVisible();
    await asking.getByLabel("What is to be done?").fill(firstAction);
    await asking.getByRole("combobox", { name: /^Who does it/ }).selectOption({ label: watch.secondOfficer.displayName });
    await asking.getByLabel("By when?").fill(dayFromToday(-1));
    await asking.getByRole("button", { name: "Add the action" }).click();
    await expect(asking.getByText("That day has passed. Choose today or a later day.")).toBeVisible();
    await asking.getByLabel("By when?").fill(dayFromToday(14));
    await snap(page, "problem-action-form");
    await asking.getByRole("button", { name: "Add the action" }).click();
    await expect(asking).toBeHidden();
    await expect(actionRows(page)).toHaveCount(1);
    await expect(actionRows(page).first()).toContainText(firstAction);
    await expect(actionRows(page).first()).toContainText(`${watch.secondOfficer.displayName}, by `);
    await expect(actionRows(page).first()).toContainText("To do");

    // While something is still to do, the problem cannot be called resolved, and it says why.
    await expect(button(page, "It is resolved")).toBeDisabled();
    await expect(blocked(page)).toHaveText("1 action is still to do. Finish it or give it up before calling the problem resolved.");

    // A second one, for somebody who is not IT staff.
    await actions(page).getByRole("button", { name: "Add an action" }).click();
    await asking.getByLabel("What is to be done?").fill(secondAction);
    await asking.getByRole("combobox", { name: /^Who does it/ }).selectOption({ label: watch.reporter.displayName });
    await asking.getByLabel("By when?").fill(dayFromToday(30));
    await asking.getByRole("button", { name: "Add the action" }).click();
    await expect(asking).toBeHidden();
    await expect(actionRows(page)).toHaveCount(2);
    await expect(blocked(page)).toContainText("2 actions are still to do.");
    await snap(page, "problem-with-actions");

    // Reworded.
    await actions(page).getByRole("button", { name: `Change the action: ${firstAction}` }).click();
    const changing = panel(page, "Change the action");
    await expect(changing.getByLabel("What is to be done?")).toHaveValue(firstAction);
    await changing.getByLabel("What is to be done?").fill(changedAction);
    await changing.getByRole("button", { name: "Save changes" }).click();
    await expect(changing).toBeHidden();
    await expect(actionRows(page).filter({ hasText: changedAction })).toHaveCount(1);

    // Done, with a word on what came of it.
    await actions(page).getByRole("button", { name: `Mark as done: ${changedAction}` }).click();
    const done = question(page, "Was this done?");
    await done.getByLabel("What came of it?").fill("The supplier fitted both parts.");
    await done.getByRole("button", { name: "Mark as done" }).click();
    await expect(done).toBeHidden();
    const finished = actionRows(page).filter({ hasText: changedAction });
    await expect(finished).toHaveAttribute("data-status", "DONE");
    await expect(finished).toContainText(`Done by ${watch.officer.displayName}`);
    await expect(finished).toContainText("The supplier fitted both parts.");
    await expect(finished.getByRole("button")).toHaveCount(0);
    await expect(blocked(page)).toContainText("1 action is still to do.");

    // Given up, which needs a reason.
    await actions(page).getByRole("button", { name: `Give up the action: ${secondAction}` }).click();
    const giving = question(page, "Give this action up?");
    await giving.getByLabel("Why is it given up?").fill("No cooler room is free. The fan will do.");
    await giving.getByRole("button", { name: "Give it up" }).click();
    await expect(giving).toBeHidden();
    await expect(actionRows(page).filter({ hasText: secondAction })).toHaveAttribute("data-status", "DROPPED");
    await expect(actionRows(page).filter({ hasText: secondAction })).toContainText("Given up");
    await expect(blocked(page)).toHaveCount(0);

    // Resolved: it asks what was done.
    await button(page, "It is resolved").click();
    const resolving = question(page, `${about.number} is resolved`);
    await resolving.getByLabel("What was done about it?").fill("A fan was fitted in the rack and the power supply replaced.");
    await resolving.getByRole("button", { name: "Record that it is resolved" }).click();
    await expect(resolving).toBeHidden();
    await expect(state(page)).toContainText("Resolved");
    await expect(seen(page.getByTestId("problem-resolution"))).toContainText("A fan was fitted in the rack");
    await expect(actions(page).getByRole("button", { name: "Add an action" })).toHaveCount(0);
    await expect(actions(page)).toContainText("A resolved problem has nothing left to do.");
    await snap(page, "problem-resolved");

    await seen(page.getByRole("button", { name: "Close", exact: true })).click();
    const closing = question(page, `Close ${about.number}?`);
    await closing.getByRole("button", { name: "Close the problem" }).click();
    await expect(closing).toBeHidden();
    await expect(state(page)).toContainText("Closed");
    await expect(seen(page.getByText("This problem is closed. It stays on record as it is."))).toBeVisible();
    await expect(progress(page).locator('li[aria-current="step"]')).toContainText("Closed");
    await expect(button(page, "More actions")).toHaveCount(0);
    await expect(itsCases(page).getByRole("button")).toHaveCount(0);

    const lines = await timeline(page).locator("li").allInnerTexts();
    expect(lines[0]).toContain("wrote the problem down");
    expect(lines.join("\n")).toContain("asked for an action");
    expect(lines.join("\n")).toContain("recorded an action as done");
    expect(lines.join("\n")).toContain("gave an action up");
    expect(lines[lines.length - 1]).toContain("closed the problem");
    await snap(page, "problem-closed");

    // The switch tells the same in its own story, and leads back here.
    await page.goto(`${base}/assets/${watch.switch.id}`);
    await expect(heading(page, watch.switch.description)).toBeVisible();
    const line = seen(page.getByTestId("asset-story")).locator('li[data-kind="PROBLEM"]');
    await expect(line.first()).toBeVisible();
    await line.getByRole("link", { name: new RegExp(about.number) }).first().click();
    await expect(heading(page, switchTitle)).toBeVisible();
  });

  test("a known issue says what to do meanwhile, and shows behind its incidents and cases", async ({ page, browser }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, watch.officer.email);
    await page.goto(`${base}/problems`);
    await button(page, "Write down a problem").first().click();
    const form = panel(page, "Write down a problem");
    await form.getByRole("button", { name: "Write it down" }).click();
    await expect(form.getByText("Say in a few words what keeps happening.")).toBeVisible();
    await expect(form.getByText("Choose the kind of problem.")).toBeVisible();
    await form.getByLabel("What keeps happening?").fill(generatorTitle);
    await form.getByRole("combobox", { name: /^What kind of problem/ }).selectOption({ label: "Power" });
    // A known issue is only useful when it says what to do.
    await form.getByRole("checkbox", { name: /This is a known issue/ }).check();
    await form.getByRole("button", { name: "Write it down" }).click();
    await expect(form.getByText("A known issue has to say what to do meanwhile. Fill this in, or take the tick off.")).toBeVisible();
    await snap(page, "problem-form-errors");
    await form.getByLabel(/^What to do meanwhile/).fill(meanwhile);
    await form.getByRole("button", { name: "Write it down" }).click();
    await expect(form).toBeHidden();

    await expect(heading(page, generatorTitle)).toBeVisible();
    await expect(state(page)).toContainText("Known issue");
    await expect(seen(page.getByTestId("problem-workaround"))).toContainText(meanwhile);
    Object.assign(known, await find(page, "does not take over"));

    // The incidents it is behind.
    for (const cut of watch.powerCuts.slice(0, 2)) {
      await itsIncidents(page).getByRole("button", { name: "Add an incident" }).click();
      const picker = page.getByRole("dialog", { name: `Which incident is ${known.number} behind?` });
      await picker.getByLabel("Find an incident").fill(cut.incidentNumber);
      await picker.getByRole("button", { name: new RegExp(cut.incidentNumber) }).click();
      await expect(picker).toBeHidden();
      await expect(itsIncidents(page)).toContainText(cut.incidentNumber);
    }
    await expect(itsIncidents(page).getByTestId("incident-ref")).toHaveCount(2);

    // And a case.
    await itsCases(page).getByRole("button", { name: "Add a case" }).click();
    const casePicker = page.getByRole("dialog", { name: `Which case is ${known.number} behind?` });
    await casePicker.getByLabel("Find a case").fill("records room");
    await casePicker.getByRole("button", { name: new RegExp(watch.networkCase.caseNumber) }).click();
    await expect(casePicker).toBeHidden();
    await expect(itsCases(page)).toContainText(watch.networkCase.caseNumber);
    await snap(page, "problem-known-issue");

    // One incident was linked by mistake.
    const wrong = watch.powerCuts[1];
    await itsIncidents(page).getByRole("button", { name: `Take off ${wrong.incidentNumber}` }).click();
    const taking = question(page, `Take ${wrong.incidentNumber} off ${known.number}?`);
    await taking.getByRole("button", { name: "Take it off" }).click();
    await expect(taking).toBeHidden();
    await expect(itsIncidents(page).getByTestId("incident-ref")).toHaveCount(1);
    await expect(timeline(page)).toContainText(`${watch.officer.displayName} took an incident off`);

    // An action, so that the list across all problems has something to show.
    await actions(page).getByRole("button", { name: "Add an action" }).click();
    const asking = panel(page, "Add a corrective action");
    await asking.getByLabel("What is to be done?").fill("Have the generator serviced");
    await asking.getByRole("combobox", { name: /^Who does it/ }).selectOption({ label: watch.admin.displayName });
    await asking.getByLabel("By when?").fill(dayFromToday(7));
    await asking.getByRole("button", { name: "Add the action" }).click();
    await expect(asking).toBeHidden();

    // From the incident, the problem behind it is one click away.
    await itsIncidents(page).getByRole("link", { name: watch.powerCuts[0].title }).click();
    await expect(heading(page, watch.powerCuts[0].title)).toBeVisible();
    await expect(behind(page)).toContainText(known.number);
    await expect(behind(page)).toContainText(generatorTitle);
    await expect(behind(page)).toContainText(meanwhile);
    await snap(page, "incident-problems-behind");
    await behind(page).getByRole("link", { name: generatorTitle }).click();
    await expect(heading(page, generatorTitle)).toBeVisible();

    // The same on the case, for IT staff.
    await page.goto(`${base}/cases/${watch.networkCase.id}`);
    await expect(heading(page, watch.networkCase.title)).toBeVisible();
    await expect(behind(page)).toContainText(known.number);
    // Whoever reported the case is not shown what IT staff suspect.
    const context = await browser.newContext();
    const theirs = await context.newPage();
    try {
      await signInFromStart(theirs, watch.reporter.email);
      await theirs.goto(`${base}/cases/${watch.networkCase.id}`);
      await expect(heading(theirs, watch.networkCase.title)).toBeVisible();
      await expect(seen(theirs.getByRole("heading", { name: "History" }))).toBeVisible();
      await expect(behind(theirs)).toHaveCount(0);
      await expect(theirs.getByText(known.number)).toHaveCount(0);
    } finally {
      await context.close();
    }

    // The lists.
    await page.goto(`${base}/problems`);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText(generatorTitle);
    await expect(rows(page).first()).toContainText("1 incident");
    await expect(rows(page).first()).toContainText("1 case");
    await expect(rows(page).first()).toContainText("1 action to do");
    await expect(seen(page.getByTestId("shortcut-actions"))).toContainText("1 open");
    await expect(seen(page.getByTestId("shortcut-repeats"))).not.toContainText("without a problem yet");
    await snap(page, "problems-list");

    await view(page, "Known issues").click();
    await expect(page).toHaveURL(/view=known/);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText(`Meanwhile: ${meanwhile}`);
    await snap(page, "problems-known-issues");
    await view(page, "Finished").click();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText(switchTitle);
    await expect(rows(page).first()).toContainText("Closed");
    await view(page, "All").click();
    await expect(rows(page)).toHaveCount(2);
    await seen(page.getByRole("searchbox", { name: "Find a problem" })).fill(about.number);
    await expect(rows(page)).toHaveCount(1);
    await seen(page.getByRole("searchbox", { name: "Find a problem" })).fill("nothing is called this");
    await expect(seen(page.getByText("No problem matches"))).toBeVisible();

    // Everything still to do, across all problems, leading to the action itself.
    await page.goto(`${base}/problems/actions`);
    await expect(heading(page, "Actions still to do")).toBeVisible();
    const open = seen(page.getByTestId("open-action"));
    await expect(open).toHaveCount(1);
    await expect(open.first()).toContainText("Have the generator serviced");
    await expect(open.first()).toContainText(`${watch.admin.displayName}, by `);
    await expect(open.first()).toContainText(`For ${known.number}: ${generatorTitle}`);
    await snap(page, "problem-open-actions");
    await open.first().click();
    await expect(heading(page, generatorTitle)).toBeVisible();
    await expect(page).toHaveURL(new RegExp(`${base}/problems/${known.id}#part-[0-9a-f-]{36}$`));
  });

  test("a wrong cause is taken back, somebody else takes over, and a mistake is withdrawn", async ({ page }) => {
    await signInFromStart(page, watch.officer.email);
    const title = `Email attachments fail now and then (${seed.tag})`;
    const made = await callApi<{ id: string; problemNumber: string }>(page, "POST", `${api}/problems`, {
      title,
      description: "Large attachments bounce on some days.",
      category: "EMAIL",
    });
    await callApi(page, "POST", `${api}/problems/${made.id}/status`, {
      status: "IDENTIFIED",
      rootCause: "The mailbox quota is too small.",
    });
    const number = made.problemNumber;

    await page.goto(`${base}/problems/${made.id}`);
    await expect(heading(page, title)).toBeVisible();
    await expect(seen(page.getByText("Large attachments bounce on some days."))).toBeVisible();
    await expect(seen(page.getByTestId("problem-cause"))).toContainText("The mailbox quota is too small.");

    // Going back is under "More actions", and asks what happened.
    await more(page, "That was not the cause");
    const back = question(page, `That was not the cause of ${number}?`);
    await back.getByLabel("What happened?").fill("The quota was raised and it still happens.");
    await back.getByRole("button", { name: "Go back" }).click();
    await expect(back).toBeHidden();
    await expect(state(page)).toContainText("Looking for the cause");
    await expect(seen(page.getByTestId("problem-cause"))).toHaveCount(0);
    await expect(timeline(page)).toContainText(`${watch.officer.displayName} recorded that this was not the cause`);
    await expect(timeline(page)).toContainText("The quota was raised and it still happens.");

    await facts(page).getByRole("button", { name: "Give to someone else" }).click();
    const giving = page.getByRole("dialog", { name: `Who is responsible for ${number}?` });
    await giving.getByRole("combobox", { name: /^Person/ }).selectOption({ label: watch.secondOfficer.displayName });
    await giving.getByRole("button", { name: "Make responsible" }).click();
    await expect(giving).toBeHidden();
    await expect(facts(page)).toContainText(watch.secondOfficer.displayName);

    await more(page, "Correct the details");
    const correcting = panel(page, `Correct ${number}`);
    await correcting.getByLabel("What keeps happening?").fill(`${title}, corrected`);
    await correcting.getByRole("button", { name: "Save changes" }).click();
    await expect(correcting).toBeHidden();
    await expect(heading(page, `${title}, corrected`)).toBeVisible();

    await more(page, "Withdraw, it was entered by mistake");
    const withdrawing = question(page, `Withdraw ${number}?`);
    await withdrawing.getByLabel("Why is it being withdrawn?").fill("It is the same as an older problem.");
    await withdrawing.getByRole("button", { name: "Withdraw the problem" }).click();
    await expect(withdrawing).toBeHidden();
    await expect(state(page)).toContainText("Withdrawn");
    await expect(seen(page.getByText("This problem was withdrawn"))).toBeVisible();
    await expect(seen(page.getByRole("status").getByText("It is the same as an older problem."))).toBeVisible();
    await expect(progress(page)).toHaveCount(0);
    await snap(page, "problem-withdrawn");
  });

  test("problems are for IT staff only", async ({ page }) => {
    await signInFromStart(page, watch.reporter.email);
    expect(await menuLabels(page)).not.toContain("Problems");

    for (const path of ["/problems", "/problems/repeats", "/problems/actions", `/problems/${about.id}`]) {
      await page.goto(`${base}${path}`);
      await expect(page.getByRole("heading", { name: "We could not find that page" }), path).toBeVisible();
    }
    await expect(page.getByText(switchTitle)).toHaveCount(0);

    for (const path of ["", "/known-issues", "/candidates", "/open-actions", `/${about.id}`, `/${about.id}/actions`, `/${about.id}/timeline`]) {
      const answer = await page.request.get(`/api/v1${api}/problems${path}`);
      expect(answer.status(), `/problems${path}`).toBe(403);
    }
  });

  test("somebody from another institution learns nothing about its problems", async ({ page }) => {
    await signInFromStart(page, seed.officer.email);
    await page.goto(`${base}/problems/${about.id}`);
    await expect(page.getByRole("heading", { name: "This institution cannot be opened" })).toBeVisible();

    for (const path of ["", "/candidates", "/open-actions", `/${about.id}`]) {
      const answer = await page.request.get(`/api/v1${api}/problems${path}`);
      expect([403, 404], `/problems${path} answered ${answer.status()}`).toContain(answer.status());
      expect(await answer.text()).not.toContain("Matara");
    }
    // Nor does a problem of this institution open under their own, where they are IT staff.
    const own = await page.request.get(`/api/v1/institutions/${seed.institution.id}/problems/${about.id}`);
    expect(own.status()).toBe(404);
  });
});
