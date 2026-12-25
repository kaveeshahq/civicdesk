import { expect, test, type Locator, type Page } from "@playwright/test";

import { callApi, panel, question, seriousProblems, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();
const post = seed.post;
const base = `/i/${post.institution.id}`;
const api = `/institutions/${post.institution.id}`;

/** Pages that were left stay alive, hidden: "on the page" means on the part that can be seen. */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name }));
const letterRows = (page: Page) => seen(page.getByTestId("letter-row"));
const transferRows = (page: Page) => seen(page.getByTestId("transfer-row"));
const fileRows = (page: Page) => seen(page.getByTestId("file-row"));
const fileInput = (page: Page) => seen(page.getByTestId("file-drop")).getByTestId("file-input");
const where = (page: Page) => seen(page.getByTestId("whereabouts"));

const todayIso = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Colombo" }).format(new Date());

const PDF = Buffer.from(
  "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n" +
    "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 200]>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n",
);
const PNG = Buffer.from(
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==",
  "base64",
);

interface Made {
  id: string;
}

/** A letter that is still to be sent, and one that came in and belongs to the repair. */
async function someLetters(page: Page, mark: string) {
  const outgoing = await callApi<Made>(page, "POST", `${api}/letters`, {
    direction: "OUTGOING",
    referenceNumber: `DS/IT/${mark}`,
    subject: `Covering letter for a repair (${mark})`,
    letterDate: todayIso,
    correspondent: "Director (IT), Head Office",
  });
  const incoming = await callApi<Made>(page, "POST", `${api}/letters`, {
    direction: "INCOMING",
    subject: `Request to repair a desktop computer (${mark})`,
    letterDate: todayIso,
    receivedOn: todayIso,
    correspondent: "Officer in Charge, Kandy District Office",
    deliveryMethod: "POST",
    summary: "Asks head office to repair the desktop computer of the accounts clerk.",
  });
  await callApi(page, "PUT", `${api}/letters/${incoming.id}/cases/${post.repair.id}`);
  return { outgoing, incoming };
}

/** A transfer that is waiting to leave for a place outside. */
function someTransfer(page: Page, mark: string) {
  return callApi<Made>(page, "POST", `${api}/transfers`, {
    itemDescription: `Laser printer, HP LaserJet (${mark})`,
    itemIdentifier: "VNC3R12345",
    accessories: "Power cable",
    reason: "Fuser unit to be replaced by the supplier.",
    from: { locationId: post.headOffice.id },
    to: { place: "Print Care Ltd, Colombo 03" },
    caseId: post.repair.id,
  });
}

test.describe.configure({ mode: "serial" });

