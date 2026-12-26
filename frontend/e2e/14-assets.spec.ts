import { expect, test, type Locator, type Page } from "@playwright/test";

import { callApi, panel, question, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();
const store = seed.store;
const base = `/i/${store.institution.id}`;
const api = `/institutions/${store.institution.id}`;

/** Pages that were left stay alive, hidden: "on the page" means on the part that can be seen. */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name }));
const assetRows = (page: Page) => seen(page.getByTestId("asset-row"));
const heldRows = (page: Page) => seen(page.getByTestId("held-asset"));
const where = (page: Page) => seen(page.getByTestId("whereabouts"));
const state = (page: Page) => seen(page.getByTestId("asset-state"));
const work = (page: Page) => seen(page.getByTestId("asset-work"));
const story = (page: Page) => seen(page.getByTestId("asset-story"));
const view = (page: Page, name: string) => seen(page.getByRole("group", { name: "Show" })).getByRole("button", { name, exact: true });
const number = (page: Page, key: string) => seen(page.getByTestId(`number-${key}`));

const todayIso = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Colombo" }).format(new Date());

async function more(page: Page, action: string) {
  await button(page, "More actions").click();
  await page.getByRole("menuitem", { name: action, exact: true }).click();
}

test.describe.configure({ mode: "serial" });

