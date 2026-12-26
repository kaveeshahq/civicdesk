import { expect, test, type Locator, type Page } from "@playwright/test";

import { callApi, menuLabels, panel, question, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();
const watch = seed.watch;
const base = `/i/${watch.institution.id}`;
const api = `/institutions/${watch.institution.id}`;

/** Pages that were left stay alive, hidden: "on the page" means on the part that can be seen. */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name }));
const rows = (page: Page) => seen(page.getByTestId("incident-row"));
const state = (page: Page) => seen(page.getByTestId("incident-state"));
const standing = (page: Page) => seen(page.getByTestId("incident-standing"));
const facts = (page: Page) => seen(page.getByTestId("incident-facts"));
const timeline = (page: Page) => seen(page.getByTestId("timeline"));
const itsCases = (page: Page) => seen(page.getByTestId("incident-cases"));
const onCase = (page: Page) => seen(page.getByTestId("case-incident"));
const notice = (page: Page) => seen(page.getByTestId("disruption-notice"));
const disruptions = (page: Page) => seen(page.getByTestId("disruption"));
const view = (page: Page, name: string) => seen(page.getByRole("group", { name: "Show" })).getByRole("button", { name, exact: true });
const number = (page: Page, key: string) => seen(page.getByTestId(`number-${key}`));
const menu = (page: Page, name: string) =>
  page.getByRole("navigation", { name: "Main menu" }).first().getByRole("link", { name, exact: true });

async function more(page: Page, action: string) {
  await button(page, "More actions").click();
  await page.getByRole("menuitem", { name: action, exact: true }).click();
}

const title = `No network at the Matara office (${seed.tag})`;
const second = `Email is slow for everyone (${seed.tag})`;
const workaround = "Use the mobile hotspot in the front office until the line is repaired.";

/** The incident the tests follow from the first report to the end. */
const outage = { id: "", number: "" };
const mistake = { id: "", number: "" };

interface Found {
  content: { id: string; incidentNumber: string }[];
}

test.describe.configure({ mode: "serial" });

