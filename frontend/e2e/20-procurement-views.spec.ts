import { expect, test, type Browser, type Locator, type Page } from "@playwright/test";

import { panel, question, seriousProblems, signInFromStart, snap } from "./helpers";
import { prepareBuying, type Buying } from "./depot-data";
import { loadSeed } from "./seed";

const seed = loadSeed();
const depot = seed.depot;
const base = `/i/${depot.institution.id}`;

/** Pages that were left stay alive, hidden: "on the page" means on the part that can be seen. */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name, exact: true }));
const rows = (page: Page) => seen(page.getByTestId("procurement-row"));
const standing = (page: Page) => seen(page.getByTestId("procurement-standing"));
const timeline = (page: Page) => seen(page.getByTestId("timeline"));
const deciding = (page: Page) => seen(page.getByTestId("decision-box"));
const quotes = (page: Page) => seen(page.getByTestId("quotations"));
const quote = (page: Page, supplier: string) => seen(page.getByTestId("quotation")).filter({ hasText: supplier });
const list = (page: Page) => seen(page.getByRole("region", { name: "Procurement" }));

/** Closes a form without saving. Where something was typed, leaving asks first. */
async function cancel(form: Locator, typed = false) {
  await form.getByRole("button", { name: "Cancel", exact: true }).click();
  if (typed) {
    const leaving = form.page().getByRole("alertdialog", { name: "Leave without saving?" });
    await leaving.getByRole("button", { name: "Leave without saving" }).click();
  }
  await expect(form).toBeHidden();
}

async function open(page: Page, request: { id: string; title: string }) {
  await page.goto(`${base}/procurement/${request.id}`);
  await expect(heading(page, request.title)).toBeVisible();
  await expect(timeline(page).locator("li").first()).toBeVisible();
}

/** Made once, by whichever test comes first, through the IT Officer signed in on its page. */
let buying: Buying | undefined;
async function prepared(page: Page, browser: Browser): Promise<Buying> {
  buying ??= await prepareBuying(page, browser, seed, "views");
  return buying;
}

test.describe.configure({ mode: "serial" });

