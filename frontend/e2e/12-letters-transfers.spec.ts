import { expect, test, type Browser, type Locator, type Page } from "@playwright/test";

import { panel, question, rowAction, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();
const post = seed.post;
const base = `/i/${post.institution.id}`;
const caseUrl = `${base}/cases/${post.repair.id}`;

/**
 * A page that was left stays alive, hidden, so that coming back is instant. Whatever is
 * looked for on "the page" therefore means: on the part of it that can be seen.
 */
const seen = (locator: Locator) => locator.filter({ visible: true });
const heading = (page: Page, name: string | RegExp) => seen(page.getByRole("heading", { level: 1, name }));
const button = (page: Page, name: string | RegExp) => seen(page.getByRole("button", { name }));
const view = (page: Page, name: string) => seen(page.getByRole("group", { name: "Show" })).getByRole("button", { name, exact: true });
const letterRows = (page: Page) => seen(page.getByTestId("letter-row"));
const letterState = (page: Page) => seen(page.getByTestId("letter-state"));
const letterFacts = (page: Page) => seen(page.getByTestId("letter-facts"));
const transferRows = (page: Page) => seen(page.getByTestId("transfer-row"));
const transferState = (page: Page) => seen(page.getByTestId("transfer-state"));
const where = (page: Page) => seen(page.getByTestId("whereabouts"));
const journey = (page: Page) => seen(page.getByTestId("transfer-journey"));
const recordHistory = (page: Page) => seen(page.getByTestId("record-history"));
const fileRows = (page: Page) => seen(page.getByTestId("file-row"));
const fileInput = (page: Page) => seen(page.getByTestId("file-drop")).getByTestId("file-input");
const caseState = (page: Page) => seen(page.getByTestId("case-state"));
const caseHistory = (page: Page) => seen(page.getByTestId("case-history"));
const caseLetters = (page: Page) => seen(page.getByTestId("case-letters"));
const caseTransfers = (page: Page) => seen(page.getByTestId("case-transfers"));

const IN_NUMBER = /^IN-\d{4}-\d{4,}$/;

/** Today as the forms hold it and as the screens write it, by the clock of the place the tests pretend to be in. */
const todayIso = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Colombo" }).format(new Date());
const today = new Intl.DateTimeFormat("en-GB", { dateStyle: "long", timeZone: "Asia/Colombo" }).format(new Date());

const INCOMING = `Request to repair a desktop computer (${seed.tag})`;
const OUTGOING = `Desktop computer sent for repair (${seed.tag})`;
const MISTAKE = `Entered twice by mistake (${seed.tag})`;
const INCOMING_REF = `KDY/ADM/${seed.tag}`;
const OUTGOING_REF = `DS/IT/${seed.tag}/118`;

/** The smallest files that really are what their names say. */
const PDF = Buffer.from(
  "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n" +
    "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 200]>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n",
);
const PNG = Buffer.from(
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==",
  "base64",
);
const MB = 1024 * 1024;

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

test.describe("a repair that travels, with its letters and its papers", () => {
  let incomingUrl = "";
  let incomingNumber = "";
  let outgoingNumber = "";
  let transferUrl = "";
  let transferNumber = "";
  let returnUrl = "";
  let returnNumber = "";

  test("IT staff enter the letter a case came with, straight from the case", async ({ page }) => {
    await signInFromStart(page, post.officer.email);
    await expect(page).toHaveURL(new RegExp(`${base}$`));

    // The home page counts the equipment on the move; nothing is moving yet.
    await expect(page.getByRole("heading", { name: "Equipment on the move right now" })).toBeVisible();
    await expect(page.getByTestId("number-transfers-waiting")).toHaveText("0");
    await expect(page.getByTestId("number-transfers-on-the-way")).toHaveText("0");

    // The register starts empty, and says what it is for.
    await page.getByRole("navigation", { name: "Main menu" }).first().getByRole("link", { name: "Letters" }).click();
    await expect(page).toHaveURL(new RegExp(`${base}/letters$`));
    await expect(heading(page, "Letters")).toBeVisible();
    await expect(page.getByText("No letters yet")).toBeVisible();
    await snap(page, "letters-empty");

    await page.goto(caseUrl);
    await expect(heading(page, post.repair.title)).toBeVisible();
    await expect(caseLetters(page)).toContainText("No letter is linked to this case yet.");
    await caseLetters(page).getByRole("button", { name: "Enter a letter for this case" }).click();
    const form = panel(page, "Enter a letter");
    await expect(form).toContainText("CivicDesk does not write letters.");
    await expect(form).toContainText(`It will be linked to case ${post.repair.caseNumber}.`);

    // One question first; the rest appears once it is answered.
    await expect(form.getByLabel("Subject")).toHaveCount(0);
    await form.getByRole("button", { name: "Enter letter" }).click();
    await expect(form.getByText("Choose whether the letter came in or is going out.")).toBeVisible();
    await form.getByRole("radio", { name: "It came in" }).check();
    await expect(form.getByLabel("Date on the letter")).toHaveValue(todayIso);
    await expect(form.getByLabel("Received on")).toHaveValue(todayIso);

    // What is missing is said next to its own field.
    await form.getByRole("button", { name: "Enter letter" }).click();
    await expect(form.getByText("Enter the subject of the letter.")).toBeVisible();
    await expect(form.getByText("Say who the letter is from or to.")).toBeVisible();

    await form.getByLabel("Subject").fill(INCOMING);
    await form.getByLabel("Who is it from?").fill("Officer in Charge, Kandy District Office");
    await form.getByLabel("Reference number").fill(INCOMING_REF);
    await form.getByLabel("How did it come?").selectOption({ label: "By post" });
    await form.getByLabel("What is it about?").fill("Asks head office to repair the desktop computer of the accounts clerk.");
    await snap(page, "letter-form-incoming");
    await form.getByRole("button", { name: "Enter letter" }).click();
    await expect(
      page.getByText(new RegExp(`The letter was entered as IN-\\d{4}-\\d{4,} and linked to case ${post.repair.caseNumber}\\.`)),
    ).toBeVisible();

    // The case shows it at once, and its history leads to it.
    const linked = caseLetters(page).getByTestId("case-letter");
    await expect(linked).toHaveCount(1);
    await expect(linked).toContainText(INCOMING);
    await expect(linked).toContainText("Received");
    await expect(linked).toContainText("Incoming letter");
    await expect(linked).toContainText("From Officer in Charge, Kandy District Office");
    await expect(caseHistory(page)).toContainText(`${post.officer.displayName} linked a letter`);
    const mention = caseHistory(page).getByRole("link", { name: IN_NUMBER });
    await expect(mention).toBeVisible();
    incomingNumber = (await mention.innerText()).trim();
    await snap(page, "case-with-letter");
    await mention.click();

    await expect(page).toHaveURL(new RegExp(`${base}/letters/[0-9a-f-]{36}$`));
    await expect(heading(page, INCOMING)).toBeVisible();
    incomingUrl = new URL(page.url()).pathname;
    await expect(letterState(page)).toHaveText("Received");
    await expect(letterFacts(page)).toContainText("Officer in Charge, Kandy District Office");
    await expect(letterFacts(page)).toContainText(INCOMING_REF);
    await expect(letterFacts(page)).toContainText("By post");
    await expect(letterFacts(page)).toContainText(today);
    await expect(letterFacts(page)).toContainText(post.officer.displayName);
    await expect(seen(page.getByTestId("letter-cases"))).toContainText(post.repair.caseNumber);
    await expect(recordHistory(page)).toContainText(`${post.officer.displayName} entered this letter`);
    await expect(recordHistory(page)).toContainText(`${post.officer.displayName} linked it to a case`);
    // A letter that came in has nothing to be sent.
    await expect(button(page, "Record that it was sent")).toHaveCount(0);
  });

  test("its scanned copy is attached, read on screen, downloaded, and a wrong file withdrawn", async ({ page }) => {
    await signInFromStart(page, post.officer.email);
    await page.goto(incomingUrl);
    await expect(heading(page, INCOMING)).toBeVisible();
    await expect(page.getByText("No scanned copy yet.", { exact: false })).toBeVisible();

    // Two files at once: the scan is taken, and what is not a scan is refused before it is sent.
    await fileInput(page).setInputFiles([
      { name: "request-letter.pdf", mimeType: "application/pdf", buffer: PDF },
      { name: "notes.txt", mimeType: "text/plain", buffer: Buffer.from("not a scan") },
    ]);
    await expect(fileRows(page)).toHaveCount(1);
    await expect(fileRows(page).first()).toContainText("request-letter.pdf");
    await expect(fileRows(page).first()).toContainText(`Added by ${post.officer.displayName}`);
    await expect(page.getByText("notes.txt is not a PDF, JPG or PNG.", { exact: false })).toBeVisible();
    await button(page, "Dismiss").click();
    await expect(page.getByText("notes.txt is not a PDF", { exact: false })).toHaveCount(0);

    // A file that is too big never leaves the computer either.
    await fileInput(page).setInputFiles({
      name: "whole-file.pdf",
      mimeType: "application/pdf",
      buffer: Buffer.concat([PDF, Buffer.alloc(10 * MB, 0x20)]),
    });
    await expect(page.getByText("A file can be 10 MB at most.", { exact: false })).toBeVisible();
    await button(page, "Dismiss").click();
    await expect(fileRows(page)).toHaveCount(1);

    // One just under the limit goes all the way through.
    await fileInput(page).setInputFiles({
      name: "annexures.pdf",
      mimeType: "application/pdf",
      buffer: Buffer.concat([PDF, Buffer.alloc(Math.floor(9.6 * MB), 0x20)]),
    });
    await expect(fileRows(page)).toHaveCount(2, { timeout: 90_000 });
    await expect(fileRows(page).filter({ hasText: "annexures.pdf" })).toContainText("9.6 MB");

    // A picture opens on screen.
    await fileInput(page).setInputFiles({ name: "stamp.png", mimeType: "image/png", buffer: PNG });
    await expect(fileRows(page)).toHaveCount(3);
    await button(page, "Open stamp.png").click();
    const picture = page.getByRole("dialog", { name: "stamp.png" });
    await expect(picture.getByTestId("file-view")).toHaveAttribute("data-state", "ready");
    await expect(picture.getByRole("img", { name: "stamp.png" })).toBeVisible();
    await picture.getByRole("button", { name: "Close" }).click();
    await expect(picture).toBeHidden();

    // So does a PDF, and it can be taken away as a file.
    await button(page, "Open request-letter.pdf").click();
    const scan = page.getByRole("dialog", { name: "request-letter.pdf" });
    await expect(scan.getByTestId("file-view")).toHaveAttribute("data-state", "ready");
    await snap(page, "letter-file-open");
    const fromViewer = page.waitForEvent("download");
    await scan.getByRole("button", { name: "Download" }).click();
    expect((await fromViewer).suggestedFilename()).toBe("request-letter.pdf");
    await page.keyboard.press("Escape");
    await expect(scan).toBeHidden();

    const fromRow = page.waitForEvent("download");
    await rowAction(page, "request-letter.pdf", "Download");
    const saved = await fromRow;
    expect(saved.suggestedFilename()).toBe("request-letter.pdf");
    expect(await saved.failure()).toBeNull();

    // A file attached by mistake is withdrawn with a reason, and stays listed.
    await rowAction(page, "stamp.png", "Withdraw");
    await answer(page, "Withdraw stamp.png?", "Withdraw the file", { label: "Why is it withdrawn?", text: "Belongs to another letter." });
    const gone = fileRows(page).filter({ hasText: "stamp.png" });
    await expect(gone).toHaveAttribute("data-withdrawn", "true");
    await expect(gone).toContainText("Withdrawn");
    await expect(gone).toContainText("Belongs to another letter.");
    await expect(gone.getByRole("button")).toHaveCount(0);
    await expect(recordHistory(page)).toContainText(`${post.officer.displayName} attached a file`);
    await expect(recordHistory(page)).toContainText(`${post.officer.displayName} withdrew a file`);
    await snap(page, "letter-detail");

    // The list knows it has files.
    await page.goto(`${base}/letters`);
    await expect(letterRows(page).filter({ hasText: INCOMING })).toContainText("2 files");
  });

  test("an outgoing letter waits until it is recorded as sent", async ({ page }) => {
    await signInFromStart(page, post.officer.email);
    await page.goto(`${base}/letters`);
    await button(page, "Enter a letter").first().click();
    const form = panel(page, "Enter a letter");
    await form.getByRole("radio", { name: "It is going out" }).check();
    // What only a received letter has is not asked for.
    await expect(form.getByLabel("Received on")).toHaveCount(0);
    await expect(form.getByLabel("How did it come?")).toHaveCount(0);
    await form.getByLabel("Subject").fill(OUTGOING);
    await form.getByLabel("Who is it to?").fill("Director (IT), Head Office");
    await form.getByRole("button", { name: "Enter letter" }).click();
    await expect(
      form.getByText("Enter the reference number of the letter. An outgoing letter always has one."),
    ).toBeVisible();
    await form.getByLabel("Reference number").fill(OUTGOING_REF);
    await snap(page, "letter-form-outgoing");
    await form.getByRole("button", { name: "Enter letter" }).click();

    await expect(page).toHaveURL(new RegExp(`${base}/letters/[0-9a-f-]{36}$`));
    await expect(heading(page, OUTGOING)).toBeVisible();
    outgoingNumber = (await seen(page.getByText(/^OUT-\d{4}-\d{4,}$/)).first().innerText()).trim();
    await expect(letterState(page)).toHaveText("Waiting to be sent");
    await expect(page.getByText("This letter has not been sent yet")).toBeVisible();
    await expect(letterFacts(page)).toContainText("Not sent yet");
    await snap(page, "letter-to-send");

    // It is one click away in the list, until it has left.
    await page.goto(`${base}/letters`);
    await expect(letterRows(page)).toHaveCount(2);
    await view(page, "Waiting to be sent").click();
    await expect(page).toHaveURL(/view=toSend/);
    await expect(letterRows(page)).toHaveCount(1);
    await expect(letterRows(page).first()).toContainText(OUTGOING);
    await letterRows(page).first().click();
    await expect(heading(page, OUTGOING)).toBeVisible();

    await button(page, "Record that it was sent").click();
    const sending = panel(page, `Record that ${outgoingNumber} was sent`);
    await expect(sending.getByLabel("Sent on")).toHaveValue(todayIso);
    await sending.getByRole("button", { name: "Record as sent" }).click();
    await expect(sending.getByText("Choose how the letter was sent.")).toBeVisible();
    await sending.getByLabel("How was it sent?").selectOption({ label: "By hand" });
    await sending.getByRole("button", { name: "Record as sent" }).click();
    await expect(page.getByText(`${outgoingNumber} is recorded as sent.`)).toBeVisible();
    await expect(letterState(page)).toHaveText("Sent");
    await expect(letterFacts(page)).toContainText("By hand");
    await expect(page.getByText("This letter has not been sent yet")).toHaveCount(0);
    await expect(button(page, "Record that it was sent")).toHaveCount(0);
    await expect(recordHistory(page)).toContainText(`${post.officer.displayName} recorded that it was sent`);

    // What was recorded about the sending can still be put right.
    await button(page, "More actions").click();
    await expect(page.getByRole("menuitem", { name: "Correct when it was sent" })).toBeVisible();
    await page.getByRole("menuitem", { name: "Correct details" }).click();
    const correcting = panel(page, `Correct ${outgoingNumber}`);
    await expect(correcting.getByText("Whether a letter came in or went out cannot be changed.", { exact: false })).toBeVisible();
    await correcting.getByLabel("What is it about?").fill("Covers the desktop computer sent to head office for repair.");
    await correcting.getByRole("button", { name: "Save changes" }).click();
    await expect(correcting).toBeHidden();
    await expect(page.getByText("Covers the desktop computer sent to head office for repair.")).toBeVisible();
    await expect(recordHistory(page)).toContainText(`${post.officer.displayName} corrected the details`);

    // The letter is about the repair: it is linked from its own page, by searching for the case.
    const cases = seen(page.getByTestId("letter-cases"));
    await expect(cases).toContainText("This letter is not linked to any case.");
    await cases.getByRole("button", { name: "Link to a case" }).click();
    const picker = page.getByRole("dialog", { name: `Which case is ${outgoingNumber} about?` });
    await picker.getByLabel("Find a case").fill("D");
    await expect(picker.getByText("Type at least 2 characters.")).toBeVisible();
    await picker.getByLabel("Find a case").fill("will not start");
    await picker.getByRole("button", { name: new RegExp(post.repair.caseNumber) }).click();
    await expect(picker).toBeHidden();
    await expect(page.getByText(`${outgoingNumber} is now linked to case ${post.repair.caseNumber}.`)).toBeVisible();
    await expect(cases.getByTestId("case-ref")).toContainText(post.repair.title);

    // From the case, a letter is unlinked and found again in the register.
    await cases.getByRole("link", { name: post.repair.title }).click();
    await expect(heading(page, post.repair.title)).toBeVisible();
    await expect(caseLetters(page).getByTestId("case-letter")).toHaveCount(2);
    // The case was told about a letter that had left already, and its history leads to it too.
    await expect(caseHistory(page).getByRole("link", { name: outgoingNumber })).toBeVisible();
    await caseLetters(page).getByRole("button", { name: `Unlink ${outgoingNumber}` }).click();
    await answer(page, `Unlink ${outgoingNumber} from case ${post.repair.caseNumber}?`, "Unlink");
    await expect(caseLetters(page).getByTestId("case-letter")).toHaveCount(1);

    await caseLetters(page).getByRole("button", { name: "Link a letter" }).click();
    const letterPicker = page.getByRole("dialog", { name: `Which letter belongs to case ${post.repair.caseNumber}?` });
    await letterPicker.getByLabel("Find a letter").fill(seed.tag);
    // The one that is linked already says so, and cannot be picked twice.
    await expect(letterPicker.getByText("Already linked")).toBeVisible();
    await expect(letterPicker.getByRole("button", { name: new RegExp(incomingNumber) })).toHaveCount(0);
    await snap(page, "letter-picker");
    await letterPicker.getByRole("button", { name: new RegExp(outgoingNumber) }).click();
    await expect(letterPicker).toBeHidden();
    await expect(caseLetters(page).getByTestId("case-letter")).toHaveCount(2);
    await expect(caseLetters(page).getByTestId("case-letter").filter({ hasText: OUTGOING })).toContainText("Sent");
  });

  test("the register is searched and narrowed, and a mistaken entry is withdrawn, never deleted", async ({ page }) => {
    await signInFromStart(page, post.officer.email);
    await page.goto(`${base}/letters`);
    await expect(letterRows(page)).toHaveCount(2);

    await view(page, "Incoming").click();
    await expect(letterRows(page)).toHaveCount(1);
    await expect(letterRows(page).first()).toContainText(INCOMING);
    await view(page, "Outgoing").click();
    await expect(letterRows(page)).toHaveCount(1);
    await expect(letterRows(page).first()).toContainText(OUTGOING);
    await view(page, "All").click();

    // By either of its numbers, or by who it is from.
    const search = seen(page.getByRole("searchbox", { name: "Find a letter" }));
    await search.fill(OUTGOING_REF);
    await expect(letterRows(page)).toHaveCount(1);
    await expect(letterRows(page).first()).toContainText(OUTGOING);
    await search.fill(incomingNumber);
    await expect(letterRows(page)).toHaveCount(1);
    await expect(letterRows(page).first()).toContainText(INCOMING);
    await search.fill("Kandy District");
    await expect(letterRows(page).first()).toContainText(INCOMING);
    await search.fill("no such letter anywhere");
    await expect(page.getByText("No letter matches")).toBeVisible();
    await seen(page.getByRole("button", { name: "Clear filters" })).click();
    await expect(letterRows(page)).toHaveCount(2);

    // By the date on the letter.
    await button(page, "More filters").click();
    await seen(page.getByLabel("Dated from")).fill("2031-01-01");
    await expect(page.getByText("No letter matches")).toBeVisible();
    await expect(page).toHaveURL(/from=2031-01-01/);
    await seen(page.getByLabel("Dated from")).fill(todayIso);
    await expect(letterRows(page)).toHaveCount(2);
    await snap(page, "letters-list");

    // A letter entered twice.
    await button(page, "Enter a letter").first().click();
    const form = panel(page, "Enter a letter");
    await form.getByRole("radio", { name: "It came in" }).check();
    await form.getByLabel("Subject").fill(MISTAKE);
    await form.getByLabel("Who is it from?").fill("Officer in Charge, Kandy District Office");
    await form.getByRole("button", { name: "Enter letter" }).click();
    await expect(heading(page, MISTAKE)).toBeVisible();
    const number = (await seen(page.getByText(IN_NUMBER)).first().innerText()).trim();

    await button(page, "More actions").click();
    await page.getByRole("menuitem", { name: "Withdraw entry" }).click();
    const asked = question(page, `Withdraw ${number}?`);
    // Not without saying why.
    await asked.getByRole("button", { name: "Withdraw the entry" }).click();
    await expect(asked).toBeVisible();
    await asked.getByLabel("Why is it withdrawn?").fill("The same letter is already in the register.");
    await asked.getByRole("button", { name: "Withdraw the entry" }).click();
    await expect(asked).toBeHidden();

    await expect(letterState(page)).toHaveText("Withdrawn");
    await expect(page.getByText("This entry was withdrawn", { exact: true })).toBeVisible();
    await expect(page.getByText("Reason given: The same letter is already in the register.", { exact: false })).toBeVisible();
    // Nothing more can be done to it, and it says why.
    await expect(button(page, "More actions")).toHaveCount(0);
    await expect(seen(page.getByTestId("letter-cases")).getByRole("button", { name: "Link to a case" })).toHaveCount(0);
    await expect(seen(page.getByTestId("file-drop"))).toHaveCount(0);
    await expect(page.getByText("Its files can still be read, but none can be added or withdrawn.", { exact: false })).toBeVisible();
    await snap(page, "letter-withdrawn");

    // It stays in the register, marked, and keeps its number.
    await page.goto(`${base}/letters`);
    await expect(letterRows(page)).toHaveCount(3);
    await expect(letterRows(page).filter({ hasText: MISTAKE })).toContainText("Withdrawn");
    await expect(letterRows(page).filter({ hasText: MISTAKE })).toContainText(number);
  });

  test("a transfer is asked for from the case, with its equipment already filled in", async ({ page }) => {
    await signInFromStart(page, post.officer.email);
    await page.goto(caseUrl);
    await expect(heading(page, post.repair.title)).toBeVisible();
    await expect(caseState(page)).toContainText("Waiting for transport");
    await expect(caseTransfers(page)).toContainText("No transfer yet.");

    await caseTransfers(page).getByRole("button", { name: "Ask for a transfer" }).click();
    const form = panel(page, "Ask for a transfer");
    await expect(form).toContainText(`This transfer will belong to case ${post.repair.caseNumber}.`);
    // The equipment of the case, and where the case says it is.
    await expect(form.getByTestId("chosen-equipment")).toContainText(post.desktop.assetNumber);
    await expect(form.getByTestId("chosen-equipment")).toContainText(post.desktop.description);
    const from = form.getByRole("group", { name: "Where is it now?" });
    const to = form.getByRole("group", { name: "Where is it going?" });
    await expect(from.getByRole("combobox", { name: "Location" }).locator("option:checked")).toHaveText(post.branch.name);

    // What makes no journey is said, not silently refused.
    await form.getByRole("button", { name: "Ask for transfer" }).click();
    await expect(form.getByText("Say why it is being moved.")).toBeVisible();
    await expect(to.getByText("Choose the location.")).toBeVisible();
    await to.getByRole("combobox", { name: "Location" }).selectOption({ label: post.branch.name });
    await form.getByRole("button", { name: "Ask for transfer" }).click();
    await expect(to.getByText("It is already there. Choose a different place.")).toBeVisible();
    await from.getByRole("radio", { name: "Somewhere outside" }).check();
    await from.getByLabel("Name of the place").fill("A repair shop");
    await to.getByRole("radio", { name: "Somewhere outside" }).check();
    await to.getByLabel("Name of the place").fill("Another repair shop");
    await form.getByRole("button", { name: "Ask for transfer" }).click();
    await expect(
      to.getByText("Both ends are outside. A transfer starts or ends at one of your locations."),
    ).toBeVisible();
    await snap(page, "transfer-form-problems");

    await from.getByRole("radio", { name: "One of our locations" }).check();
    await expect(from.getByRole("combobox", { name: "Location" }).locator("option:checked")).toHaveText(post.branch.name);
    await to.getByRole("radio", { name: "One of our locations" }).check();
    await to.getByRole("combobox", { name: "Location" }).selectOption({ label: post.headOffice.name });
    await form.getByLabel("What goes with it?").fill("Power cable, keyboard");
    await form.getByLabel("Why is it being moved?").fill("For repair at the IT unit of head office.");
    await snap(page, "transfer-form");
    await form.getByRole("button", { name: "Ask for transfer" }).click();
    await expect(
      page.getByText(new RegExp(`TR-\\d{4}-\\d{4,} was asked for\\. It belongs to case ${post.repair.caseNumber}\\.`)),
    ).toBeVisible();

    // The case shows where its equipment is, in a sentence.
    const moving = caseTransfers(page).getByTestId("case-transfer");
    await expect(moving).toHaveCount(1);
    await expect(moving).toContainText(post.desktop.description);
    await expect(moving).toContainText("Waiting to leave");
    await expect(moving.getByTestId("case-transfer-where")).toHaveText(
      `Still at ${post.branch.name}. It has not left yet.`,
    );
    // Asking for it moves nothing: the case waits for the equipment to leave.
    await expect(caseState(page)).toContainText("Waiting for transport");
    await expect(caseHistory(page)).toContainText(`${post.officer.displayName} linked an equipment transfer`);
    await snap(page, "case-with-transfer");

    await moving.getByRole("link", { name: post.desktop.description }).click();
    await expect(page).toHaveURL(new RegExp(`${base}/transfers/[0-9a-f-]{36}$`));
    await expect(heading(page, post.desktop.description)).toBeVisible();
    transferUrl = new URL(page.url()).pathname;
    transferNumber = (await seen(page.getByText(/^TR-\d{4}-\d{4,}$/)).first().innerText()).trim();

    // Where it is comes first.
    await expect(where(page)).toContainText("Where is it now?");
    await expect(where(page)).toContainText(`Still at ${post.branch.name}. It has not left yet.`);
    await expect(where(page).locator('[data-state="current"]')).toContainText("Asked for");
    await expect(transferState(page)).toHaveText("Waiting to leave");
    await expect(seen(page.getByTestId("transfer-item"))).toContainText(post.desktop.assetNumber);
    await expect(seen(page.getByTestId("transfer-item"))).toContainText("Power cable, keyboard");
    await expect(seen(page.getByTestId("transfer-case"))).toContainText(post.repair.caseNumber);
    await expect(journey(page)).toContainText("It has not left yet.");
    await expect(recordHistory(page)).toContainText(`${post.officer.displayName} asked for this transfer`);
    await snap(page, "transfer-waiting");

    // The home page counts it, and the number leads to it.
    await page.goto(base);
    await expect(page.getByTestId("number-transfers-waiting")).toHaveText("1");
    await page.getByTestId("number-transfers-waiting").click();
    await expect(page).toHaveURL(/\/transfers\?view=waiting$/);
    await expect(transferRows(page)).toHaveCount(1);
    await expect(transferRows(page).first()).toContainText(transferNumber);
    await expect(transferRows(page).first()).toContainText(post.repair.caseNumber);
    await snap(page, "transfers-list");
  });

  test("when the equipment leaves and arrives, the case follows by itself", async ({ page }) => {
    await signInFromStart(page, post.officer.email);
    await page.goto(transferUrl);
    await expect(heading(page, post.desktop.description)).toBeVisible();

    await button(page, "Record that it left").click();
    const leaving = panel(page, `Record that ${transferNumber} left`);
    await expect(leaving).toContainText(`Do this once the item has really left ${post.branch.name}.`);
    await expect(leaving.getByLabel("Left on")).toHaveValue(todayIso);
    await leaving.getByRole("button", { name: "Record as left" }).click();
    await expect(leaving.getByText("Enter who handed it over.")).toBeVisible();
    // The people are named in words: they need not be users.
    await leaving.getByLabel("Who handed it over?").fill("M. Rajapaksha (accounts clerk)");
    await leaving.getByLabel("Who or what is carrying it?").fill("S. Bandara (driver)");
    await leaving.getByLabel("Anything to note?").fill("Packed in its original box.");
    await snap(page, "transfer-leave-form");
    await leaving.getByRole("button", { name: "Record as left" }).click();

    await expect(page.getByText(`${transferNumber} is on its way.`)).toBeVisible();
    // The screen says that the case moved along.
    await expect(
      page.getByText(`Case ${post.repair.caseNumber} followed its equipment and is now “Sent away”.`),
    ).toBeVisible();
    await expect(transferState(page)).toHaveText("On the way");
    await expect(where(page)).toContainText(
      `On its way from ${post.branch.name} to ${post.headOffice.name} since ${today}. Carried by S. Bandara (driver).`,
    );
    await expect(where(page).locator('[data-state="current"]')).toContainText("Left");
    await expect(journey(page)).toContainText("M. Rajapaksha (accounts clerk)");
    await expect(journey(page)).toContainText("Packed in its original box.");
    await expect(journey(page)).toContainText("It has not arrived yet.");
    await snap(page, "transfer-on-the-way");

    // What can no longer be changed is explained, not hidden.
    await button(page, "More actions").click();
    await expect(page.getByRole("menuitem", { name: "Cancel transfer" })).toHaveCount(0);
    await page.getByRole("menuitem", { name: "Correct details" }).click();
    const correcting = panel(page, `Correct ${transferNumber}`);
    await expect(correcting.getByTestId("route-fixed")).toContainText(`From ${post.branch.name} to ${post.headOffice.name}`);
    await expect(correcting.getByTestId("route-fixed")).toContainText(
      "The route can no longer be changed, because the item has already left.",
    );
    await expect(correcting.getByText("so the asset register is following this asset", { exact: false })).toBeVisible();
    await expect(correcting.getByRole("button", { name: "Choose something else" })).toHaveCount(0);
    // The rest still can.
    await correcting.getByLabel("What goes with it?").fill("Power cable, keyboard, mouse");
    await snap(page, "transfer-correct-fixed");
    await correcting.getByRole("button", { name: "Save changes" }).click();
    await expect(correcting).toBeHidden();
    await expect(seen(page.getByTestId("transfer-item"))).toContainText("Power cable, keyboard, mouse");

    // On the way: the home page and the list agree.
    await page.goto(`${base}/transfers?view=onTheWay`);
    await expect(transferRows(page)).toHaveCount(1);
    await page.goto(`${base}/transfers?view=waiting`);
    await expect(page.getByText("Nothing is waiting to leave")).toBeVisible();

    await page.goto(transferUrl);
    await button(page, "Record that it arrived").click();
    const arriving = panel(page, `Record that ${transferNumber} arrived`);
    await expect(arriving.getByLabel("Arrived on")).toHaveValue(todayIso);
    // Only a return is handed back to somebody.
    await expect(arriving.getByLabel("Who was it handed back to?")).toHaveCount(0);
    await arriving.getByLabel("Who took it in?").fill("N. Silva (IT unit)");
    await arriving.getByRole("button", { name: "Record as arrived" }).click();
    await expect(page.getByText(`${transferNumber} has arrived.`)).toBeVisible();
    await expect(
      page.getByText(`Case ${post.repair.caseNumber} followed its equipment and is now “Arrived for repair”.`),
    ).toBeVisible();
    await expect(transferState(page)).toHaveText("Arrived");
    await expect(where(page)).toContainText(`At ${post.headOffice.name} since ${today}. With N. Silva (IT unit).`);
    await expect(recordHistory(page)).toContainText(`${post.officer.displayName} recorded that it left`);
    await expect(recordHistory(page)).toContainText(`${post.officer.displayName} recorded that it arrived`);

    // The signed handover note goes with the transfer.
    await fileInput(page).setInputFiles({ name: "handover-note.pdf", mimeType: "application/pdf", buffer: PDF });
    await expect(fileRows(page)).toHaveCount(1);
    await expect(fileRows(page).first()).toContainText("handover-note.pdf");
    await snap(page, "transfer-arrived");

    // The case stands where its equipment is, and says how it got there.
    await seen(page.getByTestId("transfer-case")).getByRole("link", { name: post.repair.title }).click();
    await expect(heading(page, post.repair.title)).toBeVisible();
    await expect(caseState(page)).toContainText("Arrived for repair");
    await expect(caseHistory(page)).toContainText("Followed the transfer.");
    await expect(caseHistory(page)).toContainText(`${post.officer.displayName} recorded that the equipment left`);
    await expect(caseHistory(page).getByRole("link", { name: transferNumber }).first()).toBeVisible();
    await expect(caseTransfers(page).getByTestId("case-transfer-where")).toHaveText(
      `At ${post.headOffice.name} since ${today}. With N. Silva (IT unit).`,
    );
  });

  test("it is sent back with a second transfer, and handed back to its user", async ({ page }) => {
    await signInFromStart(page, post.officer.email);

    // The repair is done at head office.
    await page.goto(caseUrl);
    await button(page, "Start inspection").click();
    await answer(page, "Start the inspection?", "Start inspection");
    await expect(caseState(page)).toContainText("Being inspected");

    await page.goto(transferUrl);
    await button(page, "Send it back").click();
    const sendingBack = panel(page, `Send the item of ${transferNumber} back`);
    await expect(sendingBack).toContainText(
      `This makes a second transfer, the return, from ${post.headOffice.name} back to ${post.branch.name}.`,
    );
    // What came is what goes back, unless somebody says otherwise.
    await expect(sendingBack.getByLabel("What goes back with it?")).toHaveValue("Power cable, keyboard, mouse");
    await sendingBack.getByRole("button", { name: "Ask for the return" }).click();
    await expect(sendingBack.getByText("Say why it is going back.")).toBeVisible();
    await sendingBack.getByLabel("Why is it going back?").fill("Power supply replaced. Tested and working.");
    await sendingBack.getByRole("button", { name: "Ask for the return" }).click();

    // Straight to the return, which points at the transfer it undoes.
    await expect(page).not.toHaveURL(new RegExp(`${transferUrl}$`));
    await expect(page).toHaveURL(new RegExp(`${base}/transfers/[0-9a-f-]{36}$`));
    await expect(where(page)).toContainText(`Still at ${post.headOffice.name}. It has not left yet.`);
    returnUrl = new URL(page.url()).pathname;
    returnNumber = (await seen(page.getByText(/^TR-\d{4}-\d{4,}$/)).first().innerText()).trim();
    expect(returnNumber).not.toBe(transferNumber);
    await expect(page.getByText(`${returnNumber} was asked for: the return of ${transferNumber}.`)).toBeVisible();
    await expect(where(page)).toContainText("This is a return: the item of");
    await expect(journey(page)).toContainText(post.headOffice.name);
    await expect(seen(page.getByTestId("transfer-case"))).toContainText(post.repair.caseNumber);
    await snap(page, "transfer-return");

    // A return always goes back the way the item came.
    await button(page, "More actions").click();
    await page.getByRole("menuitem", { name: "Correct details" }).click();
    const correcting = panel(page, `Correct ${returnNumber}`);
    await expect(correcting.getByTestId("route-fixed")).toContainText(
      "A return always goes back the way the item came, so its route cannot be changed.",
    );
    await correcting.getByRole("button", { name: "Cancel", exact: true }).click();
    await expect(correcting).toBeHidden();

    // The first transfer points back, and cannot be withdrawn while its return stands.
    await where(page).getByRole("link", { name: transferNumber }).click();
    await expect(page).toHaveURL(new RegExp(`${transferUrl}$`));
    await expect(where(page)).toContainText("The item is being sent back with");
    await expect(button(page, "Send it back")).toHaveCount(0);
    await button(page, "More actions").click();
    const blocked = page.getByRole("menuitem", { name: /Withdraw transfer/ });
    await expect(blocked).toBeDisabled();
    await expect(page.getByText(`Its item is being sent back with ${returnNumber}. Withdraw that return first.`)).toBeVisible();
    await page.keyboard.press("Escape");

    // The way back.
    await where(page).getByRole("link", { name: returnNumber }).click();
    await expect(page).toHaveURL(new RegExp(`${returnUrl}$`));
    await button(page, "Record that it left").click();
    const leaving = panel(page, `Record that ${returnNumber} left`);
    await leaving.getByLabel("Who handed it over?").fill("N. Silva (IT unit)");
    await leaving.getByLabel("Who or what is carrying it?").fill("S. Bandara (driver)");
    await leaving.getByRole("button", { name: "Record as left" }).click();
    await expect(page.getByText(`${returnNumber} is on its way.`)).toBeVisible();
    await expect(where(page)).toContainText(
      `On its way from ${post.headOffice.name} to ${post.branch.name} since ${today}. Carried by S. Bandara (driver).`,
    );
    // On its way back the case waits: it moves when the equipment has arrived.
    await expect(page.getByText(/followed its equipment/)).toHaveCount(0);

    await button(page, "Record that it arrived").click();
    const arriving = panel(page, `Record that ${returnNumber} arrived`);
    await expect(arriving.getByLabel("Who was it handed back to?")).toBeVisible();
    await arriving.getByLabel("Who took it in?").fill("K. Perera (office assistant)");
    await arriving.getByRole("button", { name: "Record as arrived" }).click();
    await expect(page.getByText(`${returnNumber} has arrived.`)).toBeVisible();
    await expect(
      page.getByText(`Case ${post.repair.caseNumber} followed its equipment and is now “Returned”.`),
    ).toBeVisible();
    await expect(where(page).locator('[data-state="done"]').last()).toContainText("Arrived back");
    await expect(where(page)).toContainText(`At ${post.branch.name} since ${today}. With K. Perera (office assistant).`);

    // Who has it now is the last thing to record, and it can be added later.
    await button(page, "Record who it was handed back to").click();
    const handing = panel(page, `Correct when ${returnNumber} arrived`);
    await expect(handing.getByLabel("Who took it in?")).toHaveValue("K. Perera (office assistant)");
    await handing.getByLabel("Who was it handed back to?").fill(post.reporter.displayName);
    await handing.getByRole("button", { name: "Save correction" }).click();
    await expect(handing).toBeHidden();
    await expect(where(page)).toContainText(`At ${post.branch.name} since ${today}. With ${post.reporter.displayName}.`);
    await expect(journey(page)).toContainText("Handed back to");
    await expect(button(page, "Record who it was handed back to")).toHaveCount(0);
    // A return is not sent back again.
    await expect(button(page, "Send it back")).toHaveCount(0);
    await snap(page, "transfer-returned");

    // The first transfer tells the whole story.
    await page.goto(transferUrl);
    await expect(where(page)).toContainText(`Back at ${post.branch.name} since ${today}. With ${post.reporter.displayName}.`);
    await expect(where(page)).toContainText("The item went back with");

    // So does the case, and nothing is on the move any more.
    await page.goto(caseUrl);
    await expect(caseState(page)).toContainText("Returned");
    await expect(caseTransfers(page).getByTestId("case-transfer")).toHaveCount(2);
    await expect(caseTransfers(page).getByTestId("case-transfer").nth(1)).toContainText(`Return of ${transferNumber}`);
    await snap(page, "case-returned");
    await page.goto(base);
    await expect(page.getByTestId("number-transfers-waiting")).toHaveText("0");
    await expect(page.getByTestId("number-transfers-on-the-way")).toHaveText("0");

    await page.goto(`${base}/transfers`);
    await expect(transferRows(page)).toHaveCount(2);
    await view(page, "Arrived").click();
    await expect(transferRows(page)).toHaveCount(2);
    const search = seen(page.getByRole("searchbox", { name: "Find a transfer" }));
    await search.fill(returnNumber);
    await expect(transferRows(page)).toHaveCount(1);
    await expect(transferRows(page).first()).toContainText(`Return of ${transferNumber}`);
    await search.fill("");
    await seen(page.getByRole("combobox", { name: "Place" })).selectOption({ label: post.headOffice.name });
    await expect(page).toHaveURL(/location=[0-9a-f-]{36}/);
    await expect(transferRows(page)).toHaveCount(2);
  });

  test("a transfer on its own goes to a place outside, is cancelled, or withdrawn", async ({ page }) => {
    await signInFromStart(page, post.officer.email);
    await page.goto(`${base}/transfers`);
    await button(page, "Ask for a transfer").first().click();
    const form = panel(page, "Ask for a transfer");
    // Not for a case: the item is found in the register or written in words.
    await expect(form.getByTestId("chosen-equipment")).toHaveCount(0);
    await expect(form.getByText("Equipment in your care")).toHaveCount(0);
    await form.getByLabel("What is it?").fill(`Laser printer, HP LaserJet (${seed.tag})`);
    await form.getByLabel("Serial or inventory number").fill("VNC3R12345");
    await form.getByLabel("Why is it being moved?").fill("Fuser unit to be replaced by the supplier.");
    const from = form.getByRole("group", { name: "Where is it now?" });
    const to = form.getByRole("group", { name: "Where is it going?" });
    await from.getByRole("combobox", { name: "Location" }).selectOption({ label: post.headOffice.name });
    await to.getByRole("radio", { name: "Somewhere outside" }).check();
    await to.getByLabel("Name of the place").fill("Print Care Ltd, Colombo 03");
    await form.getByRole("button", { name: "Ask for transfer" }).click();

    await expect(heading(page, /Laser printer/)).toBeVisible();
    const number = (await seen(page.getByText(/^TR-\d{4}-\d{4,}$/)).first().innerText()).trim();
    await expect(journey(page)).toContainText("Print Care Ltd, Colombo 03 (outside the institution)");
    await expect(seen(page.getByTestId("transfer-case"))).toContainText("This transfer does not belong to a case.");

    // It can be tied to a case afterwards, and untied.
    await seen(page.getByTestId("transfer-case")).getByRole("button", { name: "Link to a case" }).click();
    const picker = page.getByRole("dialog", { name: `Which case does ${number} belong to?` });
    await picker.getByLabel("Find a case").fill(post.repair.caseNumber);
    await picker.getByRole("button", { name: new RegExp(post.repair.caseNumber) }).click();
    await expect(page.getByText(`${number} now belongs to case ${post.repair.caseNumber}.`)).toBeVisible();
    await seen(page.getByTestId("transfer-case")).getByRole("button", { name: `Unlink ${post.repair.caseNumber}` }).click();
    await answer(page, `Unlink ${number} from case ${post.repair.caseNumber}?`, "Unlink");
    await expect(seen(page.getByTestId("transfer-case"))).toContainText("This transfer does not belong to a case.");

    // The move is called off before anything left.
    await button(page, "More actions").click();
    await page.getByRole("menuitem", { name: "Cancel transfer" }).click();
    await answer(page, `Cancel ${number}?`, "Cancel the transfer", {
      label: "Why is it cancelled?",
      text: "The supplier will repair it on site.",
    });
    await expect(transferState(page)).toHaveText("Cancelled");
    await expect(page.getByText("This transfer was cancelled", { exact: true })).toBeVisible();
    await expect(page.getByText("Reason given: The supplier will repair it on site.", { exact: false })).toBeVisible();
    await expect(where(page)).toContainText(`At ${post.headOffice.name}. This transfer was cancelled before the item left.`);
    await expect(button(page, "Record that it left")).toHaveCount(0);
    await expect(button(page, "More actions")).toHaveCount(0);
    await expect(page.getByText("This transfer is closed.", { exact: false })).toBeVisible();
    await snap(page, "transfer-cancelled");

    // It stays in the list, marked, and is found by its status.
    await page.goto(`${base}/transfers`);
    await expect(transferRows(page)).toHaveCount(3);
    await seen(page.getByRole("combobox", { name: "Status" })).selectOption({ label: "Cancelled" });
    await expect(transferRows(page)).toHaveCount(1);
    await expect(transferRows(page).first()).toContainText(number);
  });

  test("whoever follows the case sees the basic facts, and nothing of the register", async ({ browser }) => {
    const following = await another(browser, post.reporter.email);
    expect(await following.getByRole("navigation", { name: "Main menu" }).first().getByRole("link").allInnerTexts()).not.toContain(
      "Letters",
    );
    await expect(following.getByRole("heading", { name: "Equipment on the move right now" })).toHaveCount(0);

    await following.goto(caseUrl);
    await expect(heading(following, post.repair.title)).toBeVisible();
    // Which letters there are, and where the equipment is.
    await expect(caseLetters(following).getByTestId("case-letter")).toHaveCount(2);
    await expect(caseLetters(following)).toContainText(INCOMING);
    await expect(caseLetters(following)).toContainText(incomingNumber);
    await expect(caseTransfers(following).getByTestId("case-transfer")).toHaveCount(2);
    await expect(caseTransfers(following).getByTestId("case-transfer-where").first()).toHaveText(
      `Back at ${post.branch.name} since ${today}. With ${post.reporter.displayName}.`,
    );
    // No way in, and nothing to do.
    await expect(caseLetters(following).getByRole("link")).toHaveCount(0);
    await expect(caseLetters(following).getByRole("button")).toHaveCount(0);
    await expect(caseTransfers(following).getByRole("link")).toHaveCount(0);
    await expect(caseTransfers(following).getByRole("button")).toHaveCount(0);
    await expect(caseHistory(following)).toContainText(incomingNumber);
    await expect(caseHistory(following).getByRole("link")).toHaveCount(0);
    await snap(following, "case-follower-letters-transfers");

    // The addresses of the register are simply not there.
    for (const address of [`${base}/letters`, incomingUrl, `${base}/transfers`, transferUrl]) {
      await following.goto(address);
      await expect(seen(following.getByRole("heading", { name: "We could not find that page" }))).toBeVisible();
    }
    // Nor does the backend hand anything over.
    const letterId = incomingUrl.split("/").pop();
    const transferId = transferUrl.split("/").pop();
    const api = `/api/v1/institutions/${post.institution.id}`;
    for (const address of [
      `${api}/letters`,
      `${api}/letters/${letterId}`,
      `${api}/letters/${letterId}/files`,
      `${api}/transfers/${transferId}`,
      `${api}/transfers/${transferId}/files`,
    ]) {
      expect((await following.request.get(address)).status(), address).toBe(403);
    }
    await following.context().close();
  });

  test("another institution cannot reach a letter, a transfer or a file", async ({ browser }) => {
    // An IT Officer, with every right over letters and transfers, but of another institution.
    const outsider = await another(browser, seed.officer.email);
    const letterId = incomingUrl.split("/").pop();
    const transferId = transferUrl.split("/").pop();

    // Under their own institution the records do not exist.
    await outsider.goto(`/i/${seed.institution.id}/letters/${letterId}`);
    await expect(seen(outsider.getByRole("heading", { name: "We could not find this letter" }))).toBeVisible();
    await expect(outsider.getByText(INCOMING)).toHaveCount(0);
    await outsider.goto(`/i/${seed.institution.id}/transfers/${transferId}`);
    await expect(seen(outsider.getByRole("heading", { name: "We could not find this transfer" }))).toBeVisible();
    await expect(outsider.getByText(post.desktop.description)).toHaveCount(0);
    await snap(outsider, "transfer-not-yours");

    // Under the other institution nothing opens at all.
    await outsider.goto(incomingUrl);
    await expect(outsider.getByRole("heading", { name: "This institution cannot be opened" })).toBeVisible();
    await expect(outsider.getByText(INCOMING)).toHaveCount(0);

    const mine = `/api/v1/institutions/${seed.institution.id}`;
    const theirs = `/api/v1/institutions/${post.institution.id}`;
    const files = (await (await outsider.request.get(`${mine}/letters`)).json()) as { content: unknown[] };
    expect(files.content).toEqual([]);
    for (const address of [
      `${mine}/letters/${letterId}`,
      `${mine}/letters/${letterId}/files`,
      `${mine}/transfers/${transferId}`,
      `${mine}/transfers/${transferId}/files`,
    ]) {
      expect((await outsider.request.get(address)).status(), address).toBe(404);
    }
    for (const address of [`${theirs}/letters`, `${theirs}/letters/${letterId}/files`, `${theirs}/transfers/${transferId}`]) {
      expect([403, 404], address).toContain((await outsider.request.get(address)).status());
    }
    await outsider.context().close();
  });
});