test.describe("incidents and the service status", () => {
  test("when nothing is disrupted, everyone is told so calmly", async ({ page }) => {
    await signInFromStart(page, watch.reporter.email);
    await expect(button(page, "Report a problem")).toBeVisible();
    await expect(notice(page)).toHaveCount(0);
    expect(await menuLabels(page)).toEqual(["Home", "My cases", "My equipment", "Service status"]);

    await menu(page, "Service status").click();
    await expect(page).toHaveURL(new RegExp(`${base}/incidents$`));
    await expect(heading(page, "Service status")).toBeVisible();
    await expect(seen(page.getByTestId("all-well"))).toContainText("No known disruptions");
    await expect(disruptions(page)).toHaveCount(0);
    await expect(menu(page, "Service status")).toHaveAttribute("aria-current", "page");
    await snap(page, "service-status-all-well");
  });

  test("IT staff write an incident down in a few words", async ({ page }) => {
    await signInFromStart(page, watch.officer.email);
    await expect(page.getByRole("heading", { name: "Disruptions right now" })).toBeVisible();
    await expect(number(page, "incidents-current")).toHaveText("0");
    await expect(number(page, "incidents-major")).toHaveText("0");

    await menu(page, "Incidents").click();
    await expect(heading(page, "Incidents")).toBeVisible();
    await expect(view(page, "Going on now")).toHaveAttribute("aria-pressed", "true");
    await expect(seen(page.getByText("Nothing is disrupted right now"))).toBeVisible();
    await snap(page, "incidents-empty");

    await button(page, "Write down an incident").first().click();
    const form = panel(page, "Write down an incident");
    await form.getByRole("button", { name: "Write it down" }).click();
    await expect(form.getByText("Say in a few words what is wrong.")).toBeVisible();
    await expect(form.getByText("Choose the kind of disruption.")).toBeVisible();
    await expect(form.getByText("Choose how bad it is.")).toBeVisible();
    await snap(page, "incident-form-errors");

    await form.getByLabel("What is wrong?").fill(title);
    await form.getByRole("combobox", { name: /^What kind of disruption/ }).selectOption({ label: "Network" });
    await form.getByRole("radio", { name: /^High/ }).check();
    await form.getByTestId("incident-places").getByRole("checkbox", { name: watch.branch.name }).check();
    await form.getByRole("checkbox", { name: /This is a major incident/ }).check();
    await snap(page, "incident-form");
    await form.getByRole("button", { name: "Write it down" }).click();
    await expect(form).toBeHidden();

    // Straight to the page of the new incident, which says how things stand.
    await expect(heading(page, title)).toBeVisible();
    await expect(page).toHaveURL(new RegExp(`${base}/incidents/[0-9a-f-]{36}$`));
    await expect(state(page)).toContainText("New");
    await expect(state(page)).toContainText("High");
    await expect(state(page)).toContainText("Major incident");
    await expect(standing(page)).toContainText(/Down for (less than a minute|\d+ min)/);
    await expect(facts(page)).toContainText(watch.branch.name);
    await expect(facts(page)).toContainText(watch.officer.displayName);
    await expect(timeline(page)).toContainText(`${watch.officer.displayName} wrote the incident down`);
    await snap(page, "incident-new");

    const found = await callApi<Found>(page, "GET", `${api}/incidents?q=${encodeURIComponent("Matara office")}`);
    expect(found.content).toHaveLength(1);
    outage.id = found.content[0].id;
    outage.number = found.content[0].incidentNumber;
    expect(outage.number).toMatch(/^INC-\d{4}-\d{4}$/);
    expect(page.url()).toContain(outage.id);

    // The list and the home page know about it.
    await seen(page.getByRole("link", { name: "Incidents", exact: true })).first().click();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText(title);
    await expect(rows(page).first()).toContainText(outage.number);
    await expect(rows(page).first()).toContainText("Major");
    await snap(page, "incidents-list");

    await page.goto(base);
    await expect(number(page, "incidents-current")).toHaveText("1");
    await expect(number(page, "incidents-major")).toHaveText("1");
    await snap(page, "home-officer-incidents");
    await seen(page.getByRole("link", { name: /Major incidents/ })).click();
    await expect(page).toHaveURL(new RegExp(`${base}/incidents\\?major=yes$`));
    await expect(rows(page)).toHaveCount(1);
  });

  test("everyone sees the disruption, so nobody has to report it again", async ({ page }) => {
    await signInFromStart(page, watch.reporter.email);
    await expect(seen(page.getByText("IT staff already know about a disruption"))).toBeVisible();
    await expect(notice(page)).toContainText(title);
    await expect(notice(page)).toContainText("You do not need to report it again.");
    await expect(notice(page)).toContainText(watch.branch.name);
    await snap(page, "home-staff-disruption");

    // The form for reporting says so once more, before anything is typed.
    await button(page, "Report a problem").click();
    const reporting = panel(page, "Report a case");
    await expect(reporting.getByTestId("disruption-notice")).toContainText(title);
    await expect(reporting.getByText("If this is what you were about to report, there is no need.")).toBeVisible();
    await snap(page, "case-form-disruption");
    await reporting.getByRole("button", { name: "Cancel", exact: true }).click();
    await expect(reporting).toBeHidden();

    await notice(page).getByRole("link", { name: "See service status" }).click();
    await expect(heading(page, "Service status")).toBeVisible();
    await expect(disruptions(page)).toHaveCount(1);
    await expect(disruptions(page).first()).toContainText(title);
    await expect(disruptions(page).first()).toContainText("Major");
    await expect(disruptions(page).first()).toContainText("IT staff know about it");
    await expect(disruptions(page).first()).toContainText(watch.branch.name);
    await expect(seen(page.getByTestId("all-well"))).toHaveCount(0);
    // What only IT staff should read is not here, and the incident cannot be opened.
    await expect(disruptions(page).first().getByRole("link")).toHaveCount(0);
    await snap(page, "service-status-disruption");
  });

  test("the incident is worked on step by step, and the people it touches are told", async ({ page, browser }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, watch.officer.email);
    await page.goto(`${base}/incidents/${outage.id}`);
    await expect(heading(page, title)).toBeVisible();

    // One button for the next step.
    await button(page, "Start looking into it").click();
    await expect(state(page)).toContainText("Being looked into");
    await expect(timeline(page)).toContainText(`${watch.officer.displayName} started looking into it`);
    await expect(button(page, "Start looking into it")).toHaveCount(0);

    // A progress update.
    const update = "The provider says a cable was cut on the main road. A team is on its way.";
    await seen(page.getByRole("textbox", { name: "Add an update" })).fill(update);
    await button(page, "Add update").click();
    await expect(timeline(page).locator('li[data-kind="update"]')).toContainText(update);
    await expect(seen(page.getByRole("textbox", { name: "Add an update" }))).toHaveValue("");

    // The case somebody reported about it becomes part of the incident.
    await expect(itsCases(page)).toContainText("No case is part of this incident yet.");
    await itsCases(page).getByRole("button", { name: "Add a case" }).click();
    const picker = page.getByRole("dialog", { name: `Which case is part of ${outage.number}?` });
    await picker.getByLabel("Find a case").fill("records room");
    await picker.getByRole("button", { name: new RegExp(watch.networkCase.caseNumber) }).click();
    await expect(picker).toBeHidden();
    await expect(itsCases(page)).toContainText(watch.networkCase.caseNumber);
    await expect(itsCases(page)).toContainText(watch.networkCase.title);
    await expect(timeline(page)).toContainText(`${watch.officer.displayName} made a case part of it`);

    // A workaround: it asks what people should do meanwhile.
    await button(page, "It works again with a workaround").click();
    const meanwhile = panel(page, `${outage.number} works again with a workaround`);
    await meanwhile.getByRole("button", { name: "Record the workaround" }).click();
    await expect(meanwhile.getByText("Say what the workaround is.", { exact: true })).toBeVisible();
    await meanwhile.getByLabel("What is the workaround?").fill(workaround);
    await snap(page, "incident-workaround-form");
    await meanwhile.getByRole("button", { name: "Record the workaround" }).click();
    await expect(meanwhile).toBeHidden();
    await expect(state(page)).toContainText("Working with a workaround");
    await expect(standing(page)).toContainText(/Working again with a workaround after (less than a minute|\d+ min)/);
    await expect(seen(page.getByTestId("incident-workaround"))).toContainText(workaround);
    await snap(page, "incident-workaround");

    // Whoever reported the case sees all of it, without being able to open the incident.
    const context = await browser.newContext();
    const theirs = await context.newPage();
    try {
      await signInFromStart(theirs, watch.reporter.email);
      await theirs.goto(`${base}/incidents`);
      await expect(disruptions(theirs).first()).toContainText("Working again for now");
      await theirs.goto(`${base}/cases/${watch.networkCase.id}`);
      await expect(heading(theirs, watch.networkCase.title)).toBeVisible();
      await expect(onCase(theirs)).toContainText("Part of an incident");
      await expect(onCase(theirs)).toContainText(title);
      await expect(onCase(theirs)).toContainText(outage.number);
      await expect(onCase(theirs)).toContainText("Working with a workaround");
      await expect(onCase(theirs).getByRole("link")).toHaveCount(0);
      await expect(onCase(theirs).getByRole("button")).toHaveCount(0);
      // The workaround reached the history of their case.
      await expect(seen(theirs.getByText(workaround))).toBeVisible();
      await snap(theirs, "case-part-of-incident-staff");
    } finally {
      await context.close();
    }

    // Put right: it asks what fixed it. The moment is known from the workaround.
    await button(page, "It is put right").click();
    const fixing = panel(page, `${outage.number} is put right`);
    await expect(fixing.getByText(/It has worked again since .*, when the workaround was recorded\./)).toBeVisible();
    await fixing.getByRole("button", { name: "Record that it is put right" }).click();
    await expect(fixing.getByText("Say what put it right.", { exact: true })).toBeVisible();
    await fixing.getByLabel("What put it right?").fill("The provider spliced the cable.");
    await fixing.getByRole("button", { name: "Record that it is put right" }).click();
    await expect(fixing).toBeHidden();
    await expect(state(page)).toContainText("Put right");
    await expect(standing(page)).toContainText(/Worked again after (less than a minute|\d+ min)/);
    await expect(seen(page.getByTestId("incident-resolution"))).toContainText("The provider spliced the cable.");
    await snap(page, "incident-put-right");

    // It is over: gone from "Going on now", found under "Over".
    await page.goto(`${base}/incidents`);
    await expect(seen(page.getByText("Nothing is disrupted right now"))).toBeVisible();
    await view(page, "Over").click();
    await expect(page).toHaveURL(/view=over/);
    await expect(rows(page).filter({ hasText: title })).toHaveCount(1);
    await rows(page).filter({ hasText: title }).click();
    await expect(heading(page, title)).toBeVisible();

    // It broke again: that is a step back, and it asks why.
    await more(page, "It broke again");
    const again = question(page, `${outage.number} broke again?`);
    await again.getByLabel("What happened?").fill("The splice did not hold in the rain.");
    await again.getByRole("button", { name: "It broke again" }).click();
    await expect(again).toBeHidden();
    await expect(state(page)).toContainText("Being looked into");
    await expect(standing(page)).toContainText(/^Down for /);
    await expect(timeline(page)).toContainText(`${watch.officer.displayName} recorded that it broke again`);
    await expect(timeline(page)).toContainText("The splice did not hold in the rain.");

    // Put right for good, saying since when, and closed.
    await button(page, "It is put right").click();
    await expect(fixing.getByLabel("Since when does it work again?")).toBeVisible();
    await fixing.getByLabel("What put it right?").fill("The provider replaced the whole section of cable.");
    await fixing.getByRole("button", { name: "Record that it is put right" }).click();
    await expect(fixing).toBeHidden();
    await expect(state(page)).toContainText("Put right");

    await seen(page.getByRole("button", { name: "Close", exact: true })).click();
    const closing = question(page, `Close ${outage.number}?`);
    await closing.getByRole("button", { name: "Close the incident" }).click();
    await expect(closing).toBeHidden();
    await expect(state(page)).toContainText("Closed");
    await expect(seen(page.getByText("This incident is closed. It stays on record as it is."))).toBeVisible();
    await expect(itsCases(page).getByRole("button", { name: "Add a case" })).toHaveCount(0);
    await expect(seen(page.getByRole("textbox", { name: "Add an update" }))).toHaveCount(0);
    await expect(button(page, "More actions")).toHaveCount(0);
    await snap(page, "incident-closed");

    // The whole story stays readable, oldest first.
    const lines = await timeline(page).locator("li").allInnerTexts();
    expect(lines[0]).toContain("wrote the incident down");
    expect(lines[lines.length - 1]).toContain("closed the incident");
  });

  test("a case page says which incident it is part of, and IT staff change that there", async ({ page }) => {
    await signInFromStart(page, watch.officer.email);
    const made = await callApi<{ id: string; incidentNumber: string }>(page, "POST", `${api}/incidents`, {
      title: second,
      description: "Sending takes minutes, and attachments fail.",
      category: "EMAIL",
      severity: "LOW",
    });
    mistake.id = made.id;
    mistake.number = made.incidentNumber;

    const reported = watch.switchCases[0];
    await page.goto(`${base}/cases/${reported.id}`);
    await expect(heading(page, reported.title)).toBeVisible();
    await expect(onCase(page)).toContainText("When this case is about a disruption that is already written down, say so here.");
    await onCase(page).getByRole("button", { name: "Make it part of an incident" }).click();
    const picker = page.getByRole("dialog", { name: `Which incident is ${reported.caseNumber} part of?` });
    await picker.getByLabel("Find an incident").fill(seed.tag);
    // A closed incident takes no more cases, and says so instead of failing afterwards.
    const closed = picker.getByRole("listitem").filter({ hasText: outage.number });
    await expect(closed).toContainText("Finished");
    await expect(closed.getByRole("button")).toHaveCount(0);
    await snap(page, "incident-picker");
    await picker.getByRole("button", { name: new RegExp(mistake.number) }).click();
    await expect(picker).toBeHidden();
    await expect(onCase(page)).toContainText(second);
    await expect(onCase(page)).toContainText(mistake.number);
    await expect(seen(page.getByTestId("case-incident-standing"))).toContainText(/^Down for /);
    await snap(page, "case-part-of-incident");

    // The incident is one click away, and lists the case.
    await onCase(page).getByRole("link", { name: second }).click();
    await expect(heading(page, second)).toBeVisible();
    await expect(itsCases(page)).toContainText(reported.caseNumber);

    // Taken off again, from the incident this time.
    await itsCases(page).getByRole("button", { name: `Take off ${reported.caseNumber}` }).click();
    const taking = question(page, `Take ${reported.caseNumber} off ${mistake.number}?`);
    await taking.getByRole("button", { name: "Take it off" }).click();
    await expect(taking).toBeHidden();
    await expect(itsCases(page)).toContainText("No case is part of this incident yet.");
  });

  test("who is responsible, corrections, and an entry made by mistake", async ({ page }) => {
    await signInFromStart(page, watch.officer.email);
    await page.goto(`${base}/incidents/${mistake.id}`);
    await expect(heading(page, second)).toBeVisible();
    // Without a place it says so, instead of leaving a gap.
    await expect(facts(page)).toContainText("Not tied to one place");
    // The longer description is for IT staff.
    await expect(seen(page.getByText("Sending takes minutes, and attachments fail."))).toBeVisible();

    await facts(page).getByRole("button", { name: "Give to someone else" }).click();
    const giving = page.getByRole("dialog", { name: `Who is responsible for ${mistake.number}?` });
    await giving.getByRole("combobox", { name: /^Person/ }).selectOption({ label: watch.secondOfficer.displayName });
    await giving.getByRole("button", { name: "Make responsible" }).click();
    await expect(giving).toBeHidden();
    await expect(facts(page)).toContainText(watch.secondOfficer.displayName);
    await expect(timeline(page)).toContainText(`${watch.officer.displayName} changed who is responsible`);

    await more(page, "Correct the details");
    const correcting = panel(page, `Correct ${mistake.number}`);
    await expect(correcting.getByLabel("What is wrong?")).toHaveValue(second);
    await correcting.getByLabel("What is wrong?").fill(`${second}, sending fails`);
    await correcting.getByRole("radio", { name: /^Medium/ }).check();
    await correcting.getByTestId("incident-places").getByRole("checkbox", { name: watch.headOffice.name }).check();
    await correcting.getByRole("button", { name: "Save changes" }).click();
    await expect(correcting).toBeHidden();
    await expect(heading(page, `${second}, sending fails`)).toBeVisible();
    await expect(state(page)).toContainText("Medium");
    await expect(facts(page)).toContainText(watch.headOffice.name);

    await more(page, "Withdraw, it was entered by mistake");
    const withdrawing = question(page, `Withdraw ${mistake.number}?`);
    await withdrawing.getByLabel("Why is it being withdrawn?").fill("It was one person's mailbox, not a disruption.");
    await withdrawing.getByRole("button", { name: "Withdraw the incident" }).click();
    await expect(withdrawing).toBeHidden();
    await expect(state(page)).toContainText("Withdrawn");
    await expect(seen(page.getByText("This incident was withdrawn"))).toBeVisible();
    await expect(seen(page.getByRole("status").getByText("It was one person's mailbox, not a disruption."))).toBeVisible();
    await expect(standing(page)).toHaveCount(0);
    await snap(page, "incident-withdrawn");
  });

  test("the list finds incidents by word, kind and place", async ({ page }) => {
    await signInFromStart(page, watch.officer.email);
    await page.goto(`${base}/incidents?view=all`);
    // Two from these tests and the three power failures the institution had before.
    await expect(rows(page)).toHaveCount(5);

    await seen(page.getByRole("searchbox", { name: "Find an incident" })).fill(outage.number);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText(title);
    await seen(page.getByRole("searchbox", { name: "Find an incident" })).fill("nothing is called this");
    await expect(seen(page.getByText("No incident matches"))).toBeVisible();
    await seen(page.getByRole("searchbox", { name: "Find an incident" })).fill("");
    await expect(rows(page)).toHaveCount(5);

    await button(page, "More filters").click();
    await seen(page.getByRole("combobox", { name: "Kind" })).selectOption({ label: "Power" });
    await expect(page).toHaveURL(/category=POWER/);
    await expect(rows(page)).toHaveCount(3);
    await seen(page.getByRole("combobox", { name: "Kind" })).selectOption({ label: "Any kind" });
    await seen(page.getByRole("combobox", { name: "Place" })).selectOption({ label: watch.headOffice.name });
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText("sending fails");
    await seen(page.getByRole("combobox", { name: "Place" })).selectOption({ label: "Any place" });
    await seen(page.getByRole("combobox", { name: "How bad" })).selectOption({ label: "High" });
    await expect(rows(page)).toHaveCount(4);
    await snap(page, "incidents-list-filters");
  });

  test("staff see the service status and nothing more", async ({ page }) => {
    await signInFromStart(page, watch.reporter.email);
    await page.goto(`${base}/incidents/${outage.id}`);
    await expect(page.getByRole("heading", { name: "We could not find that page" })).toBeVisible();
    await expect(seen(page.getByText(title))).toHaveCount(0);

    await page.goto(`${base}/incidents?view=all`);
    await expect(heading(page, "Service status")).toBeVisible();
    await expect(rows(page)).toHaveCount(0);
    await expect(seen(page.getByTestId("all-well"))).toBeVisible();

    // The backend says the same, whatever the screens show.
    expect((await page.request.get(`/api/v1${api}/incidents`)).status()).toBe(403);
    expect((await page.request.get(`/api/v1${api}/incidents/${outage.id}`)).status()).toBe(403);
    expect((await page.request.get(`/api/v1${api}/incidents/${outage.id}/timeline`)).status()).toBe(403);
    expect((await page.request.get(`/api/v1${api}/incidents/current`)).status()).toBe(200);
  });

  test("somebody from another institution learns nothing about it", async ({ page }) => {
    await signInFromStart(page, seed.officer.email);
    await page.goto(`${base}/incidents/${outage.id}`);
    await expect(page.getByRole("heading", { name: "This institution cannot be opened" })).toBeVisible();
    await expect(page.getByText(title)).toHaveCount(0);

    for (const path of ["/incidents", "/incidents/current", `/incidents/${outage.id}`, `/cases/${watch.networkCase.id}/incident`]) {
      const answer = await page.request.get(`/api/v1${api}${path}`);
      expect([403, 404], `${path} answered ${answer.status()}`).toContain(answer.status());
      expect(await answer.text()).not.toContain("Matara");
    }
    // Nor does an incident of this institution open under their own.
    const own = await page.request.get(`/api/v1/institutions/${seed.institution.id}/incidents/${outage.id}`);
    expect(own.status()).toBe(404);
  });
});