test.describe("the asset register", () => {
  test("the home page counts the register, and each number leads to its list", async ({ page }) => {
    await signInFromStart(page, store.officer.email);
    await page.goto(base);

    await expect(page.getByRole("heading", { name: "The asset register right now" })).toBeVisible();
    await expect(number(page, "assets-in-register")).toHaveText("4");
    await expect(number(page, "assets-under-repair")).toHaveText("1");
    await expect(number(page, "assets-warranty-soon")).toHaveText("1");
    await snap(page, "home-officer-assets");

    await seen(page.getByRole("link", { name: /Under repair/ })).click();
    await expect(page).toHaveURL(/\/assets\?view=underRepair$/);
    await expect(assetRows(page)).toHaveCount(1);
    await expect(assetRows(page).first()).toContainText(store.ups.description);
    await expect(view(page, "Under repair")).toHaveAttribute("aria-pressed", "true");

    await page.goto(base);
    await seen(page.getByRole("link", { name: /Warranty ending soon/ })).click();
    await expect(page).toHaveURL(/\/assets\?warranty=UNDER_WARRANTY&sort=warranty$/);
    // The one whose warranty ends first comes first, and says so.
    await expect(assetRows(page)).toHaveCount(2);
    await expect(assetRows(page).first()).toContainText(store.ups.description);
    await expect(assetRows(page).first()).toContainText("Warranty ends soon");
    await expect(assetRows(page).nth(1)).toContainText(store.printer.description);
  });

  test("the register opens on what the institution has now, and finds the rest", async ({ page }) => {
    await signInFromStart(page, store.officer.email);
    await page.goto(`${base}/assets`);
    await expect(heading(page, "Asset register")).toBeVisible();

    // What was disposed of, and the entry made by mistake, are not in the way.
    await expect(assetRows(page)).toHaveCount(4);
    await expect(seen(page.getByText(store.disposed.description))).toHaveCount(0);
    await expect(seen(page.getByText(store.withdrawn.description))).toHaveCount(0);

    // Each row says what it is, who holds it and where it is.
    const printer = assetRows(page).filter({ hasText: store.printer.description });
    await expect(printer).toContainText(store.printer.assetNumber);
    await expect(printer).toContainText(store.clerk.displayName);
    await expect(printer).toContainText(store.headOffice.name);
    await expect(printer).toContainText("In use");
    await expect(assetRows(page).filter({ hasText: store.scanner.description })).toContainText(store.accounts.name);
    await expect(assetRows(page).filter({ hasText: store.monitor.description })).toContainText("Nobody holds it");
    await snap(page, "assets-list");

    await view(page, "Nobody holds it").click();
    await expect(page).toHaveURL(/view=unassigned/);
    await expect(assetRows(page)).toHaveCount(2);
    await expect(seen(page.getByText(store.printer.description))).toHaveCount(0);

    await view(page, "All").click();
    await expect(assetRows(page)).toHaveCount(6);
    await expect(assetRows(page).filter({ hasText: store.disposed.description })).toContainText("Disposed of");
    await expect(assetRows(page).filter({ hasText: store.withdrawn.description })).toContainText("Withdrawn");

    // Searching looks at the numbers too.
    await seen(page.getByRole("searchbox", { name: "Find equipment" })).fill(store.monitor.inventoryNumber);
    await expect(assetRows(page)).toHaveCount(1);
    await expect(assetRows(page).first()).toContainText(store.monitor.description);
    await seen(page.getByRole("searchbox", { name: "Find equipment" })).fill("nothing is called this");
    await expect(seen(page.getByText("No equipment matches"))).toBeVisible();
    await seen(page.getByRole("searchbox", { name: "Find equipment" })).fill("");

    await view(page, "In the register").click();
    await button(page, "More filters").click();
    await seen(page.getByRole("combobox", { name: "Category" })).selectOption({ label: "Printer" });
    await expect(assetRows(page)).toHaveCount(1);
    await expect(page).toHaveURL(/category=PRINTER/);
    await seen(page.getByRole("combobox", { name: "Category" })).selectOption({ label: "Any category" });
    await seen(page.getByRole("combobox", { name: "Department" })).selectOption({ label: store.accounts.name });
    await expect(assetRows(page)).toHaveCount(2);

    // A row leads to the page of the asset.
    await assetRows(page).filter({ hasText: store.scanner.description }).click();
    await expect(heading(page, store.scanner.description)).toBeVisible();
    await expect(where(page)).toContainText(`It is with ${store.accounts.name}. It is kept at ${store.headOffice.name}.`);
  });

  test("equipment is entered, given out, moved, repaired, taken back and disposed of", async ({ page }) => {
    test.slow();
    // The Asset Manager keeps the register without being IT staff.
    await signInFromStart(page, store.keeper.email);
    await page.goto(`${base}/assets`);
    await expect(heading(page, "Asset register")).toBeVisible();
    await expect(assetRows(page)).toHaveCount(4);

    // --- entering: what is missing is said next to its field
    await button(page, "Enter equipment").first().click();
    const form = panel(page, "Enter equipment");
    await form.getByRole("button", { name: "Enter in register" }).click();
    await expect(form.getByText("Choose what kind of equipment it is.")).toBeVisible();
    await expect(form.getByText("Say what it is, such as the make and model.")).toBeVisible();
    await expect(form.getByText("Choose where it is kept.")).toBeVisible();

    const first = `Dell Latitude 5440 laptop ${seed.tag}`;
    const second = `Dell Latitude 5440 laptop, second ${seed.tag}`;
    await form.getByLabel("What kind of equipment?").selectOption({ label: "Laptop" });
    await form.getByLabel("Make and model").fill(first);
    await form.getByLabel("Where is it kept?").selectOption({ label: store.headOffice.name });
    // An inventory number that another piece carries is refused, next to its field.
    await form.getByLabel("Inventory number").fill(store.monitor.inventoryNumber);
    await form.getByLabel("Bought on").fill(todayIso);
    await form.getByLabel("Supplier").fill("Softlogic Information Technologies");
    await form.getByLabel("Cost in rupees").fill("about two lakhs");
    await form.getByLabel("Warranty until").fill("2020-01-01");
    await form.getByRole("button", { name: "Enter in register" }).click();
    await expect(form.getByText("Enter an amount such as 185000 or 185000.50.")).toBeVisible();
    await expect(form.getByText("The warranty cannot end before the day it was bought.")).toBeVisible();
    await form.getByLabel("Cost in rupees").fill("285,000");
    await form.getByLabel("Warranty until").fill(`${Number(todayIso.slice(0, 4)) + 3}${todayIso.slice(4)}`);
    await form.getByRole("button", { name: "Enter in register" }).click();
    await expect(form.getByText("Another piece of equipment already carries this inventory number.")).toBeVisible();
    await snap(page, "asset-form-inventory-taken");
    await form.getByLabel("Inventory number").fill(`ARC/INV/${seed.tag}/101`);
    await form.getByLabel("Serial number").fill(`SN-LAT-${seed.tag}-1`);

    // --- one more of the same delivery: what they share stays filled in
    await form.getByLabel("Enter another one after this").check();
    await form.getByRole("button", { name: "Enter in register" }).click();
    await expect(page.getByText(/AST-.* was entered\. The form is ready for the next one\./)).toBeVisible();
    await expect(form).toBeVisible();
    await expect(form.getByLabel("Make and model")).toHaveValue("");
    await expect(form.getByLabel("Inventory number")).toHaveValue("");
    await expect(form.getByLabel("Serial number")).toHaveValue("");
    await expect(form.getByLabel("What kind of equipment?").locator("option:checked")).toHaveText("Laptop");
    await expect(form.getByLabel("Where is it kept?").locator("option:checked")).toHaveText(store.headOffice.name);
    await expect(form.getByLabel("Supplier")).toHaveValue("Softlogic Information Technologies");
    await expect(form.getByLabel("Cost in rupees")).toHaveValue("285,000");
    await form.getByLabel("Make and model").fill(second);
    await form.getByLabel("Enter another one after this").uncheck();
    await form.getByRole("button", { name: "Enter in register" }).click();
    await expect(page.getByText(/AST-.* was entered in the register\./)).toBeVisible();

    // --- the page of the second one: it is withdrawn as a mistake, never deleted
    await expect(heading(page, second)).toBeVisible();
    await expect(where(page)).toContainText(`Nobody holds it. It is in the store at ${store.headOffice.name}.`);
    await more(page, "Withdraw entry");
    const withdrawing = question(page, /Withdraw AST-.*\?/);
    await withdrawing.getByLabel("Why was it a mistake?").fill("Only one laptop was delivered.");
    await withdrawing.getByRole("button", { name: "Withdraw the entry" }).click();
    await expect(withdrawing).toBeHidden();
    await expect(seen(page.getByText("This entry was withdrawn"))).toBeVisible();
    await expect(seen(page.getByText("It was made by mistake: Only one laptop was delivered."))).toBeVisible();
    await expect(state(page)).toContainText("Withdrawn");
    await expect(button(page, "Give to someone")).toHaveCount(0);
    await expect(button(page, "More actions")).toHaveCount(0);

    // --- the first one, from the register
    await seen(page.getByRole("link", { name: "All assets" })).click();
    await expect(assetRows(page)).toHaveCount(5);
    await assetRows(page).filter({ hasText: first }).click();
    await expect(heading(page, first)).toBeVisible();
    await expect(state(page)).toContainText("In store");
    await expect(seen(page.getByTestId("asset-purchase"))).toContainText("Rs. 285,000.00");
    await expect(seen(page.getByTestId("asset-purchase"))).toContainText("Softlogic Information Technologies");
    await expect(seen(page.getByTestId("asset-warranty"))).toContainText("Under warranty until");
    await expect(seen(page.getByTestId("asset-about"))).toContainText(`ARC/INV/${seed.tag}/101`);

    // --- giving it to a person with an account: department first, then the person
    await button(page, "Give to someone").click();
    const giving = panel(page, /Give AST-.* to someone/);
    // The usual answer is already chosen, and the day is today.
    await expect(giving.getByRole("radio", { name: /A person who uses CivicDesk/ })).toBeChecked();
    await expect(giving.getByLabel("Given on")).toHaveValue(todayIso);
    await giving.getByRole("button", { name: "Give", exact: true }).click();
    await expect(giving.getByText("Choose the person.")).toBeVisible();
    await giving.getByRole("combobox", { name: /^Their department/ }).selectOption({ label: store.administration.name });
    await expect(giving.getByText("Nobody active is placed there.")).toBeVisible();
    await giving.getByRole("combobox", { name: /^Their department/ }).selectOption({ label: store.accounts.name });
    await expect(giving.getByRole("combobox", { name: /^Person/ }).locator("option", { hasText: store.clerk.displayName })).toHaveCount(1);
    await expect(giving.getByRole("combobox", { name: /^Person/ }).locator("option", { hasText: store.officer.displayName })).toHaveCount(0);
    await giving.getByRole("combobox", { name: /^Person/ }).selectOption({ label: store.clerk.displayName });
    await expect(giving.getByText(`It will also count as equipment of ${store.accounts.name}, where they are placed.`)).toBeVisible();
    await giving.getByLabel("Note").fill("With charger and carrying bag.");
    await snap(page, "asset-give-form");
    await giving.getByRole("button", { name: "Give", exact: true }).click();
    await expect(page.getByText(new RegExp(`AST-.* was given to ${store.clerk.displayName}\\.`))).toBeVisible();
    await expect(giving).toBeHidden();
    await expect(where(page)).toContainText(
      `${store.clerk.displayName} (${store.accounts.name}) has it. It is kept at ${store.headOffice.name}.`,
    );
    await expect(where(page)).toContainText("Noted when it was given: With charger and carrying bag.");
    await expect(state(page)).toContainText("In use");
    await snap(page, "asset-detail-held");

    // --- carried to another place
    await more(page, "Move to another place");
    const moving = panel(page, /Where is AST-.* kept now\?/);
    await moving.getByRole("button", { name: "Move", exact: true }).click();
    await expect(moving.getByText("Choose where it is kept now.")).toBeVisible();
    // Where it is already kept is not among the answers.
    await expect(moving.getByLabel("Kept at").locator("option", { hasText: store.headOffice.name })).toHaveCount(0);
    await moving.getByLabel("Kept at").selectOption({ label: store.branch.name });
    await moving.getByRole("button", { name: "Move", exact: true }).click();
    await expect(page.getByText(new RegExp(`AST-.* is now kept at ${store.branch.name}\\.`))).toBeVisible();
    await expect(where(page)).toContainText(`It is kept at ${store.branch.name}.`);

    // --- under repair: "in store" is not offered while somebody holds it
    await more(page, "Change what it is used for");
    const using = panel(page, /What is AST-.* used for now\?/);
    await expect(using.getByRole("radio", { name: /In store/ })).toBeDisabled();
    await expect(using.getByText(`${store.clerk.displayName} holds it, so it is not in store. Take it back first.`)).toBeVisible();
    // Saving what it already is changes nothing, and says so.
    await expect(using.getByRole("radio", { name: /In use/ })).toBeChecked();
    await using.getByRole("button", { name: "Save", exact: true }).click();
    await expect(using.getByText("That is what it already is. Choose another, or cancel.")).toBeVisible();
    await using.getByRole("radio", { name: /Under repair/ }).check();
    await using.getByLabel("Note").fill("The screen flickers.");
    await using.getByRole("button", { name: "Save", exact: true }).click();
    await expect(page.getByText(/AST-.* is now “Under repair”\./)).toBeVisible();
    await expect(state(page)).toContainText("Under repair");

    await more(page, "Change condition");
    const judging = panel(page, /What state is AST-.* in\?/);
    await judging.getByRole("radio", { name: /Poor/ }).check();
    await judging.getByRole("button", { name: "Save", exact: true }).click();
    await expect(page.getByText(/The condition of AST-.* is now “Poor”\./)).toBeVisible();
    await expect(state(page)).toContainText("Poor");

    // --- work done on it: written down, and a wrong record withdrawn, never edited
    await expect(work(page)).toContainText("No work has been written down yet.");
    await work(page).getByRole("button", { name: "Write down work" }).click();
    const writing = panel(page, /Write down work on AST-/);
    await expect(writing.getByText(/A record cannot be edited afterwards/)).toBeVisible();
    await writing.getByRole("button", { name: "Write down", exact: true }).click();
    await expect(writing.getByText("Choose the kind of work.")).toBeVisible();
    await expect(writing.getByText("Say what was done.")).toBeVisible();
    await expect(writing.getByText("Say who did the work.")).toBeVisible();
    await writing.getByRole("radio", { name: "Repair" }).check();
    await expect(writing.getByLabel("Done on")).toHaveValue(todayIso);
    await writing.getByLabel("What was done?").fill("Replaced the display cable.");
    await writing.getByLabel("Who did it?").fill("Softlogic service centre");
    await writing.getByLabel("Cost in rupees").fill("12500.5");
    await writing.getByRole("button", { name: "Write down", exact: true }).click();
    await expect(page.getByText("The work was written down.")).toBeVisible();
    const record = work(page).getByTestId("work-record").filter({ hasText: "Replaced the display cable." });
    await expect(record).toHaveCount(1);
    await expect(record).toContainText("Repair");
    await expect(record).toContainText("Replaced the display cable.");
    await expect(record).toContainText("By Softlogic service centre");
    await expect(record).toContainText("Rs. 12,500.50");
    await expect(record).toContainText(`Written down by ${store.keeper.displayName}`);

    await record.getByRole("button", { name: /^Withdraw: the Repair of / }).click();
    const unwriting = question(page, "Withdraw this record?");
    await unwriting.getByLabel("Why is it withdrawn?").fill("It was the keyboard that was replaced.");
    await unwriting.getByRole("button", { name: "Withdraw the record" }).click();
    await expect(unwriting).toBeHidden();
    await expect(record).toHaveAttribute("data-withdrawn", "true");
    await expect(record).toContainText("Withdrawn");
    await expect(record).toContainText("It was the keyboard that was replaced.");
    await expect(record.getByRole("button", { name: /^Withdraw/ })).toHaveCount(0);

    // The right record is written down again; the withdrawn one stays in the list, marked.
    await work(page).getByRole("button", { name: "Write down work" }).click();
    const rewriting = panel(page, /Write down work on AST-/);
    await rewriting.getByRole("radio", { name: "Repair" }).check();
    await rewriting.getByLabel("What was done?").fill("Replaced the keyboard.");
    await rewriting.getByLabel("Who did it?").fill("Softlogic service centre");
    await rewriting.getByRole("button", { name: "Write down", exact: true }).click();
    await expect(rewriting).toBeHidden();
    await expect(work(page).getByTestId("work-record")).toHaveCount(2);
    await expect(work(page).locator('[data-testid="work-record"][data-withdrawn="false"]')).toContainText("Replaced the keyboard.");

    // --- passed on to someone without an account, then to a department as a whole
    await more(page, "Pass on to someone else");
    const passing = panel(page, /Pass AST-.* on/);
    await expect(passing.getByText(`${store.clerk.displayName} has it now.`, { exact: false })).toBeVisible();
    await passing.getByRole("radio", { name: /A person without an account/ }).check();
    await passing.getByRole("button", { name: "Give", exact: true }).click();
    await expect(passing.getByText("Enter the name of the person.")).toBeVisible();
    await passing.getByRole("textbox", { name: "Their name" }).fill("K. Silva, Development Officer");
    await passing.getByRole("button", { name: "Give", exact: true }).click();
    await expect(page.getByText(/AST-.* was given to K\. Silva, Development Officer\./)).toBeVisible();
    await expect(where(page)).toContainText("K. Silva, Development Officer has it.");

    await more(page, "Pass on to someone else");
    const sharing = panel(page, /Pass AST-.* on/);
    await sharing.getByRole("radio", { name: /A department as a whole/ }).check();
    await sharing.getByRole("button", { name: "Give", exact: true }).click();
    await expect(sharing.getByText("Choose the department.")).toBeVisible();
    await sharing.getByRole("combobox", { name: /^Department/ }).selectOption({ label: store.administration.name });
    await sharing.getByRole("button", { name: "Give", exact: true }).click();
    await expect(page.getByText(new RegExp(`AST-.* was given to ${store.administration.name}\\.`))).toBeVisible();
    await expect(where(page)).toContainText(`It is with ${store.administration.name}.`);

    // --- taken back
    await button(page, "Take back").click();
    const taking = panel(page, /Take AST-.* back/);
    await expect(taking.getByLabel("Taken back on")).toHaveValue(todayIso);
    await taking.getByLabel("Note").fill("Came back with its charger.");
    await taking.getByRole("button", { name: "Take back", exact: true }).click();
    await expect(page.getByText(/AST-.* was taken back\./)).toBeVisible();
    await expect(where(page)).toContainText(`Nobody holds it. It is kept at ${store.branch.name}.`);
    await expect(where(page)).toHaveAttribute("data-held", "false");
    // It was under repair, and stays so.
    await expect(state(page)).toContainText("Under repair");
    await expect(button(page, "Give to someone")).toBeVisible();

    // --- its whole story: three holders, and the work that stands (not the withdrawn record)
    await expect(story(page).locator('li[data-kind="ASSIGNMENT"]')).toHaveCount(3);
    await expect(story(page).locator('li[data-kind="ASSIGNMENT"]').first()).toContainText(store.administration.name);
    await expect(story(page).locator('li[data-kind="MAINTENANCE"]')).toHaveCount(1);
    await expect(story(page).locator('li[data-kind="MAINTENANCE"]')).toContainText("Replaced the keyboard.");
    await expect(story(page)).not.toContainText(/\d{4}-\d{2}-\d{2}/);
    await expect(story(page).getByText("Has it now")).toHaveCount(0);

    // --- the changes to the entry, in sentences
    const history = seen(page.getByTestId("record-history"));
    await expect(history).toContainText(`${store.keeper.displayName} entered this equipment`);
    await expect(history).toContainText(`${store.keeper.displayName} gave it out`);
    await expect(history).toContainText(`${store.keeper.displayName} said where it is kept now`);
    await expect(history).toContainText(`${store.keeper.displayName} changed what it is used for`);
    await expect(history).toContainText(`${store.keeper.displayName} took it back`);
    await expect(history).toContainText("The screen flickers.");
    // Days the backend wrote into the notes read like every other day in the app.
    await expect(history).not.toContainText(/\d{4}-\d{2}-\d{2}/);
    await snap(page, "asset-detail-story");

    // --- a detail corrected
    await more(page, "Correct details");
    const correcting = panel(page, /Correct AST-/);
    await expect(correcting.getByLabel("Where is it kept?")).toHaveCount(0);
    await correcting.getByLabel("Make and model").fill(`${first} (14-inch)`);
    await correcting.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByText(/AST-.* was updated\./)).toBeVisible();
    await expect(heading(page, `${first} (14-inch)`)).toBeVisible();

    // --- leaving for good: a careful form, and then nothing more can be done
    await more(page, "Record disposal");
    const disposing = panel(page, /Record that AST-.* left for good/);
    await expect(disposing.getByText(/This cannot be undone\./)).toBeVisible();
    await expect(disposing.getByLabel("Left on")).toHaveValue(todayIso);
    await disposing.getByRole("button", { name: "Record disposal" }).click();
    await expect(disposing.getByText("Choose how it left.")).toBeVisible();
    await expect(disposing.getByText("Say why it left.")).toBeVisible();
    await snap(page, "asset-dispose-form");
    await disposing.getByLabel("How did it leave?").selectOption({ label: "Lost or stolen" });
    await disposing.getByLabel("Why?").fill("Reported stolen from the field vehicle.");
    await disposing.getByLabel("Approval reference").fill("ARC/ADM/2026/118");
    await disposing.getByRole("button", { name: "Record disposal" }).click();
    await expect(page.getByText(/AST-.* was recorded as disposed of\./)).toBeVisible();
    await expect(seen(page.getByText("This equipment left the institution"))).toBeVisible();
    await expect(seen(page.getByText(/Lost or stolen on \d+ \w+ \d{4}\. Reported stolen from the field vehicle\./)).first()).toBeVisible();
    await expect(seen(page.getByText("Approval reference: ARC/ADM/2026/118"))).toBeVisible();
    await expect(where(page)).toContainText(/It left the institution on .*: Lost or stolen\./);
    await expect(state(page)).toContainText("Disposed of");
    await expect(button(page, "Give to someone")).toHaveCount(0);
    await expect(button(page, "More actions")).toHaveCount(0);
    await expect(work(page).getByRole("button", { name: "Write down work" })).toHaveCount(0);
    await snap(page, "asset-detail-disposed");

    // --- the register is as it was; both entries are still on record under "All"
    await seen(page.getByRole("link", { name: "All assets" })).click();
    await expect(assetRows(page)).toHaveCount(4);
    await view(page, "All").click();
    await expect(assetRows(page)).toHaveCount(8);
    await expect(assetRows(page).filter({ hasText: `${first} (14-inch)` })).toContainText("Disposed of");
    await expect(assetRows(page).filter({ hasText: second })).toContainText("Withdrawn");
  });

  test("someone who keeps the register without being IT staff has a home page for it", async ({ page }) => {
    await signInFromStart(page, store.keeper.email);
    await page.goto(base);

    await expect(page.getByRole("heading", { name: "The asset register right now" })).toBeVisible();
    await expect(number(page, "assets-in-register")).toHaveText("4");
    await expect(number(page, "assets-under-repair")).toHaveText("1");
    await expect(number(page, "assets-warranty-soon")).toHaveText("1");
    // They report problems like anyone else, and see only their own cases.
    await expect(page.getByRole("button", { name: "Report a problem" }).first()).toBeVisible();
    await expect(page.getByTestId("number-open")).toHaveCount(0);
    await snap(page, "home-asset-manager");

    await seen(page.getByRole("link", { name: /In the register/ })).click();
    await expect(heading(page, "Asset register")).toBeVisible();
    await expect(button(page, "Enter equipment").first()).toBeVisible();
  });

  test("a member of staff sees the equipment in their care, and reports a problem with it", async ({ page }) => {
    await signInFromStart(page, store.clerk.email);
    await page.goto(base);

    // The home page shows it, without anything about the register.
    const box = seen(page.getByTestId("your-equipment"));
    await expect(box).toContainText(store.printer.description);
    await expect(page.getByRole("heading", { name: "The asset register right now" })).toHaveCount(0);
    await snap(page, "home-staff-equipment");

    await page.getByRole("navigation", { name: "Main menu" }).getByRole("link", { name: "My equipment" }).click();
    await expect(heading(page, "My equipment")).toBeVisible();
    await expect(heldRows(page)).toHaveCount(1);
    const row = heldRows(page).first();
    await expect(row).toContainText(store.printer.description);
    await expect(row).toContainText(store.printer.assetNumber);
    await expect(row).toContainText(`It is kept at ${store.headOffice.name}.`);
    await expect(row).toContainText("Yours since");
    // Nothing about money, and no way into the register.
    await expect(seen(page.getByText(/Rs\./))).toHaveCount(0);
    await expect(row.getByRole("link")).toHaveCount(0);
    await expect(seen(page.getByRole("link", { name: "Open the asset register" }))).toHaveCount(0);
    await expect(seen(page.getByText("My department’s equipment"))).toHaveCount(0);
    await snap(page, "my-equipment");

    await row.getByRole("button", { name: `Report a problem with ${store.printer.description}` }).click();
    const form = panel(page, "Report a case");
    await expect(form).toContainText(store.printer.assetNumber);
    await expect(form.getByRole("radio", { name: /Something is broken/ })).toBeChecked();
    const title = `Printer prints blank pages (${seed.tag})`;
    await form.getByLabel("In a few words").fill(title);
    await form.getByLabel("What happened?").fill("Every page comes out blank since this morning.");
    await form.getByLabel("Category").selectOption({ label: "Printer" });
    await form.getByRole("button", { name: "Send report" }).click();
    await expect(heading(page, title)).toBeVisible();
    // The asset number is named, but leads nowhere for someone who may not open the register.
    await expect(seen(page.getByText(store.printer.assetNumber)).first()).toBeVisible();
    await expect(seen(page.getByRole("link", { name: store.printer.assetNumber }))).toHaveCount(0);
  });

  test("the register is closed to staff, in the app and behind it", async ({ page }) => {
    await signInFromStart(page, store.clerk.email);

    await page.goto(`${base}/assets/${store.monitor.id}`);
    await expect(page.getByRole("heading", { name: "We could not find that page" })).toBeVisible();
    await expect(page.getByText(store.monitor.description)).toHaveCount(0);

    // The address of the register shows their own equipment instead.
    await page.goto(`${base}/assets?view=all`);
    await expect(heading(page, "My equipment")).toBeVisible();
    await expect(assetRows(page)).toHaveCount(0);

    for (const address of [`${api}/assets`, `${api}/assets/${store.monitor.id}`, `${api}/assets/department`]) {
      const answer = await page.request.get(`/api/v1${address}`);
      expect(answer.status(), address).toBe(403);
    }
    const mine = await page.request.get(`/api/v1${api}/assets/mine`);
    expect(mine.status()).toBe(200);
    expect(JSON.stringify(await mine.json())).not.toContain("purchaseCost");
  });

  test("a department's manager sees what the department holds, and nothing of the register", async ({ page }) => {
    await signInFromStart(page, store.manager.email);
    await page.goto(base);

    await expect(page.getByRole("heading", { name: `Equipment of ${store.accounts.name} right now` })).toBeVisible();
    await expect(number(page, "assets-in-register")).toHaveText("2");
    await expect(number(page, "assets-under-repair")).toHaveText("0");
    await expect(page.getByTestId("number-assets-warranty-soon")).toHaveCount(0);

    await page.getByRole("navigation", { name: "Main menu" }).getByRole("link", { name: "My equipment" }).click();
    await expect(heading(page, "My equipment")).toBeVisible();
    await expect(seen(page.getByText("Nothing is in your care"))).toBeVisible();

    const department = seen(page.getByTestId("department-equipment"));
    await expect(department.getByRole("heading", { name: "My department’s equipment" })).toBeVisible();
    await expect(department.getByTestId("held-asset")).toHaveCount(2);
    await expect(department.getByTestId("held-asset").filter({ hasText: store.printer.description })).toContainText(
      store.clerk.displayName,
    );
    await expect(department.getByTestId("held-asset").filter({ hasText: store.scanner.description })).toContainText(
      "Shared by the department",
    );
    await expect(seen(page.getByText(/Rs\./))).toHaveCount(0);
    await snap(page, "my-equipment-department");

    await page.goto(`${base}/assets/${store.printer.id}`);
    await expect(page.getByRole("heading", { name: "We could not find that page" })).toBeVisible();
    const answer = await page.request.get(`/api/v1${api}/assets`);
    expect(answer.status()).toBe(403);
  });

  test("equipment of another institution is answered like equipment that does not exist", async ({ page }) => {
    await signInFromStart(page, store.officer.email);

    await page.goto(`${base}/assets/${seed.desk.laptop.id}`);
    await expect(page.getByRole("heading", { name: "We could not find this equipment" })).toBeVisible();
    await expect(page.getByText(seed.desk.laptop.description)).toHaveCount(0);

    const answer = await page.request.get(`/api/v1${api}/assets/${seed.desk.laptop.id}`);
    expect(answer.status()).toBe(404);
    // And somebody from another institution cannot open this register at all.
    const theirs = await page.request.get(`/api/v1/institutions/${seed.desk.institution.id}/assets`);
    expect([403, 404]).toContain(theirs.status());
  });

  test("a case and a transfer start from the equipment, and lead back to it", async ({ page }) => {
    test.slow();
    await signInFromStart(page, store.officer.email);
    await page.goto(`${base}/assets/${store.monitor.id}`);
    await expect(heading(page, store.monitor.description)).toBeVisible();

    // --- a problem with it: the equipment is already filled in
    await more(page, "Report a problem with this");
    const reporting = panel(page, "Report a case");
    await expect(reporting).toContainText(store.monitor.assetNumber);
    const title = `Monitor shows vertical lines (${seed.tag})`;
    await reporting.getByLabel("In a few words").fill(title);
    await reporting.getByLabel("What happened?").fill("Thin green lines from top to bottom.");
    await reporting.getByLabel("Category").selectOption({ label: "Computer" });
    await reporting.getByRole("button", { name: "Send report" }).click();
    await expect(heading(page, title)).toBeVisible();
    await expect(page.getByText(/IT-\d{4}-\d+ was reported\./)).toBeVisible();

    // The case names the asset, and the number leads to it.
    await seen(page.getByRole("link", { name: store.monitor.assetNumber })).click();
    await expect(heading(page, store.monitor.description)).toBeVisible();
    const caseLine = story(page).locator('li[data-kind="CASE"]');
    await expect(caseLine).toHaveCount(1);
    await expect(caseLine.getByRole("link", { name: /IT-\d{4}-\d+/ })).toBeVisible();

    // --- a transfer of it: what it is and where it starts are already filled in
    await more(page, "Ask for a transfer");
    const asking = panel(page, "Ask for a transfer");
    await expect(asking).toContainText(store.monitor.assetNumber);
    const from = asking.getByRole("group", { name: "Where is it now?" });
    await expect(from.getByRole("combobox", { name: "Location" }).locator("option:checked")).toHaveText(store.headOffice.name);
    const to = asking.getByRole("group", { name: "Where is it going?" });
    await to.getByRole("combobox", { name: "Location" }).selectOption({ label: store.branch.name });
    await asking.getByLabel("Why is it being moved?").fill("Needed at the district office for the new counter.");
    await asking.getByRole("button", { name: "Ask for transfer" }).click();
    await expect(page.getByText(/TR-.* was asked for\./)).toBeVisible();
    await expect(page).toHaveURL(/\/transfers\/[0-9a-f-]+$/);
    await expect(heading(page, store.monitor.description)).toBeVisible();
    const transferId = page.url().split("/").pop() ?? "";

    // The transfer names the asset, and the number leads to it.
    await seen(page.getByTestId("transfer-item")).getByRole("link", { name: store.monitor.assetNumber }).click();
    await expect(page).toHaveURL(new RegExp(`/assets/${store.monitor.id}$`));
    await expect(story(page).locator('li[data-kind="TRANSFER"]')).toHaveCount(1);
    await expect(where(page)).toContainText(`It is in the store at ${store.headOffice.name}.`);

    // --- once it has left, its page says where it is going, with the way to the transfer
    await callApi(page, "PUT", `${api}/transfers/${transferId}/dispatch`, {
      dispatchedOn: todayIso,
      handedOverBy: store.officer.displayName,
      carriedBy: "Office driver",
    });
    await page.reload();
    await expect(where(page)).toContainText(new RegExp(`It is on its way to ${store.branch.name} with TR-`));
    await snap(page, "asset-detail-travelling");
    await where(page).getByRole("link", { name: /Open transfer TR-/ }).click();
    await expect(page).toHaveURL(new RegExp(`/transfers/${transferId}$`));

    // In the register its row says the same.
    await page.goto(`${base}/assets`);
    await expect(assetRows(page).filter({ hasText: store.monitor.description })).toContainText(
      `On its way to ${store.branch.name}`,
    );
  });
});