test.describe("the screens for procurement are usable by everyone", () => {
  for (const colorScheme of ["light", "dark"] as const) {
    test(`no serious accessibility problems for those who look after procurement (${colorScheme})`, async ({
      page,
      browser,
    }) => {
      test.setTimeout(300_000);
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, depot.officer.email);
      const { gathering, empty, arrived, cheapest, recommended } = await prepared(page, browser);

      await page.goto(base);
      await expect(seen(page.getByTestId("number-procurement-to-order"))).not.toHaveText("");
      expect(await seriousProblems(page), "home with procurement counted").toEqual([]);

      await page.goto(`${base}/procurement`);
      await expect(rows(page).first()).toBeVisible();
      await button(page, /More filters/).click();
      await expect(seen(page.getByRole("combobox", { name: "Department" }))).toBeVisible();
      await expect(list(page)).toHaveAttribute("aria-busy", "false");
      expect(await seriousProblems(page), "open requests, with the filters").toEqual([]);
      await snap(page, `procurement-list-${colorScheme}`);
      await seen(page.getByRole("searchbox", { name: "Find a request" })).fill("nothing is called this");
      await expect(seen(page.getByText("No request matches"))).toBeVisible();
      expect(await seriousProblems(page), "requests, nothing found").toEqual([]);

      await button(page, "Write a request").first().click();
      const form = panel(page, "Write a request");
      await form.getByTestId("request-item").first().getByLabel("What", { exact: true }).fill("Receipt printer");
      await form.getByTestId("request-item").first().getByLabel("How many").fill("none");
      await form.getByRole("button", { name: "Save as a draft" }).click();
      await expect(form.getByText("Choose what kind of purchase it is.")).toBeVisible();
      await expect(form.getByText("Enter a whole number, 1 or more.")).toBeVisible();
      await expect(form.getByText("Enter the estimated price of one.", { exact: false })).toBeVisible();
      expect(await seriousProblems(page), "request form with errors").toEqual([]);
      await snap(page, `procurement-form-errors-${colorScheme}`);
      await cancel(form, true);

      // A draft with its quotations: the recommended, the cheapest and a withdrawn one.
      await open(page, gathering);
      await expect(seen(page.getByTestId("quotation"))).toHaveCount(3);
      await expect(quote(page, cheapest)).toContainText("Cheapest");
      await quote(page, recommended).getByRole("button", { name: "Scanned copies (0)" }).click();
      await expect(quote(page, recommended)).toContainText("No scanned copy yet.");
      expect(await seriousProblems(page), "draft with quotations").toEqual([]);
      await snap(page, `procurement-draft-${colorScheme}`);

      await quote(page, cheapest).getByRole("button", { name: `Recommend this one: ${cheapest}` }).click();
      const recommending = question(page, `Recommend the quotation of ${cheapest}?`);
      await expect(recommending).toContainText("This one is the cheapest.");
      expect(await seriousProblems(page), "recommending a quotation").toEqual([]);
      await recommending.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(recommending).toBeHidden();

      await quotes(page).getByRole("button", { name: "Add a quotation" }).click();
      const adding = panel(page, "Add a quotation");
      await adding.getByRole("button", { name: "Add the quotation" }).click();
      await expect(adding.getByText("Say which supplier it is from.")).toBeVisible();
      expect(await seriousProblems(page), "quotation form with errors").toEqual([]);
      await snap(page, `procurement-quotation-errors-${colorScheme}`);
      await cancel(adding);

      await seen(page.getByRole("button", { name: `Actions for ${cheapest}`, exact: true })).click();
      await expect(page.getByRole("menuitem", { name: "Withdraw" })).toBeVisible();
      expect(await seriousProblems(page), "what can be done with a quotation").toEqual([]);
      await page.keyboard.press("Escape");

      await button(page, "More actions").click();
      await expect(page.getByRole("menuitem", { name: "Cancel the request" })).toBeVisible();
      expect(await seriousProblems(page), "further actions of a request").toEqual([]);
      await page.getByRole("menuitem", { name: "Cancel the request" }).click();
      const cancelling = question(page, `Cancel ${gathering.number}?`);
      await expect(cancelling.getByLabel("Why is it cancelled?")).toBeVisible();
      expect(await seriousProblems(page), "cancelling a request").toEqual([]);
      // Two buttons that both say "cancel" would leave a person guessing: the way out says what it keeps.
      await expect(cancelling.getByRole("button", { name: "Cancel", exact: true })).toHaveCount(0);
      await cancelling.getByRole("button", { name: "Keep the request", exact: true }).click();
      await expect(cancelling).toBeHidden();

      await button(page, "Hand in").click();
      const handing = question(page, `Hand in ${gathering.number}?`);
      await expect(handing.getByLabel("Anything to add?")).toBeVisible();
      expect(await seriousProblems(page), "handing in").toEqual([]);
      await handing.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(handing).toBeHidden();

      await button(page, "Change the draft").click();
      const changing = panel(page, `Change ${gathering.number}`);
      await expect(changing.getByTestId("request-item")).toHaveCount(2);
      await expect(changing.getByTestId("request-total")).toHaveText("Rs. 86,002.00");
      expect(await seriousProblems(page), "changing a draft").toEqual([]);
      await snap(page, `procurement-form-${colorScheme}`);
      await cancel(changing);

      // One that asks for nothing yet says why it cannot be handed in.
      await open(page, empty);
      await expect(seen(page.getByTestId("hand-in-blocked"))).toBeVisible();
      expect(await seriousProblems(page), "draft that asks for nothing").toEqual([]);

      // To be ordered, on order and late, arrived, and rejected.
      await open(page, depot.approved);
      await button(page, "Record the order").click();
      const ordering = panel(page, `Record the order for ${depot.approved.requestNumber}`);
      await ordering.getByRole("button", { name: "Record the order" }).click();
      await expect(ordering.getByText("Enter the order number.")).toBeVisible();
      expect(await seriousProblems(page), "order form with an error").toEqual([]);
      await snap(page, `procurement-order-errors-${colorScheme}`);
      await cancel(ordering);

      await open(page, depot.late);
      await expect(standing(page)).toContainText("It should have arrived by now.");
      expect(await seriousProblems(page), "request that is late").toEqual([]);
      await snap(page, `procurement-late-${colorScheme}`);
      await button(page, "Record that it arrived").click();
      const receiving = panel(page, `Record that ${depot.late.requestNumber} arrived`);
      await expect(receiving.getByLabel("Arrived on")).toBeVisible();
      expect(await seriousProblems(page), "recording that it arrived").toEqual([]);
      await cancel(receiving);

      await open(page, arrived);
      await expect(seen(page.getByTestId("procurement-item-entered"))).toHaveText("1 of 2 entered in the asset register");
      await expect(seen(page.getByTestId("registered-asset"))).toHaveCount(1);
      expect(await seriousProblems(page), "request that arrived").toEqual([]);
      await snap(page, `procurement-arrived-${colorScheme}`);
      await seen(page.getByRole("button", { name: /^Enter in the asset register/ })).click();
      const entering = panel(page, "Enter in the asset register");
      await entering.getByRole("button", { name: "Enter it" }).click();
      await expect(entering.getByText("Choose where it is kept.")).toBeVisible();
      expect(await seriousProblems(page), "register form with errors").toEqual([]);
      await snap(page, `procurement-register-errors-${colorScheme}`);
      await cancel(entering);
      await button(page, "Close").click();
      const closing = question(page, `Close ${arrived.number}?`);
      await expect(closing).toContainText("1 of 2 pieces are not in the asset register.");
      expect(await seriousProblems(page), "closing a request").toEqual([]);
      await closing.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(closing).toBeHidden();

      await open(page, depot.rejected);
      await expect(seen(page.getByTestId("procurement-ended"))).toBeVisible();
      expect(await seriousProblems(page), "request that was rejected").toEqual([]);
      await snap(page, `procurement-rejected-${colorScheme}`);

      await page.goto(`${base}/procurement/${depot.institution.id}`);
      await expect(page.getByRole("heading", { name: "We could not find that request" })).toBeVisible();
      expect(await seriousProblems(page), "request that is not there").toEqual([]);

      await page.goto(`${base}/cases/${depot.hotCase.id}`);
      await expect(seen(page.getByTestId("case-procurement"))).toBeVisible();
      await expect(seen(page.getByTestId("case-procurement")).getByRole("status")).toHaveCount(0);
      expect(await seriousProblems(page), "case with its procurement requests").toEqual([]);
    });

    test(`no serious accessibility problems for whoever decides (${colorScheme})`, async ({ page, browser }) => {
      test.setTimeout(240_000);
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, depot.officer.email);
      const made = await prepared(page, browser);

      const context = await browser.newContext({ colorScheme });
      const theirs = await context.newPage();
      try {
        await signInFromStart(theirs, depot.admin.email);
        await expect(seen(theirs.getByTestId("number-procurement-deciding"))).not.toHaveText("");
        expect(await seriousProblems(theirs), "home of an approver").toEqual([]);
        await snap(theirs, `home-approver-${colorScheme}`);

        await seen(theirs.getByTestId("number-procurement-deciding")).click();
        await expect(seen(theirs.getByTestId("your-turn")).first()).toBeVisible();
        await expect(list(theirs)).toHaveAttribute("aria-busy", "false");
        expect(await seriousProblems(theirs), "requests waiting for a decision").toEqual([]);
        await snap(theirs, `procurement-deciding-${colorScheme}`);

        await open(theirs, made.deciding);
        await expect(seen(theirs.getByTestId("decision-on"))).toContainText(made.recommended);
        await expect(deciding(theirs)).toContainText("That is not the cheapest quotation.");
        expect(await seriousProblems(theirs), "request waiting for the final approval").toEqual([]);
        await snap(theirs, `procurement-decision-${colorScheme}`);

        await deciding(theirs).getByRole("button", { name: "Approve", exact: true }).click();
        const approving = question(theirs, `Approve ${made.deciding.number}?`);
        await expect(approving.getByLabel("Anything to add?")).toBeVisible();
        expect(await seriousProblems(theirs), "approving").toEqual([]);
        await approving.getByRole("button", { name: "Cancel", exact: true }).click();
        await expect(approving).toBeHidden();

        await deciding(theirs).getByRole("button", { name: "Reject", exact: true }).click();
        const rejecting = question(theirs, `Reject ${made.deciding.number}?`);
        await rejecting.getByRole("button", { name: "Reject it" }).click();
        await expect(rejecting.getByText("Please say why. The reason is kept on record.")).toBeVisible();
        expect(await seriousProblems(theirs), "rejecting, with the reason missing").toEqual([]);
        await snap(theirs, `procurement-reject-${colorScheme}`);
        await rejecting.getByRole("button", { name: "Cancel", exact: true }).click();
        await expect(rejecting).toBeHidden();

        // When it cannot be approved, the button is off and says why, to a screen reader too.
        await open(theirs, made.blocked);
        await expect(seen(theirs.getByTestId("decision-blocked"))).toBeVisible();
        const approve = deciding(theirs).getByRole("button", { name: "Approve", exact: true });
        await expect(approve).toBeDisabled();
        await expect(approve).toHaveAccessibleDescription(/no quotation is recommended/);
        expect(await seriousProblems(theirs), "request that cannot be approved yet").toEqual([]);
        await snap(theirs, `procurement-decision-blocked-${colorScheme}`);
      } finally {
        await context.close();
      }
    });
  }

  test("the keyboard alone writes rows, hands in and recommends, and the focus returns", async ({ page, browser }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, depot.officer.email);
    const { gathering, empty, cheapest } = await prepared(page, browser);

    // A row of the list is a link: Enter opens it.
    await page.goto(`${base}/procurement?view=all`);
    const row = rows(page).filter({ hasText: gathering.title });
    await row.focus();
    await page.keyboard.press("Enter");
    await expect(heading(page, gathering.title)).toBeVisible();

    // The form opens on its first field, and Tab stays inside it.
    const change = button(page, "Change the draft");
    await change.focus();
    await page.keyboard.press("Enter");
    const form = panel(page, `Change ${gathering.number}`);
    await expect(form.getByLabel("What is needed?")).toBeFocused();
    for (let presses = 0; presses < 12; presses++) {
      await page.keyboard.press("Tab");
    }
    expect(await form.evaluate((element) => element.contains(document.activeElement))).toBe(true);

    // A new row is ready to be typed in, and the total follows.
    await form.getByRole("button", { name: "Add a row" }).focus();
    await page.keyboard.press("Enter");
    await expect(form.getByTestId("request-item")).toHaveCount(3);
    const added = form.getByTestId("request-item").nth(2);
    await expect(added.getByLabel("What", { exact: true })).toBeFocused();
    await page.keyboard.type("Ribbon cartridges");
    await page.keyboard.press("Tab");
    await expect(added.getByLabel("How many")).toBeFocused();
    await page.keyboard.press("Tab");
    await expect(added.getByLabel("Estimated price each (Rs)")).toBeFocused();
    await page.keyboard.type("998");
    await expect(form.getByTestId("request-total")).toHaveText("Rs. 87,000.00");
    await form.getByRole("button", { name: "Remove row 3" }).focus();
    await page.keyboard.press("Enter");
    await expect(form.getByTestId("request-item")).toHaveCount(2);
    await expect(form.getByTestId("request-total")).toHaveText("Rs. 86,002.00");
    // The focus is not lost with the row that went.
    expect(await form.evaluate((element) => element.contains(document.activeElement))).toBe(true);

    // The draft is as it was again, so Escape closes the form without asking.
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();
    await expect(page.getByRole("alertdialog", { name: "Leave without saving?" })).toHaveCount(0);
    await expect(change).toBeFocused();

    // Once something really is different, leaving asks first.
    await page.keyboard.press("Enter");
    await expect(form.getByLabel("What is needed?")).toBeFocused();
    await page.keyboard.type(" and spare rolls");
    await page.keyboard.press("Escape");
    const leaving = page.getByRole("alertdialog", { name: "Leave without saving?" });
    await expect(leaving).toBeVisible();
    await leaving.getByRole("button", { name: "Leave without saving" }).focus();
    await page.keyboard.press("Enter");
    await expect(form).toBeHidden();
    await expect(change).toBeFocused();
    await expect(heading(page, gathering.title)).toBeVisible();

    // Handing in asks first; Escape leaves it as it was.
    const handIn = button(page, "Hand in");
    await handIn.focus();
    await page.keyboard.press("Enter");
    const handing = question(page, `Hand in ${gathering.number}?`);
    await expect(handing).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(handing).toBeHidden();
    await expect(handIn).toBeFocused();
    await expect(seen(page.getByTestId("procurement-state"))).toContainText("Draft");

    // The menu of further actions opens and closes by keyboard.
    const more = button(page, "More actions");
    await more.focus();
    await page.keyboard.press("Enter");
    await expect(page.getByRole("menuitem", { name: "Cancel the request" })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(page.getByRole("menuitem", { name: "Cancel the request" })).toBeHidden();
    await expect(more).toBeFocused();

    // A quotation is recommended without touching the mouse.
    const recommend = quote(page, cheapest).getByRole("button", { name: `Recommend this one: ${cheapest}` });
    await recommend.focus();
    await page.keyboard.press("Enter");
    const recommending = question(page, `Recommend the quotation of ${cheapest}?`);
    await expect(recommending).toBeVisible();
    await recommending.getByRole("button", { name: "Recommend it" }).focus();
    await page.keyboard.press("Enter");
    await expect(page.getByText(`The quotation of ${cheapest} is now the recommended one.`)).toBeVisible();
    await expect(quote(page, cheapest)).toHaveAttribute("data-recommended", "true");

    // The scanned copies open and close in place.
    const scans = quote(page, cheapest).getByRole("button", { name: "Scanned copies (0)" });
    await scans.focus();
    await page.keyboard.press("Enter");
    await expect(scans).toHaveAttribute("aria-expanded", "true");
    await expect(quote(page, cheapest)).toContainText("No scanned copy yet.");
    await page.keyboard.press("Enter");
    await expect(scans).toHaveAttribute("aria-expanded", "false");

    // A step that is switched off says why to a screen reader too.
    await open(page, empty);
    await expect(button(page, "Hand in")).toBeDisabled();
    await expect(button(page, "Hand in")).toHaveAccessibleDescription(/Add at least one row/);
  });
});
