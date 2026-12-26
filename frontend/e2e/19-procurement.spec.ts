import { expect, test, type Locator, type Page } from "@playwright/test";

import { callApi, menuLabels, panel, question, rowAction, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";
import { dayFromToday } from "./watch-data";

const seed = loadSeed();
const depot = seed.depot;
const base = `/i/${depot.institution.id}`;
const api = `/institutions/${depot.institution.id}`;

/** Pages that were left stay alive, hidden: "on the page" means on the part that can be seen. */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name, exact: true }));
const rows = (page: Page) => seen(page.getByTestId("procurement-row"));
const state = (page: Page) => seen(page.getByTestId("procurement-state"));
const standing = (page: Page) => seen(page.getByTestId("procurement-standing"));
const ended = (page: Page) => seen(page.getByTestId("procurement-ended"));
const facts = (page: Page) => seen(page.getByTestId("procurement-facts"));
const decisions = (page: Page) => seen(page.getByTestId("procurement-decisions"));
const timeline = (page: Page) => seen(page.getByTestId("timeline"));
const deciding = (page: Page) => seen(page.getByTestId("decision-box"));
const lines = (page: Page) => seen(page.getByTestId("procurement-item"));
const quotes = (page: Page) => seen(page.getByTestId("quotations"));
const quote = (page: Page, supplier: string) => seen(page.getByTestId("quotation")).filter({ hasText: supplier });
const view = (page: Page, name: string) => seen(page.getByRole("group", { name: "Show" })).getByRole("button", { name, exact: true });
const number = (page: Page, key: string) => seen(page.getByTestId(`number-${key}`));
const list = (page: Page) => seen(page.getByRole("region", { name: "Procurement" }));
const menu = (page: Page, name: string) =>
  page.getByRole("navigation", { name: "Main menu" }).first().getByRole("link", { name, exact: true });

async function more(page: Page, action: string) {
  await button(page, "More actions").click();
  await page.getByRole("menuitem", { name: action, exact: true }).click();
}

/** The list has finished changing to what was asked for. */
async function settled(page: Page) {
  await expect(list(page)).toHaveAttribute("aria-busy", "false");
}

const TITLE = `Three laptops for the records room (${seed.tag})`;
const WHY = "The desktops in the records room are nine years old and can no longer open the scanned files.";
const LAPTOP = "Laptop for the records room";
const LANKA = depot.supplier;
const METRO = "Metropolitan Office (Pvt) Ltd";
const ABANS = "Abans PLC";
const REASON = "Three years of on-site warranty, which the cheaper offer does not have.";
const NOTHING = `Something for the finance room (${seed.tag})`;
const ORPHAN = `Receipt printer for the cashier (${seed.tag})`;
const FOR_CASE = `Repair of the server room air conditioner (${seed.tag})`;
const FOR_ASSET = `New battery for the server room UPS (${seed.tag})`;
const OWN = `Shelving labels for the file room (${seed.tag})`;

const PDF = Buffer.from(
  "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n" +
    "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 200]>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n",
);

/** The request the tests follow from a draft to the asset register. */
const request = { id: "", number: "", url: "" };
/** Written for a department that has no manager, and handed in without a quotation. */
const orphan = { id: "", number: "" };

interface Made {
  id: string;
  requestNumber: string;
}

/** Fills in what every request needs. The department is chosen only by those who may. */
async function fillRequest(form: Locator, title: string, kind: RegExp, department: string | null, what: string, price: string) {
  await form.getByLabel("What is needed?").fill(title);
  await form.getByRole("radio", { name: kind }).check();
  await form.getByLabel("Why is it needed?").fill(WHY);
  if (department) {
    await form.getByLabel("For which department?").selectOption({ label: department });
  }
  const row = form.getByTestId("request-item").first();
  await row.getByLabel("What", { exact: true }).fill(what);
  await row.getByLabel("Estimated price each (Rs)").fill(price);
}

/** Where a freshly saved draft was opened. */
async function opened(page: Page, title: string): Promise<{ id: string; number: string }> {
  await expect(page).toHaveURL(new RegExp(`${base}/procurement/[0-9a-f-]{36}$`));
  await expect(heading(page, title)).toBeVisible();
  const id = page.url().split("/").pop() ?? "";
  const found = await callApi<Made>(page, "GET", `${api}/procurement-requests/${id}`);
  return { id, number: found.requestNumber };
}

test.describe.configure({ mode: "serial" });