test.describe("the screens for letters and transfers are usable by everyone", () => {
  for (const colorScheme of ["light", "dark"] as const) {
    test(`no serious accessibility problems in the register and its forms (${colorScheme})`, async ({ page }) => {
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, post.officer.email);
      const mark = `${colorScheme} ${seed.tag}`;
      const made = await someLetters(page, mark);

      await page.goto(`${base}/letters`);
      await expect(letterRows(page).first()).toBeVisible();
      await button(page, "More filters").click();
      await expect(seen(page.getByLabel("Dated from"))).toBeVisible();
      expect(await seriousProblems(page), "letters list with its filters").toEqual([]);
      await snap(page, `letters-list-${colorScheme}`);

      await button(page, "Enter a letter").first().click();
      const form = panel(page, "Enter a letter");
      await form.getByRole("button", { name: "Enter letter" }).click();
      await expect(form.getByText("Choose whether the letter came in or is going out.")).toBeVisible();
      expect(await seriousProblems(page), "letter form before the first answer").toEqual([]);
      await form.getByRole("radio", { name: "It is going out" }).check();
      await form.getByRole("button", { name: "Enter letter" }).click();
      await expect(form.getByText("Enter the subject of the letter.")).toBeVisible();
      expect(await seriousProblems(page), "letter form with errors").toEqual([]);
      await snap(page, `letter-form-errors-${colorScheme}`);
      await form.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(form).toBeHidden();

      // A letter that is still to be sent, with its warning and its next step.
      await page.goto(`${base}/letters/${made.outgoing.id}`);
      await expect(heading(page, /Covering letter for a repair/)).toBeVisible();
      await expect(seen(page.getByTestId("record-history"))).toBeVisible();
      expect(await seriousProblems(page), "letter to be sent").toEqual([]);
      await snap(page, `letter-to-send-${colorScheme}`);

      await button(page, "Record that it was sent").click();
      const sending = panel(page, /Record that OUT-.* was sent/);
      await sending.getByRole("button", { name: "Record as sent" }).click();
      await expect(sending.getByText("Choose how the letter was sent.")).toBeVisible();
      expect(await seriousProblems(page), "recording that a letter was sent").toEqual([]);
      await sending.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(sending).toBeHidden();

      await button(page, "More actions").click();
      await expect(page.getByRole("menuitem", { name: "Withdraw entry" })).toBeVisible();
      expect(await seriousProblems(page), "further actions of a letter").toEqual([]);
      await page.keyboard.press("Escape");

      await seen(page.getByTestId("letter-cases")).getByRole("button", { name: "Link to a case" }).click();
      const picker = page.getByRole("dialog", { name: /Which case is OUT-.* about\?/ });
      await picker.getByLabel("Find a case").fill("will not start");
      await expect(picker.getByRole("button", { name: new RegExp(post.repair.caseNumber) })).toBeVisible();
      expect(await seriousProblems(page), "finding a case").toEqual([]);
      await snap(page, `case-picker-${colorScheme}`);
      await picker.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(picker).toBeHidden();

      // Files: one to read, one withdrawn, one refused.
      await page.goto(`${base}/letters/${made.incoming.id}`);
      await expect(heading(page, /Request to repair a desktop computer/)).toBeVisible();
      await fileInput(page).setInputFiles([
        { name: "request-letter.pdf", mimeType: "application/pdf", buffer: PDF },
        { name: "stamp.png", mimeType: "image/png", buffer: PNG },
        { name: "notes.txt", mimeType: "text/plain", buffer: Buffer.from("not a scan") },
      ]);
      await expect(fileRows(page)).toHaveCount(2);
      await page.getByRole("button", { name: "Actions for request-letter.pdf", exact: true }).click();
      await page.getByRole("menuitem", { name: "Withdraw" }).click();
      const withdrawing = question(page, "Withdraw request-letter.pdf?");
      await withdrawing.getByLabel("Why is it withdrawn?").fill("The wrong scan.");
      expect(await seriousProblems(page), "withdrawing a file").toEqual([]);
      await withdrawing.getByRole("button", { name: "Withdraw the file" }).click();
      await expect(withdrawing).toBeHidden();
      await expect(fileRows(page).filter({ hasText: "request-letter.pdf" })).toHaveAttribute("data-withdrawn", "true");
      // Wait for the passing notes to go, so what is checked is the page itself.
      await expect(page.locator("[data-sonner-toast]")).toHaveCount(0);
      expect(await seriousProblems(page), "letter with files, one withdrawn, one refused").toEqual([]);
      await snap(page, `letter-files-${colorScheme}`);

      await button(page, "Open stamp.png").click();
      const viewer = page.getByRole("dialog", { name: "stamp.png" });
      await expect(viewer.getByRole("img", { name: "stamp.png" })).toBeVisible();
      expect(await seriousProblems(page), "a file open on screen").toEqual([]);
      await viewer.getByRole("button", { name: "Close" }).click();
      await expect(viewer).toBeHidden();

      // A withdrawn entry.
      await callApi(page, "POST", `${api}/letters/${made.outgoing.id}/withdraw`, { reason: "Entered twice." });
      await page.goto(`${base}/letters/${made.outgoing.id}`);
      await expect(page.getByText("This entry was withdrawn", { exact: true })).toBeVisible();
      expect(await seriousProblems(page), "withdrawn letter").toEqual([]);
    });

    test(`no serious accessibility problems where equipment is followed (${colorScheme})`, async ({ page }) => {
      await page.emulateMedia({ colorScheme });
      await signInFromStart(page, post.officer.email);
      const mark = `${colorScheme} ${seed.tag}`;
      const made = await someTransfer(page, mark);

      await expect(page.getByTestId("number-transfers-waiting")).not.toHaveText("");
      await expect(page.getByTestId("number-open")).not.toHaveText("");
      expect(await seriousProblems(page), "home of IT staff with equipment on the move").toEqual([]);
      await snap(page, `home-officer-transfers-${colorScheme}`);

      await page.goto(`${base}/transfers`);
      await expect(transferRows(page).first()).toBeVisible();
      expect(await seriousProblems(page), "transfers list").toEqual([]);
      await snap(page, `transfers-list-${colorScheme}`);

      await button(page, "Ask for a transfer").first().click();
      const form = panel(page, "Ask for a transfer");
      await form.getByRole("group", { name: "Where is it going?" }).getByRole("radio", { name: "Somewhere outside" }).check();
      await form.getByRole("button", { name: "Ask for transfer" }).click();
      await expect(form.getByText("Say why it is being moved.")).toBeVisible();
      await expect(form.getByText("Say where that is.")).toBeVisible();
      expect(await seriousProblems(page), "transfer form with errors").toEqual([]);
      await snap(page, `transfer-form-errors-${colorScheme}`);
      await form.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(form).toBeHidden();

      await page.goto(`${base}/transfers/${made.id}`);
      await expect(heading(page, /Laser printer/)).toBeVisible();
      await expect(seen(page.getByTestId("record-history"))).toBeVisible();
      expect(await seriousProblems(page), "transfer waiting to leave").toEqual([]);
      await snap(page, `transfer-waiting-${colorScheme}`);

      await button(page, "Record that it left").click();
      const leaving = panel(page, /Record that TR-.* left/);
      await leaving.getByRole("button", { name: "Record as left" }).click();
      await expect(leaving.getByText("Enter who handed it over.")).toBeVisible();
      expect(await seriousProblems(page), "recording that it left").toEqual([]);
      await leaving.getByLabel("Who handed it over?").fill("N. Silva (IT unit)");
      await leaving.getByLabel("Who or what is carrying it?").fill("Courier");
      await leaving.getByRole("button", { name: "Record as left" }).click();
      await expect(leaving).toBeHidden();
      await expect(where(page)).toContainText("On its way from");
      await expect(page.locator("[data-sonner-toast]")).toHaveCount(0);
      expect(await seriousProblems(page), "transfer on the way").toEqual([]);
      await snap(page, `transfer-on-the-way-${colorScheme}`);

      await button(page, "More actions").click();
      await expect(page.getByRole("menuitem", { name: "Withdraw transfer" })).toBeVisible();
      expect(await seriousProblems(page), "further actions of a transfer").toEqual([]);
      await page.getByRole("menuitem", { name: "Correct details" }).click();
      const correcting = panel(page, /Correct TR-/);
      await expect(correcting.getByTestId("route-fixed")).toBeVisible();
      expect(await seriousProblems(page), "correcting a transfer whose route is fixed").toEqual([]);
      await correcting.getByRole("button", { name: "Cancel", exact: true }).click();
      await expect(correcting).toBeHidden();

      // The case, with what belongs to it.
      await page.goto(`${base}/cases/${post.repair.id}`);
      await expect(seen(page.getByTestId("case-transfers")).getByTestId("case-transfer").first()).toBeVisible();
      await expect(seen(page.getByTestId("case-history"))).toBeVisible();
      expect(await seriousProblems(page), "case with its letters and transfers").toEqual([]);
      await snap(page, `case-letters-transfers-${colorScheme}`);

      // A transfer that was called off after all.
      const calledOff = await someTransfer(page, `called off ${mark}`);
      await callApi(page, "POST", `${api}/transfers/${calledOff.id}/cancel`, { reason: "Repaired on site." });
      await page.goto(`${base}/transfers/${calledOff.id}`);
      await expect(page.getByText("This transfer was cancelled", { exact: true })).toBeVisible();
      expect(await seriousProblems(page), "cancelled transfer").toEqual([]);
    });
  }

  test("the keyboard alone enters a letter, and closing a form or a question puts the focus back", async ({ page }) => {
    await signInFromStart(page, post.officer.email);
    await page.goto(`${base}/letters`);
    await expect(heading(page, "Letters")).toBeVisible();

    const enter = button(page, "Enter a letter").first();
    await enter.focus();
    await page.keyboard.press("Enter");
    const form = panel(page, "Enter a letter");
    await expect(form).toBeVisible();
    // Tab goes round inside the form: nothing behind it can be reached by accident.
    for (let presses = 0; presses < 12; presses++) {
      await page.keyboard.press("Tab");
    }
    expect(await form.evaluate((element) => element.contains(document.activeElement))).toBe(true);
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();
    await expect(enter).toBeFocused();

    // The whole entry, without touching the mouse.
    const subject = `Entered by keyboard (${seed.tag})`;
    await page.keyboard.press("Enter");
    await expect(form).toBeVisible();
    await form.getByRole("radio", { name: "It came in" }).focus();
    await page.keyboard.press("Space");
    await expect(form.getByRole("radio", { name: "It came in" })).toBeChecked();
    // The arrow keys move between the two ways, as in any group of choices.
    await page.keyboard.press("ArrowDown");
    await expect(form.getByRole("radio", { name: "It is going out" })).toBeChecked();
    await page.keyboard.press("ArrowUp");
    await expect(form.getByRole("radio", { name: "It came in" })).toBeChecked();
    await page.keyboard.press("Tab");
    await expect(form.getByLabel("Subject")).toBeFocused();
    await page.keyboard.type(subject);
    await page.keyboard.press("Tab");
    await expect(form.getByLabel("Reference number")).toBeFocused();
    await page.keyboard.press("Tab");
    await expect(form.getByLabel("Who is it from?")).toBeFocused();
    await page.keyboard.type("Divisional Secretary, Gampola");
    await form.getByRole("button", { name: "Enter letter" }).focus();
    await page.keyboard.press("Enter");
    await expect(heading(page, subject)).toBeVisible();
    const number = (await seen(page.getByText(/^IN-\d{4}-\d{4,}$/)).first().innerText()).trim();

    // A file opens with Enter, and Escape leaves the person where they were.
    await fileInput(page).setInputFiles({ name: "scan.png", mimeType: "image/png", buffer: PNG });
    const open = button(page, "Open scan.png");
    await open.focus();
    await page.keyboard.press("Enter");
    const viewer = page.getByRole("dialog", { name: "scan.png" });
    await expect(viewer.getByRole("img", { name: "scan.png" })).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(viewer).toBeHidden();
    await expect(open).toBeFocused();

    // Finding a case: typing starts at once, and picking is one Tab and Enter away.
    const link = seen(page.getByTestId("letter-cases")).getByRole("button", { name: "Link to a case" });
    await link.focus();
    await page.keyboard.press("Enter");
    const picker = page.getByRole("dialog", { name: `Which case is ${number} about?` });
    await expect(picker.getByLabel("Find a case")).toBeFocused();
    await page.keyboard.press("Escape");
    await expect(picker).toBeHidden();
    await expect(link).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(picker.getByLabel("Find a case")).toBeFocused();
    await page.keyboard.type("will not start");
    const choice = picker.getByRole("button", { name: new RegExp(post.repair.caseNumber) });
    await expect(choice).toBeVisible();
    await page.keyboard.press("Tab");
    await expect(choice).toBeFocused();
    await page.keyboard.press("Enter");
    await expect(picker).toBeHidden();
    await expect(seen(page.getByTestId("letter-cases")).getByTestId("case-ref")).toContainText(post.repair.caseNumber);

    // The further actions, and a question answered with Escape.
    const more = button(page, "More actions");
    await more.focus();
    await page.keyboard.press("Enter");
    await expect(page.getByRole("menuitem").first()).toBeFocused();
    await page.keyboard.press("End");
    await expect(page.getByRole("menuitem", { name: "Withdraw entry" })).toBeFocused();
    await page.keyboard.press("Enter");
    const withdrawing = question(page, `Withdraw ${number}?`);
    await expect(withdrawing.getByLabel("Why is it withdrawn?")).toBeFocused();
    await page.keyboard.press("Escape");
    await expect(withdrawing).toBeHidden();
    await expect(more).toBeFocused();

    // In the list, a letter is a link: Enter opens it.
    await page.goto(`${base}/letters`);
    const row = letterRows(page).filter({ hasText: subject });
    await row.focus();
    await page.keyboard.press("Enter");
    await expect(heading(page, subject)).toBeVisible();
  });

  test("the keyboard alone asks for a transfer and records that it left", async ({ page }) => {
    await signInFromStart(page, post.officer.email);
    await page.goto(`${base}/transfers`);
    await expect(heading(page, "Equipment transfers")).toBeVisible();

    const ask = button(page, "Ask for a transfer").first();
    await ask.focus();
    await page.keyboard.press("Enter");
    const form = panel(page, "Ask for a transfer");
    await expect(form).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(form).toBeHidden();
    await expect(ask).toBeFocused();

    const item = `Network switch, 24 port (${seed.tag})`;
    await page.keyboard.press("Enter");
    await form.getByLabel("What is it?").focus();
    await page.keyboard.type(item);
    await form.getByLabel("Why is it being moved?").focus();
    await page.keyboard.type("To replace the faulty switch at the district office.");
    const from = form.getByRole("group", { name: "Where is it now?" });
    const to = form.getByRole("group", { name: "Where is it going?" });
    await from.getByRole("combobox", { name: "Location" }).focus();
    await from.getByRole("combobox", { name: "Location" }).selectOption({ label: post.headOffice.name });
    // The arrow keys switch an end between one of our locations and somewhere outside.
    await to.getByRole("radio", { name: "One of our locations" }).focus();
    await page.keyboard.press("ArrowRight");
    await expect(to.getByRole("radio", { name: "Somewhere outside" })).toBeChecked();
    await expect(to.getByLabel("Name of the place")).toBeVisible();
    await page.keyboard.press("ArrowLeft");
    await expect(to.getByRole("radio", { name: "One of our locations" })).toBeChecked();
    await to.getByRole("combobox", { name: "Location" }).selectOption({ label: post.branch.name });
    await form.getByRole("button", { name: "Ask for transfer" }).focus();
    await page.keyboard.press("Enter");
    await expect(heading(page, item)).toBeVisible();
    const number = (await seen(page.getByText(/^TR-\d{4}-\d{4,}$/)).first().innerText()).trim();

    // The next step is a button; its form opens on the first thing to fill in or check.
    const leave = button(page, "Record that it left");
    await leave.focus();
    await page.keyboard.press("Enter");
    const leaving = panel(page, `Record that ${number} left`);
    await expect(leaving).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(leaving).toBeHidden();
    await expect(leave).toBeFocused();
    await page.keyboard.press("Enter");
    await leaving.getByLabel("Who handed it over?").focus();
    await page.keyboard.type("N. Silva (IT unit)");
    await page.keyboard.press("Enter");
    await expect(leaving).toBeHidden();
    await expect(where(page)).toContainText("On its way from");

    // In the list, a transfer is a link: Enter opens it.
    await page.goto(`${base}/transfers?view=onTheWay`);
    const row = transferRows(page).filter({ hasText: item });
    await row.focus();
    await page.keyboard.press("Enter");
    await expect(heading(page, item)).toBeVisible();
  });
});