test.describe("procurement", () => {
  test("the list opens on what is still open, and the views lead to each stage", async ({ page }) => {
    await signInFromStart(page, depot.officer.email);
    await menu(page, "Procurement").click();
    await expect(page).toHaveURL(new RegExp(`${base}/procurement$`));
    await expect(heading(page, "Procurement")).toBeVisible();
    await expect(menu(page, "Procurement")).toHaveAttribute("aria-current", "page");
    await expect(view(page, "Open")).toHaveAttribute("aria-pressed", "true");
    await settled(page);

    // What is open: everything that is not closed, rejected or cancelled.
    await expect(rows(page)).toHaveCount(4);
    await expect(list(page)).not.toContainText(depot.rejected.title);
    const late = rows(page).filter({ hasText: depot.late.title });
    await expect(late).toContainText("Late");
    await expect(late).toContainText("It was expected on");
    await expect(late).toContainText(depot.late.requestNumber);
    await expect(late).toContainText(`For ${depot.records.name}`);
    await expect(late).toContainText(`Asked by ${depot.officer.displayName}`);
    // The IT Officer looks after procurement but decides nothing.
    await expect(seen(page.getByTestId("your-turn"))).toHaveCount(0);
    await snap(page, "procurement-list");

    await view(page, "Waiting for a decision").click();
    await expect(page).toHaveURL(/view=deciding/);
    await settled(page);
    await expect(rows(page)).toHaveCount(2);
    await expect(rows(page).filter({ hasText: depot.waiting.title })).toContainText(`Waiting for ${depot.records.name} to agree`);
    await expect(rows(page).filter({ hasText: depot.agreed.title })).toContainText("The department agreed. Waiting for the final approval.");

    await view(page, "To order").click();
    await settled(page);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText(depot.approved.title);
    await expect(rows(page).first()).toContainText(`Approved. To be ordered from ${depot.supplier}.`);

    await view(page, "On order").click();
    await settled(page);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText(depot.late.title);

    // Everything, whatever became of it: here a stage can be chosen.
    await view(page, "All").click();
    await settled(page);
    await expect(rows(page)).toHaveCount(5);
    await button(page, /More filters/).click();
    await seen(page.getByRole("combobox", { name: "Stage" })).selectOption({ label: "Rejected" });
    await settled(page);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText(depot.rejected.title);
    await seen(page.getByRole("combobox", { name: "Stage" })).selectOption({ label: "Any stage" });
    await seen(page.getByRole("combobox", { name: "Kind" })).selectOption({ label: "Software or a licence" });
    await settled(page);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText(depot.agreed.title);
    await button(page, "Clear filters").click();

    await seen(page.getByRole("searchbox", { name: "Find a request" })).fill(depot.approved.requestNumber);
    await settled(page);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText(depot.approved.title);
    await seen(page.getByRole("searchbox", { name: "Find a request" })).fill("nothing is called this");
    await expect(seen(page.getByText("No request matches"))).toBeVisible();

    // A view that fixes the stage offers no stage to choose.
    await view(page, "To order").click();
    await settled(page);
    await expect(seen(page.getByRole("combobox", { name: "Stage" }))).toHaveCount(0);
  });

  test("a request is written as a draft, with rows that add themselves up", async ({ page }) => {
    await signInFromStart(page, depot.officer.email);
    await page.goto(`${base}/procurement`);
    await button(page, "Write a request").first().click();
    const form = panel(page, "Write a request");

    await form.getByRole("button", { name: "Save as a draft" }).click();
    await expect(form.getByText("Choose what kind of purchase it is.")).toBeVisible();
    await expect(form.getByText("Say in a few words what is needed.")).toBeVisible();
    await expect(form.getByText("Say why it is needed.")).toBeVisible();
    await expect(form.getByText("Choose the department it is for.")).toBeVisible();

    await fillRequest(form, TITLE, /^Equipment/, depot.records.name, LAPTOP, "185,000");
    const row = (index: number) => form.getByTestId("request-item").nth(index);
    await row(0).getByLabel("How many").fill("3");
    await expect(row(0).getByTestId("request-item-total")).toContainText("Rs. 555,000.00");

    await form.getByRole("button", { name: "Add a row" }).click();
    await row(1).getByLabel("What", { exact: true }).fill("Laptop bag");
    await row(1).getByLabel("How many").fill("0");
    await row(1).getByLabel("Estimated price each (Rs)").fill("4500.50");
    await form.getByRole("button", { name: "Save as a draft" }).click();
    await expect(form.getByText("Enter a whole number, 1 or more.")).toBeVisible();
    await row(1).getByLabel("How many").fill("3");
    await expect(row(1).getByTestId("request-item-total")).toContainText("Rs. 13,501.50");
    await expect(form.getByTestId("request-total")).toHaveText("Rs. 568,501.50");
    await snap(page, "procurement-form");

    await form.getByRole("button", { name: "Save as a draft" }).click();
    await expect(page.getByText(/was saved as a draft\. Hand it in when it is ready\./)).toBeVisible();
    const made = await opened(page, TITLE);
    Object.assign(request, { ...made, url: `${base}/procurement/${made.id}` });
    expect(request.number).toMatch(/^PR-\d{4}-\d{4}$/);

    await expect(state(page)).toContainText("Draft");
    await expect(standing(page)).toContainText("Being written. Nobody has been asked for anything yet.");
    await expect(seen(page.getByTestId("procurement-progress"))).toContainText("Step 1 of 7");
    await expect(lines(page)).toHaveCount(2);
    await expect(lines(page).first()).toContainText(LAPTOP);
    await expect(lines(page).first()).toContainText("Rs. 555,000.00");
    await expect(seen(page.getByTestId("procurement-total"))).toHaveText("Rs. 568,501.50");
    await expect(facts(page)).toContainText(`${depot.officer.displayName} (you)`);
    await expect(facts(page)).toContainText(depot.records.name);
    await expect(timeline(page)).toContainText(`${depot.officer.displayName} started the request as a draft`);
    await snap(page, "procurement-draft");

    // A draft can be changed as often as needed.
    await button(page, "Change the draft").click();
    const changing = panel(page, `Change ${request.number}`);
    await expect(changing.getByLabel("What is needed?")).toHaveValue(TITLE);
    await expect(changing.getByTestId("request-item")).toHaveCount(2);
    await changing.getByRole("button", { name: "Remove row 2" }).click();
    await expect(changing.getByTestId("request-total")).toHaveText("Rs. 555,000.00");
    await changing.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByText(`${request.number} was changed.`)).toBeVisible();
    await expect(lines(page)).toHaveCount(1);
    await expect(seen(page.getByTestId("procurement-total"))).toHaveText("Rs. 555,000.00");
    await expect(timeline(page)).toContainText(`${depot.officer.displayName} changed the draft`);
  });

  test("a draft that asks for nothing cannot be handed in, and says why", async ({ page }) => {
    await signInFromStart(page, depot.officer.email);
    const empty = await callApi<Made>(page, "POST", `${api}/procurement-requests`, {
      kind: "OTHER",
      title: NOTHING,
      justification: WHY,
      departmentId: depot.finance.id,
      items: [],
    });
    await page.goto(`${base}/procurement/${empty.id}`);
    await expect(heading(page, NOTHING)).toBeVisible();
    await expect(standing(page)).toContainText("Being written. It asks for nothing yet.");
    await expect(button(page, "Hand in")).toBeDisabled();
    await expect(seen(page.getByTestId("hand-in-blocked"))).toHaveText(
      "Add at least one row of what is asked for before handing it in.",
    );
    await expect(seen(page.getByTestId("procurement-items"))).toContainText("It asks for nothing yet.");

    // For the administrator's turn later: one for a department without a manager, with no quotation.
    const made = await callApi<Made>(page, "POST", `${api}/procurement-requests`, {
      kind: "EQUIPMENT",
      title: ORPHAN,
      justification: WHY,
      departmentId: depot.finance.id,
      items: [{ description: "Thermal receipt printer", quantity: 1, estimatedUnitPrice: 38500 }],
    });
    await callApi(page, "POST", `${api}/procurement-requests/${made.id}/status`, { status: "SUBMITTED" });
    Object.assign(orphan, { id: made.id, number: made.requestNumber });
  });

  test("quotations are gathered: the cheapest is marked, and going with another asks why", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, depot.officer.email);
    await page.goto(request.url);
    await expect(heading(page, TITLE)).toBeVisible();
    await expect(quotes(page)).toContainText("No quotation yet.");

    const add = async (supplier: string, amount: string) => {
      await quotes(page).getByRole("button", { name: "Add a quotation" }).click();
      const adding = panel(page, "Add a quotation");
      await adding.getByLabel("Supplier", { exact: true }).fill(supplier);
      await adding.getByLabel("Amount (Rs)").fill(amount);
      await adding.getByLabel("Valid until").fill(dayFromToday(30));
      await adding.getByRole("button", { name: "Add the quotation" }).click();
      await expect(page.getByText(`The quotation of ${supplier} was added.`, { exact: false })).toBeVisible();
      await expect(adding).toBeHidden();
    };

    await quotes(page).getByRole("button", { name: "Add a quotation" }).click();
    const first = panel(page, "Add a quotation");
    await first.getByRole("button", { name: "Add the quotation" }).click();
    await expect(first.getByText("Say which supplier it is from.")).toBeVisible();
    await expect(first.getByText("Enter the amount of the offer.")).toBeVisible();
    await first.getByLabel("Supplier", { exact: true }).fill(LANKA);
    await first.getByLabel("Their quotation number").fill("LC/Q/2291");
    await first.getByLabel("Amount (Rs)").fill("0");
    await first.getByRole("button", { name: "Add the quotation" }).click();
    await expect(first.getByText("Enter an amount above 0 in rupees", { exact: false })).toBeVisible();
    await first.getByLabel("Amount (Rs)").fill("560,000");
    await first.getByLabel("Note").fill("Includes delivery and three years of on-site warranty.");
    await first.getByRole("button", { name: "Add the quotation" }).click();
    await expect(page.getByText(`The quotation of ${LANKA} was added.`, { exact: false })).toBeVisible();

    // The only offer is the cheapest. A cheaper one takes the mark.
    await expect(quote(page, LANKA)).toContainText("Cheapest");
    await expect(quote(page, LANKA)).toContainText("Their number: LC/Q/2291");
    await add(METRO, "548,000");
    await expect(quote(page, METRO)).toContainText("Cheapest");
    await expect(quote(page, LANKA)).not.toContainText("Cheapest");
    await expect(quote(page, METRO).getByTestId("quotation-amount")).toHaveText("Rs. 548,000.00");

    // The supplier's paper is attached under the quotation it belongs to.
    await quote(page, LANKA).getByRole("button", { name: "Scanned copies (0)" }).click();
    await expect(quote(page, LANKA)).toContainText("No scanned copy yet.");
    await quote(page, LANKA).getByTestId("file-input").setInputFiles({
      name: "quotation-lanka-computers.pdf",
      mimeType: "application/pdf",
      buffer: PDF,
    });
    await expect(quote(page, LANKA).getByTestId("file-row")).toHaveCount(1);
    await expect(quote(page, LANKA).getByTestId("file-row")).toContainText("quotation-lanka-computers.pdf");
    await expect(quote(page, LANKA).getByRole("button", { name: "Scanned copies (1)" })).toBeVisible();

    // Recommending the dearer one needs a reason.
    await quote(page, LANKA).getByRole("button", { name: `Recommend this one: ${LANKA}` }).click();
    const recommending = question(page, `Recommend the quotation of ${LANKA}?`);
    await expect(recommending).toContainText("This one is not the cheapest, so say why it is the one to go with.");
    await recommending.getByRole("button", { name: "Recommend it" }).click();
    await expect(recommending.getByText("Say why this one, as it is not the cheapest.")).toBeVisible();
    await recommending.getByLabel("Why this one?").fill(REASON);
    await recommending.getByRole("button", { name: "Recommend it" }).click();
    await expect(page.getByText(`The quotation of ${LANKA} is now the recommended one.`)).toBeVisible();
    await expect(quote(page, LANKA)).toHaveAttribute("data-recommended", "true");
    await expect(quote(page, LANKA)).toContainText("Recommended");
    await expect(quote(page, LANKA)).toContainText(`Why this one: ${REASON}`);
    await expect(quote(page, LANKA).getByRole("button", { name: /^Recommend this one/ })).toHaveCount(0);

    // One entered by mistake is withdrawn: it stays to be seen, and no longer counts.
    await add(ABANS, "53,000");
    await expect(quote(page, ABANS)).toContainText("Cheapest");
    await rowAction(page, ABANS, "Withdraw");
    const withdrawing = question(page, `Withdraw the quotation of ${ABANS}?`);
    await withdrawing.getByLabel("Why is it withdrawn?").fill("A zero was left off the amount.");
    await withdrawing.getByRole("button", { name: "Withdraw the quotation" }).click();
    await expect(page.getByText(`The quotation of ${ABANS} was withdrawn.`)).toBeVisible();
    await expect(quote(page, ABANS)).toHaveAttribute("data-withdrawn", "true");
    await expect(quote(page, ABANS)).toContainText("Withdrawn");
    await expect(quote(page, ABANS)).toContainText("A zero was left off the amount.");
    await expect(quote(page, ABANS)).not.toContainText("Cheapest");
    await expect(quote(page, METRO)).toContainText("Cheapest");

    // And one that was mistyped is corrected.
    await rowAction(page, METRO, "Correct");
    const correcting = panel(page, `Correct the quotation of ${METRO}`);
    await expect(correcting.getByLabel("Amount (Rs)")).toHaveValue("548000");
    await correcting.getByLabel("Amount (Rs)").fill("549,500");
    await correcting.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByText(`The quotation of ${METRO} was corrected.`)).toBeVisible();
    await expect(quote(page, METRO).getByTestId("quotation-amount")).toHaveText("Rs. 549,500.00");

    await expect(timeline(page)).toContainText(`${depot.officer.displayName} recommended a quotation`);
    await expect(timeline(page)).toContainText(`${depot.officer.displayName} attached a scanned copy`);
    await expect(timeline(page)).toContainText(`${depot.officer.displayName} withdrew a quotation`);
    await snap(page, "procurement-quotations");
  });

  test("handing in is a step of its own, and fixes what is asked for", async ({ page }) => {
    await signInFromStart(page, depot.officer.email);
    await page.goto(request.url);
    await button(page, "Hand in").click();
    const handing = question(page, `Hand in ${request.number}?`);
    await expect(handing).toContainText(`It goes to a manager of ${depot.records.name} first`);
    await handing.getByLabel("Anything to add?").fill("The quotation of Lanka Computers runs out next month.");
    await handing.getByRole("button", { name: "Hand it in" }).click();
    await expect(page.getByText(`${request.number} was handed in. ${depot.records.name} decides first.`)).toBeVisible();

    await expect(state(page)).toContainText("Handed in");
    await expect(standing(page)).toContainText(`Waiting for ${depot.records.name} to agree`);
    await expect(seen(page.getByTestId("procurement-progress"))).toContainText("Step 2 of 7");
    await expect(button(page, "Change the draft")).toHaveCount(0);
    await expect(button(page, "Hand in")).toHaveCount(0);
    // Whoever looks after procurement does not decide.
    await expect(deciding(page)).toHaveCount(0);
    // Quotations can still come in.
    await expect(quotes(page).getByRole("button", { name: "Add a quotation" })).toBeVisible();
    await expect(timeline(page)).toContainText(`${depot.officer.displayName} handed it in`);
    await expect(timeline(page)).toContainText("The quotation of Lanka Computers runs out next month.");

    await button(page, "More actions").click();
    await expect(page.getByRole("menuitem", { name: "Take it back to change it" })).toBeVisible();
    await expect(page.getByRole("menuitem", { name: "Cancel the request" })).toBeVisible();
    await page.keyboard.press("Escape");
  });

  test("the department's manager is told it is their turn, and gives the first approval", async ({ page }) => {
    await signInFromStart(page, depot.manager.email);
    expect(await menuLabels(page)).toContain("Procurement");
    // A manager decides, but orders nothing.
    await expect(number(page, "procurement-to-order")).toHaveCount(0);
    await expect(number(page, "procurement-on-order")).toHaveCount(0);
    await expect(number(page, "procurement-deciding")).toHaveText("3");
    await snap(page, "home-manager-procurement");

    // The number leads to exactly the list it counts.
    await number(page, "procurement-deciding").click();
    await expect(page).toHaveURL(/procurement\?view=deciding$/);
    await expect(view(page, "Waiting for a decision")).toHaveAttribute("aria-pressed", "true");
    await settled(page);
    await expect(rows(page)).toHaveCount(3);
    await expect(rows(page).filter({ hasText: TITLE }).getByTestId("your-turn")).toHaveText("Your decision is needed");
    await expect(rows(page).filter({ hasText: depot.waiting.title }).getByTestId("your-turn")).toBeVisible();
    // The department has agreed to this one: it waits for somebody else.
    await expect(rows(page).filter({ hasText: depot.agreed.title }).getByTestId("your-turn")).toHaveCount(0);
    // A request for another department is not theirs to see.
    await expect(list(page)).not.toContainText(ORPHAN);
    await snap(page, "procurement-deciding");

    await rows(page).filter({ hasText: TITLE }).click();
    await expect(heading(page, TITLE)).toBeVisible();
    await expect(state(page)).toContainText("Your decision is needed");
    await expect(standing(page)).toContainText("Waiting for your decision");
    await expect(deciding(page)).toContainText(
      `This is the first of two approvals: does ${depot.records.name} want this? The final approval follows.`,
    );
    await expect(deciding(page).getByRole("button", { name: "Approve", exact: true })).toBeEnabled();
    await snap(page, "procurement-decision-department");

    // Deciding is not working on it: the quotations are read, not changed.
    await expect(quotes(page).getByRole("button", { name: "Add a quotation" })).toHaveCount(0);
    await expect(quote(page, LANKA).getByRole("button", { name: /^Recommend this one/ })).toHaveCount(0);
    await quote(page, LANKA).getByRole("button", { name: "Scanned copies (1)" }).click();
    await expect(quote(page, LANKA).getByTestId("file-row")).toContainText("quotation-lanka-computers.pdf");
    await expect(quote(page, LANKA).getByTestId("file-input")).toHaveCount(0);
    await expect(button(page, "More actions")).toHaveCount(0);

    await deciding(page).getByRole("button", { name: "Approve", exact: true }).click();
    const approving = question(page, `Approve ${request.number}?`);
    await expect(approving).toContainText(`You approve it for ${depot.records.name}. It then goes on for the final approval.`);
    await approving.getByLabel("Anything to add?").fill("The branch has waited for these since June.");
    await approving.getByRole("button", { name: "Approve it" }).click();
    await expect(
      page.getByText(`${request.number} was approved for the department. It now waits for the final approval.`),
    ).toBeVisible();

    await expect(state(page)).toContainText("Department agreed");
    await expect(state(page)).not.toContainText("Your decision is needed");
    await expect(standing(page)).toContainText("The department agreed. Waiting for the final approval.");
    await expect(deciding(page)).toHaveCount(0);
    await expect(decisions(page)).toContainText("The department agreed");
    await expect(decisions(page)).toContainText(depot.manager.displayName);
    await expect(decisions(page)).toContainText("The branch has waited for these since June.");
    await expect(timeline(page)).toContainText(`${depot.manager.displayName} approved it for the department`);
  });

  test("the administrator decides for a department without a manager, and is told what a final approval still needs", async ({
    page,
  }) => {
    await signInFromStart(page, depot.admin.email);
    await expect(number(page, "procurement-deciding")).toBeVisible();
    await expect(number(page, "procurement-to-order")).toHaveText("1");
    await expect(number(page, "procurement-on-order")).toHaveText("1");
    const counted = Number(await number(page, "procurement-deciding").innerText());
    await snap(page, "home-admin-procurement");

    await number(page, "procurement-deciding").click();
    await settled(page);
    await expect(rows(page)).toHaveCount(counted);
    // Nobody in Finance can decide, so the administrator does.
    await expect(rows(page).filter({ hasText: ORPHAN }).getByTestId("your-turn")).toBeVisible();
    await expect(rows(page).filter({ hasText: TITLE }).getByTestId("your-turn")).toBeVisible();
    // Records has a manager: this one is theirs first.
    await expect(rows(page).filter({ hasText: depot.waiting.title }).getByTestId("your-turn")).toHaveCount(0);

    await rows(page).filter({ hasText: ORPHAN }).click();
    await expect(heading(page, ORPHAN)).toBeVisible();
    await expect(deciding(page)).toContainText(`does ${depot.finance.name} want this?`);
    await deciding(page).getByRole("button", { name: "Approve", exact: true }).click();
    await question(page, `Approve ${orphan.number}?`).getByRole("button", { name: "Approve it" }).click();
    await expect(page.getByText(`${orphan.number} was approved for the department.`, { exact: false })).toBeVisible();

    // The final approval is given on a quotation, and there is none.
    await expect(deciding(page)).toContainText("This is the final approval. It is given on the recommended quotation.");
    await expect(seen(page.getByTestId("decision-blocked"))).toContainText(
      "It cannot be approved yet: no quotation is recommended.",
    );
    await expect(deciding(page).getByRole("button", { name: "Approve", exact: true })).toBeDisabled();
    await snap(page, "procurement-decision-blocked");

    await deciding(page).getByRole("button", { name: "Send back to be changed" }).click();
    const sending = question(page, `Send ${orphan.number} back to be changed?`);
    await expect(sending).toContainText("It becomes a draft again and loses the approval it has.");
    await sending.getByLabel("What has to be changed?").fill("Get at least two quotations and recommend one.");
    await sending.getByRole("button", { name: "Send it back" }).click();
    await expect(page.getByText(`${orphan.number} was sent back to be changed.`)).toBeVisible();
    await expect(state(page)).toContainText("Draft");
    await expect(deciding(page)).toHaveCount(0);
    await expect(seen(page.getByTestId("procurement-decisions"))).toHaveCount(0);
    await expect(timeline(page)).toContainText(`${depot.admin.displayName} sent it back to be changed`);
    await expect(timeline(page)).toContainText("Get at least two quotations and recommend one.");
  });

  test("the final approval is given on the recommended quotation", async ({ page }) => {
    await signInFromStart(page, depot.admin.email);
    await page.goto(request.url);
    await expect(heading(page, TITLE)).toBeVisible();
    await expect(standing(page)).toContainText("Waiting for your final approval");
    await expect(seen(page.getByTestId("decision-on"))).toHaveText(
      `It would be approved on the quotation of ${LANKA}, Rs. 560,000.00.`,
    );
    await expect(deciding(page)).toContainText(`That is not the cheapest quotation. The reason given: ${REASON}`);
    await expect(seen(page.getByTestId("decision-blocked"))).toHaveCount(0);
    await snap(page, "procurement-decision-final");

    await deciding(page).getByRole("button", { name: "Approve", exact: true }).click();
    const approving = question(page, `Approve ${request.number}?`);
    await expect(approving).toContainText(`on the quotation of ${LANKA} for Rs. 560,000.00`);
    await approving.getByRole("button", { name: "Approve it" }).click();
    await expect(page.getByText(`${request.number} has its final approval. It can be ordered now.`)).toBeVisible();

    await expect(state(page)).toContainText("Approved");
    await expect(standing(page)).toContainText(`Approved. To be ordered from ${LANKA}.`);
    await expect(deciding(page)).toHaveCount(0);
    await expect(decisions(page)).toContainText("Final approval");
    await expect(decisions(page)).toContainText(`On the quotation of ${LANKA}, Rs. 560,000.00`);
    await expect(decisions(page)).toContainText(depot.admin.displayName);
    // From here on the quotations are as they were when it was approved.
    await expect(quotes(page)).toContainText("The request has its final approval, so its quotations are fixed.");
    await expect(quotes(page).getByRole("button", { name: "Add a quotation" })).toHaveCount(0);
    await expect(seen(page.getByRole("button", { name: `Actions for ${METRO}` }))).toHaveCount(0);
    await expect(timeline(page)).toContainText(`${depot.admin.displayName} gave the final approval`);
  });

  test("the order is recorded, and then that it arrived", async ({ page }) => {
    await signInFromStart(page, depot.keeper.email);
    // The Asset Manager looks after procurement: what is to be ordered is on their home page.
    await expect(number(page, "procurement-to-order")).toHaveText("2");
    await number(page, "procurement-to-order").click();
    await expect(page).toHaveURL(/procurement\?view=toOrder$/);
    await settled(page);
    await expect(rows(page)).toHaveCount(2);
    await rows(page).filter({ hasText: TITLE }).click();
    await expect(heading(page, TITLE)).toBeVisible();
    await expect(deciding(page)).toHaveCount(0);

    await button(page, "Record the order").click();
    const ordering = panel(page, `Record the order for ${request.number}`);
    await expect(ordering).toContainText(`Note that it was ordered from ${LANKA}.`);
    await ordering.getByRole("button", { name: "Record the order" }).click();
    await expect(ordering.getByText("Enter the order number.")).toBeVisible();
    await ordering.getByLabel("Order number").fill(`FD/PO/${seed.tag}/118`);
    await expect(ordering.getByLabel("Ordered on")).toHaveValue(dayFromToday(0));
    await ordering.getByLabel("Expected on").fill(dayFromToday(-1));
    await ordering.getByRole("button", { name: "Record the order" }).click();
    await expect(ordering.getByText("It cannot be expected before the day it was ordered.")).toBeVisible();
    await ordering.getByLabel("Expected on").fill(dayFromToday(7));
    await ordering.getByRole("button", { name: "Record the order" }).click();
    await expect(page.getByText(`The order for ${request.number} was recorded.`)).toBeVisible();

    await expect(state(page)).toContainText("Ordered");
    await expect(state(page)).not.toContainText("Late");
    await expect(standing(page)).toContainText(/Ordered on .+, expected on .+/);
    const order = seen(page.getByTestId("procurement-order"));
    await expect(order).toContainText(`FD/PO/${seed.tag}/118`);
    await expect(order).toContainText(LANKA);
    await expect(button(page, "Record the order")).toHaveCount(0);
    await snap(page, "procurement-ordered");

    await button(page, "Record that it arrived").click();
    const receiving = panel(page, `Record that ${request.number} arrived`);
    await expect(receiving.getByLabel("Arrived on")).toHaveValue(dayFromToday(0));
    await receiving.getByLabel("Arrived on").fill(dayFromToday(-1));
    await receiving.getByRole("button", { name: "Record that it arrived" }).click();
    await expect(receiving.getByText("It cannot have arrived before it was ordered on", { exact: false })).toBeVisible();
    await receiving.getByLabel("Arrived on").fill(dayFromToday(0));
    await receiving.getByLabel("Delivery note or invoice number").fill("LC/DN/7741");
    await receiving.getByRole("button", { name: "Record that it arrived" }).click();
    await expect(page.getByText(`${request.number} arrived.`, { exact: false })).toBeVisible();

    await expect(state(page)).toContainText("Arrived");
    await expect(standing(page)).toContainText("Arrived on");
    await expect(order).toContainText("LC/DN/7741");
    await expect(timeline(page)).toContainText(`${depot.keeper.displayName} recorded the order`);
    await expect(timeline(page)).toContainText(`${depot.keeper.displayName} recorded that it arrived`);
  });

  test("what arrived is entered in the asset register piece by piece, and links back", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, depot.keeper.email);
    await page.goto(request.url);
    await expect(heading(page, TITLE)).toBeVisible();
    const line = lines(page).first();
    await expect(line.getByTestId("procurement-item-entered")).toHaveText("0 of 3 entered in the asset register");

    await line.getByRole("button", { name: `Enter in the asset register: ${LAPTOP}` }).click();
    const entering = panel(page, "Enter in the asset register");
    await expect(entering).toContainText(`Piece 1 of 3 of “${LAPTOP}”`);
    await expect(entering.getByLabel("What it is")).toHaveValue(LAPTOP);
    await expect(entering.getByLabel("What this piece cost (Rs)")).toHaveValue("185000");
    await entering.getByRole("button", { name: "Enter it" }).click();
    await expect(entering.getByText("Choose what kind of equipment it is.")).toBeVisible();
    await expect(entering.getByText("Choose where it is kept.")).toBeVisible();

    await entering.getByLabel("What kind of equipment is it?").selectOption("LAPTOP");
    await entering.getByLabel("Where is it kept?").selectOption({ label: depot.headOffice.name });
    await entering.getByLabel("What it is").fill(`Dell Latitude 5450 ${seed.tag}`);
    await entering.getByLabel("Serial number").fill(`SN-LAT-${seed.tag}-1`);
    await entering.getByLabel("What this piece cost (Rs)").fill("186,666.67");
    await entering.getByLabel("Enter the next piece straight after this one").check();
    await snap(page, "procurement-register-piece");
    await entering.getByRole("button", { name: "Enter it" }).click();
    await expect(page.getByText(/AST-\d+ was entered in the asset register\./).first()).toBeVisible();

    // The form stays for the next piece: what the pieces share is kept, what tells them apart is empty.
    await expect(entering).toContainText(`Piece 2 of 3 of “${LAPTOP}”`);
    await expect(entering.getByLabel("Serial number")).toHaveValue("");
    await expect(entering.getByLabel("What kind of equipment is it?")).toHaveValue("LAPTOP");
    await expect(entering.getByLabel("What it is")).toHaveValue(`Dell Latitude 5450 ${seed.tag}`);
    await entering.getByLabel("Serial number").fill(`SN-LAT-${seed.tag}-2`);
    await entering.getByLabel("Enter the next piece straight after this one").uncheck();
    await entering.getByRole("button", { name: "Enter it" }).click();
    await expect(entering).toBeHidden();

    await expect(line.getByTestId("procurement-item-entered")).toHaveText("2 of 3 entered in the asset register");
    await expect(line.getByTestId("registered-asset")).toHaveCount(2);
    await expect(line.getByTestId("registered-asset").first()).toContainText(`Dell Latitude 5450 ${seed.tag}`);
    await expect(standing(page)).toContainText("2 of 3 entered in the asset register.");
    await expect(timeline(page)).toContainText(`${depot.keeper.displayName} entered a piece in the asset register`);
    await snap(page, "procurement-arrived");

    // The piece is in the register with what the request knew, and its story leads back.
    await line.getByTestId("registered-asset").first().getByRole("link").click();
    await expect(heading(page, `Dell Latitude 5450 ${seed.tag}`)).toBeVisible();
    await expect(seen(page.getByTestId("asset-state"))).toContainText("In store");
    await expect(seen(page.getByText(LANKA, { exact: true }))).toBeVisible();
    await expect(seen(page.getByText("Rs. 186,666.67", { exact: true }))).toBeVisible();
    await expect(seen(page.getByText(`FD/PO/${seed.tag}/118`, { exact: true }))).toBeVisible();
    const bought = seen(page.getByTestId("asset-story")).locator('li[data-kind="PROCUREMENT"]');
    await expect(bought).toContainText(request.number);
    await bought.getByRole("link").click();
    await expect(page).toHaveURL(new RegExp(`${request.url}$`));
    await expect(heading(page, TITLE)).toBeVisible();

    // The numbers in the history lead to the register as well.
    await expect(timeline(page).getByRole("link", { name: /^AST-\d+$/ })).toHaveCount(2);
  });

  test("closing asks for a note, and says what is not in the register", async ({ page }) => {
    await signInFromStart(page, depot.keeper.email);
    await page.goto(request.url);
    await button(page, "Close").click();
    const closing = question(page, `Close ${request.number}?`);
    await expect(closing).toContainText("1 of 3 pieces are not in the asset register.");
    await closing.getByRole("button", { name: "Close it" }).click();
    await expect(closing.getByText("Write a closing note.")).toBeVisible();
    await closing.getByLabel("Closing note").fill("Two arrived in good order. The third was returned and credited.");
    await closing.getByRole("button", { name: "Close it" }).click();
    await expect(page.getByText(`${request.number} was closed.`)).toBeVisible();

    await expect(state(page)).toContainText("Closed");
    await expect(ended(page)).toContainText("Two arrived in good order. The third was returned and credited.");
    await expect(standing(page)).toHaveCount(0);
    await expect(button(page, "Close")).toHaveCount(0);
    await expect(seen(page.getByRole("button", { name: /^Enter in the asset register/ }))).toHaveCount(0);
    await expect(button(page, "More actions")).toHaveCount(0);
    await expect(timeline(page)).toContainText(`${depot.keeper.displayName} closed it`);
    await snap(page, "procurement-closed");

    // It has left what is open, and stays under "All".
    await page.goto(`${base}/procurement`);
    await settled(page);
    await expect(rows(page).first()).toBeVisible();
    await expect(list(page)).not.toContainText(TITLE);
    await view(page, "All").click();
    await settled(page);
    await expect(rows(page).filter({ hasText: TITLE })).toContainText("Closed");
  });

  test("a rejection is final and says why", async ({ page }) => {
    await signInFromStart(page, depot.manager.email);
    await page.goto(`${base}/procurement/${depot.waiting.id}`);
    await expect(heading(page, depot.waiting.title)).toBeVisible();
    await deciding(page).getByRole("button", { name: "Reject", exact: true }).click();
    const rejecting = question(page, `Reject ${depot.waiting.requestNumber}?`);
    await expect(rejecting).toContainText("A rejection is final");
    await rejecting.getByRole("button", { name: "Reject it" }).click();
    await expect(rejecting.getByText("Please say why. The reason is kept on record.")).toBeVisible();
    await rejecting.getByLabel("Why is it rejected?").fill("The file room is to be scanned by an outside firm next year.");
    await rejecting.getByRole("button", { name: "Reject it" }).click();
    await expect(page.getByText(`${depot.waiting.requestNumber} was rejected.`)).toBeVisible();

    await expect(state(page)).toContainText("Rejected");
    await expect(seen(page.getByText("This request was rejected"))).toBeVisible();
    await expect(ended(page)).toContainText("The file room is to be scanned by an outside firm next year.");
    await expect(ended(page)).toContainText(`By ${depot.manager.displayName}`);
    await expect(deciding(page)).toHaveCount(0);
    await expect(seen(page.getByTestId("procurement-progress"))).toHaveCount(0);
    await expect(timeline(page)).toContainText(`${depot.manager.displayName} rejected it`);
    await snap(page, "procurement-rejected");
  });

  test("a request is taken back to be changed, or cancelled, with the reason kept", async ({ page }) => {
    await signInFromStart(page, depot.officer.email);
    await page.goto(`${base}/procurement/${depot.agreed.id}`);
    await expect(heading(page, depot.agreed.title)).toBeVisible();
    await expect(decisions(page)).toContainText("The department agreed");

    await more(page, "Take it back to change it");
    const taking = question(page, `Take ${depot.agreed.requestNumber} back?`);
    await expect(taking).toContainText("loses the approval it has");
    await taking.getByLabel("Why is it taken back?").fill("Five more licences are needed for the new staff.");
    await taking.getByRole("button", { name: "Take it back" }).click();
    await expect(page.getByText(`${depot.agreed.requestNumber} is a draft again.`)).toBeVisible();
    await expect(state(page)).toContainText("Draft");
    await expect(seen(page.getByTestId("procurement-decisions"))).toHaveCount(0);
    await expect(button(page, "Change the draft")).toBeVisible();
    await expect(timeline(page)).toContainText("Five more licences are needed for the new staff.");

    await more(page, "Cancel the request");
    const cancelling = question(page, `Cancel ${depot.agreed.requestNumber}?`);
    await expect(cancelling).toContainText("This cannot be undone.");
    await cancelling.getByLabel("Why is it cancelled?").fill("The ministry now provides the licences centrally.");
    await cancelling.getByRole("button", { name: "Cancel the request", exact: true }).click();
    await expect(page.getByText(`${depot.agreed.requestNumber} was cancelled.`)).toBeVisible();

    await expect(state(page)).toContainText("Cancelled");
    await expect(seen(page.getByText("This request was cancelled"))).toBeVisible();
    await expect(ended(page)).toContainText("The ministry now provides the licences centrally.");
    await expect(button(page, "Hand in")).toHaveCount(0);
    await expect(button(page, "More actions")).toHaveCount(0);
    await expect(quotes(page).getByRole("button", { name: "Add a quotation" })).toHaveCount(0);
  });

  test("a purchase is asked for from a case, and the case shows how far it is", async ({ page }) => {
    await signInFromStart(page, depot.officer.email);
    await page.goto(`${base}/cases/${depot.hotCase.id}`);
    await expect(heading(page, depot.hotCase.title)).toBeVisible();
    const card = seen(page.getByTestId("case-procurement"));
    await expect(card).toContainText("Nothing was asked to be bought for this case.");

    await card.getByRole("button", { name: "Ask for a purchase" }).click();
    const form = panel(page, "Write a request");
    await expect(form.getByTestId("request-case")).toContainText(depot.hotCase.caseNumber);
    await expect(form.getByTestId("request-case")).toContainText(depot.hotCase.title);
    await fillRequest(form, FOR_CASE, /^Repair or service/, depot.records.name, "Replace the compressor", "42,000");
    await form.getByRole("button", { name: "Save as a draft" }).click();
    await opened(page, FOR_CASE);

    await expect(facts(page)).toContainText("Came from case");
    await expect(facts(page)).toContainText(depot.hotCase.title);
    await facts(page).getByRole("link", { name: depot.hotCase.caseNumber }).click();
    await expect(heading(page, depot.hotCase.title)).toBeVisible();
    const asked = seen(page.getByTestId("case-request"));
    await expect(asked).toHaveCount(1);
    await expect(asked).toContainText(FOR_CASE);
    await expect(asked).toContainText("Draft");
    await expect(asked).toContainText("Rs. 42,000.00");
    await snap(page, "case-with-procurement");

    await asked.getByRole("link", { name: FOR_CASE }).click();
    await expect(heading(page, FOR_CASE)).toBeVisible();

    // The link can be taken off while it is a draft.
    await button(page, "Change the draft").click();
    const changing = panel(page, /^Change PR-/);
    await changing.getByRole("button", { name: `Take off ${depot.hotCase.caseNumber}` }).click();
    await expect(changing.getByTestId("request-case")).toHaveCount(0);
    await changing.getByRole("button", { name: "Cancel", exact: true }).click();
    await page.getByRole("alertdialog", { name: "Leave without saving?" }).getByRole("button", { name: "Leave without saving" }).click();
    await expect(facts(page)).toContainText(depot.hotCase.caseNumber);
  });

  test("a purchase is asked for from a piece of equipment", async ({ page }) => {
    await signInFromStart(page, depot.officer.email);
    await page.goto(`${base}/assets/${depot.ups.id}`);
    await expect(heading(page, depot.ups.description)).toBeVisible();
    await more(page, "Ask for a purchase for this");
    const form = panel(page, "Write a request");
    await expect(form.getByTestId("chosen-equipment")).toContainText(depot.ups.assetNumber);
    await fillRequest(form, FOR_ASSET, /^Equipment/, depot.records.name, "Battery pack RBC7", "28,500");
    await form.getByRole("button", { name: "Save as a draft" }).click();
    await opened(page, FOR_ASSET);

    await expect(facts(page)).toContainText("Equipment it is about");
    await expect(facts(page)).toContainText(depot.ups.assetNumber);
    await expect(facts(page)).toContainText(depot.ups.description);
    await facts(page).getByRole("link", { name: depot.ups.assetNumber }).click();
    await expect(heading(page, depot.ups.description)).toBeVisible();
  });

  test("a manager writes for their own department, and does not decide their own request", async ({ page }) => {
    await signInFromStart(page, depot.manager.email);
    await page.goto(`${base}/procurement`);
    await button(page, "Write a request").first().click();
    const form = panel(page, "Write a request");
    await expect(form.getByTestId("request-own-department")).toContainText(
      "It is written for the department you are placed in.",
    );
    await expect(form.getByLabel("For which department?")).toHaveCount(0);
    await fillRequest(form, OWN, /^Something else/, null, "Shelf label holders, box of 100", "3,200");
    await form.getByRole("button", { name: "Save as a draft" }).click();
    const own = await opened(page, OWN);
    await expect(facts(page)).toContainText(depot.records.name);

    await button(page, "Hand in").click();
    await question(page, `Hand in ${own.number}?`).getByRole("button", { name: "Hand it in" }).click();
    await expect(page.getByText(`${own.number} was handed in.`, { exact: false })).toBeVisible();
    await expect(state(page)).toContainText("Handed in");
    await expect(state(page)).not.toContainText("Your decision is needed");
    await expect(standing(page)).toContainText("You asked for this yourself, so somebody else decides it.");
    await expect(deciding(page)).toHaveCount(0);
    // It is theirs, so they may still take it back.
    await button(page, "More actions").click();
    await expect(page.getByRole("menuitem", { name: "Take it back to change it" })).toBeVisible();
    await page.keyboard.press("Escape");

    await page.goto(`${base}/procurement?view=mine`);
    await settled(page);
    await expect(view(page, "My requests")).toHaveAttribute("aria-pressed", "true");
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText(OWN);

    // Another department's request is not there for them, by any way in.
    await view(page, "All").click();
    await settled(page);
    await expect(rows(page).first()).toBeVisible();
    await expect(list(page)).not.toContainText(ORPHAN);
    await expect(list(page)).not.toContainText(NOTHING);
    await expect(seen(page.getByRole("combobox", { name: "Department" }))).toHaveCount(0);
    await page.goto(`${base}/procurement/${orphan.id}`);
    await expect(seen(page.getByRole("heading", { name: "We could not find that request" }))).toBeVisible();
    await expect(page.getByText(ORPHAN)).toHaveCount(0);
  });

  test("staff have no way into procurement", async ({ page }) => {
    await signInFromStart(page, depot.clerk.email);
    expect(await menuLabels(page)).not.toContain("Procurement");
    await expect(number(page, "procurement-deciding")).toHaveCount(0);

    await page.goto(`${base}/procurement`);
    await expect(seen(page.getByRole("heading", { name: "We could not find that page" }))).toBeVisible();
    await page.goto(request.url);
    await expect(seen(page.getByRole("heading", { name: "We could not find that page" }))).toBeVisible();
    await expect(page.getByText(TITLE)).toHaveCount(0);

    // Their own case has a request by now, and still shows nothing of it.
    await page.goto(`${base}/cases/${depot.hotCase.id}`);
    await expect(heading(page, depot.hotCase.title)).toBeVisible();
    await expect(seen(page.getByText(`${depot.clerk.displayName} reported this case`))).toBeVisible();
    await expect(page.getByTestId("case-procurement")).toHaveCount(0);
    await expect(page.getByText(FOR_CASE)).toHaveCount(0);

    for (const path of ["", `/${request.id}`, `/${request.id}/quotations`, `/${request.id}/timeline`]) {
      const answer = await page.request.get(`/api/v1${api}/procurement-requests${path}`);
      expect(answer.status(), `GET procurement-requests${path}`).toBe(403);
      expect((await answer.json()).code).toBe("auth.forbidden");
    }
  });

  test("another institution sees nothing of it", async ({ page }) => {
    // An administrator, with every permission there is, of another institution.
    await signInFromStart(page, seed.admin.email);
    for (const path of ["", `/${request.id}`, `/${request.id}/quotations`]) {
      const answer = await page.request.get(`/api/v1${api}/procurement-requests${path}`);
      expect([403, 404], `GET procurement-requests${path}`).toContain(answer.status());
      expect(await answer.text()).not.toContain(TITLE);
    }
    // Asked for under their own institution, the request does not exist.
    const own = await page.request.get(`/api/v1/institutions/${seed.institution.id}/procurement-requests/${request.id}`);
    expect(own.status()).toBe(404);
    expect((await own.json()).code).toBe("procurement.not-found");

    await page.goto(`/i/${seed.institution.id}/procurement/${request.id}`);
    await expect(seen(page.getByRole("heading", { name: "We could not find that request" }))).toBeVisible();
    await page.goto(`${base}/procurement`);
    await expect(page.getByRole("heading", { name: "This institution cannot be opened" })).toBeVisible();
    await page.goto(request.url);
    await expect(page.getByRole("heading", { name: "This institution cannot be opened" })).toBeVisible();
    await expect(page.getByText(TITLE)).toHaveCount(0);
  });
});
