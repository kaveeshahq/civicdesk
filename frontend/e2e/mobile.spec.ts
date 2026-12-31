import { expect, test, type Locator, type Page } from "@playwright/test";

import { callApi, fitsTheScreen, invitationUrl, PASSWORD, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";
import { dayFromToday, prepareOngoing, type Ongoing } from "./watch-data";

const seed = loadSeed();

test.describe("on a phone", () => {
  test("a new person joins, finds the menu behind its button, and nothing overflows", async ({ page }) => {
    await page.goto(invitationUrl(seed.newcomerMobile.token));
    await expect(page.getByRole("heading", { name: `Join ${seed.institution.name}` })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-invitation");

    await page.getByLabel("Choose a password").fill(PASSWORD);
    await page.getByLabel("Type it once more").fill(PASSWORD);
    await page.getByRole("button", { name: "Set password and join" }).click();

    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}$`));
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Ruwan");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-home");

    // The side menu is folded away; the button brings it out.
    await expect(page.getByRole("navigation", { name: "Main menu" })).toBeHidden();
    await page.getByRole("button", { name: "Open menu" }).click();
    const menu = page.getByRole("dialog", { name: "Menu" });
    await expect(menu.getByRole("link", { name: "My equipment" })).toBeVisible();
    await snap(page, "mobile-menu");

    await menu.getByRole("link", { name: "My equipment" }).click();
    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}/assets$`));
    await expect(menu).toBeHidden();
    await expect(page.getByRole("heading", { level: 1, name: "My equipment" })).toBeVisible();
    await expect(page.getByText("Nothing is in your care")).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);

    await page.getByTestId("notification-bell").click();
    await expect(page.getByRole("dialog").getByRole("heading", { name: "Notifications", exact: true })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-bell");
  });

  test("the sign-in page fits a small screen", async ({ page }) => {
    await page.goto("/login");
    await expect(page.getByRole("heading", { level: 1, name: "Sign in to CivicDesk" })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-login");
  });
});

test.describe("the admin screens on a phone", () => {
  test("people, their roles and the form to invite them all fit", async ({ page }) => {
    await signInFromStart(page, seed.admin.email);
    await page.goto(`/i/${seed.institution.id}/members`);
    await expect(page.getByTestId("member-row").first()).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-members");

    await page.getByRole("button", { name: "Invite a person" }).click();
    const form = page.getByRole("dialog", { name: "Invite a person" });
    await expect(form.getByRole("checkbox", { name: "Staff", exact: true })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-member-invite");
    // The buttons stay in reach under a long form.
    await expect(form.getByRole("button", { name: "Make invitation link" })).toBeInViewport();
    await form.getByRole("button", { name: "Cancel" }).click();

    await page.goto(`/i/${seed.institution.id}/departments`);
    await expect(page.getByRole("heading", { level: 1, name: "Departments" })).toBeVisible();
    await expect(page.getByRole("region", { name: "Departments" })).toHaveAttribute("aria-busy", "false");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-departments");
  });

  test("the platform console fits too", async ({ page }) => {
    await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);
    await page.goto("/platform/institutions");
    await expect(page.getByRole("region", { name: "Institutions" }).getByRole("link").nth(2)).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-platform-institutions");

    await page.goto(`/platform/institutions/${seed.pending.id}`);
    await expect(page.getByRole("heading", { level: 1, name: seed.pending.name })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-institution");

    await page.getByRole("button", { name: "Close permanently" }).click();
    await expect(page.getByRole("alertdialog")).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-institution-close");
  });
});

test.describe("cases on a phone", () => {
  const desk = seed.desk;
  const base = `/i/${desk.institution.id}`;
  const title = `Phone on the desk has no dial tone (${seed.tag})`;
  /** Pages that were left stay alive, hidden: only what can be seen counts. */
  const seen = (locator: Locator) => locator.filter({ visible: true });
  let caseUrl = "";

  test("a member of staff reports a problem and follows it", async ({ page }) => {
    await signInFromStart(page, desk.reporter.email);
    const own = page.getByRole("region", { name: "Your open cases" });
    await expect(own).toBeVisible();
    await expect(own.getByRole("status")).toHaveCount(0);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-home-staff");

    await page.getByRole("button", { name: "Report a problem" }).click();
    const form = page.getByRole("dialog", { name: "Report a case" });
    await form.getByRole("radio", { name: "Something is broken" }).check();
    await form.getByRole("button", { name: new RegExp(desk.laptop.assetNumber) }).click();
    await expect(form.getByTestId("chosen-equipment")).toBeVisible();
    await form.getByRole("button", { name: "Choose something else" }).click();
    await form.getByLabel("Describe the equipment (optional)").fill("Desk telephone, Finance Division");
    await form.getByLabel("In a few words").fill(title);
    await form.getByLabel("What happened?").fill("There is no sound at all when the handset is lifted.");
    await form.getByLabel("Category").selectOption({ label: "Something else" });
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-case-report-form");
    // The buttons stay in reach under a long form.
    await expect(form.getByRole("button", { name: "Send report" })).toBeInViewport();
    await form.getByRole("button", { name: "Send report" }).click();

    await expect(seen(page.getByRole("heading", { level: 1, name: title }))).toBeVisible();
    await expect(seen(page.getByTestId("case-history"))).toContainText("reported this case");
    caseUrl = new URL(page.url()).pathname;
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-case-own");

    await seen(page.getByRole("button", { name: "Withdraw this case" })).click();
    await expect(page.getByRole("alertdialog")).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await page.getByRole("alertdialog").getByRole("button", { name: "Cancel", exact: true }).click();

    await page.goto(`${base}/cases`);
    await expect(seen(page.getByTestId("case-row")).first()).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-cases-own");
  });

  test("IT staff see their numbers, the list with its filters, and a case with its steps", async ({ page }) => {
    expect(caseUrl, "the case reported in the test before this one").not.toBe("");
    await signInFromStart(page, desk.officer.email);
    await expect(page.getByRole("heading", { name: "Cases right now" })).toBeVisible();
    await expect(page.getByTestId("number-open")).not.toHaveText("");
    await expect(
      page.getByRole("region", { name: "Waiting for someone to take them" }).getByTestId("case-row").first(),
    ).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-home-officer");

    await page.goto(`${base}/cases?view=all`);
    await expect(seen(page.getByTestId("case-row")).first()).toBeVisible();
    await seen(page.getByRole("button", { name: "More filters" })).click();
    await expect(seen(page.getByRole("combobox", { name: "Kind" }))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-cases");

    await page.goto(caseUrl);
    await expect(seen(page.getByRole("heading", { level: 1, name: title }))).toBeVisible();
    await expect(seen(page.getByRole("button", { name: "Inspect it here" }))).toBeVisible();
    await expect(seen(page.getByTestId("case-progress"))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-case-officer");

    await seen(page.getByRole("button", { name: "More actions" })).click();
    await expect(page.getByRole("menuitem", { name: "Cancel case" })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await page.keyboard.press("Escape");

    await seen(page.getByRole("button", { name: "Send away for repair" })).click();
    await expect(page.getByRole("alertdialog", { name: "Send the equipment away for repair?" })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-case-question");
  });
});

test.describe("letters and transfers on a phone", () => {
  const post = seed.post;
  const base = `/i/${post.institution.id}`;
  const api = `/institutions/${post.institution.id}`;
  const seen = (locator: Locator) => locator.filter({ visible: true });
  const today = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Colombo" }).format(new Date());
  const PNG = Buffer.from(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==",
    "base64",
  );

  test.describe.configure({ mode: "serial" });

  test("IT staff enter a letter, attach a photograph of it and record that another was sent", async ({ page }) => {
    await signInFromStart(page, post.officer.email);
    await page.goto(`${base}/letters`);
    await expect(seen(page.getByRole("heading", { level: 1, name: "Letters" }))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-letters-empty");

    const subject = `Request to repair a desktop computer (phone ${seed.tag})`;
    await seen(page.getByRole("button", { name: "Enter a letter" })).first().click();
    const form = page.getByRole("dialog", { name: "Enter a letter" });
    await form.getByRole("radio", { name: "It came in" }).check();
    await form.getByLabel("Subject").fill(subject);
    await form.getByLabel("Who is it from?").fill("Officer in Charge, Kandy District Office");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-letter-form");
    // The buttons stay in reach under a long form.
    await expect(form.getByRole("button", { name: "Enter letter" })).toBeInViewport();
    await form.getByRole("button", { name: "Enter letter" }).click();

    await expect(seen(page.getByRole("heading", { level: 1, name: subject }))).toBeVisible();
    const letterId = new URL(page.url()).pathname.split("/").pop() ?? "";
    await seen(page.getByTestId("file-drop")).getByTestId("file-input").setInputFiles({
      name: "photo-of-the-letter.png",
      mimeType: "image/png",
      buffer: PNG,
    });
    await expect(seen(page.getByTestId("file-row"))).toHaveCount(1);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-letter");

    await seen(page.getByRole("button", { name: "Open photo-of-the-letter.png" })).click();
    const viewer = page.getByRole("dialog", { name: "photo-of-the-letter.png" });
    await expect(viewer.getByRole("img", { name: "photo-of-the-letter.png" })).toBeVisible();
    await expect(viewer.getByRole("button", { name: "Download" })).toBeInViewport();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-file-open");
    await viewer.getByRole("button", { name: "Close" }).click();
    await expect(viewer).toBeHidden();

    await seen(page.getByTestId("letter-cases")).getByRole("button", { name: "Link to a case" }).click();
    const picker = page.getByRole("dialog", { name: /Which case is IN-.* about\?/ });
    await picker.getByLabel("Find a case").fill("will not start");
    await expect(picker.getByRole("button", { name: new RegExp(post.repair.caseNumber) })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await picker.getByRole("button", { name: new RegExp(post.repair.caseNumber) }).click();
    await expect(picker).toBeHidden();
    await expect(seen(page.getByTestId("letter-cases")).getByTestId("case-ref")).toContainText(post.repair.caseNumber);
    expect(letterId).not.toBe("");

    // A letter that is going out, with its one big next step.
    const outgoing = await callApi<{ id: string }>(page, "POST", `${api}/letters`, {
      direction: "OUTGOING",
      referenceNumber: `DS/IT/phone/${seed.tag}`,
      subject: `Covering letter for a repair (phone ${seed.tag})`,
      letterDate: today,
      correspondent: "Director (IT), Head Office",
    });
    await page.goto(`${base}/letters/${outgoing.id}`);
    await expect(seen(page.getByRole("button", { name: "Record that it was sent" }))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await seen(page.getByRole("button", { name: "Record that it was sent" })).click();
    const sending = page.getByRole("dialog", { name: /Record that OUT-.* was sent/ });
    await expect(sending.getByRole("button", { name: "Record as sent" })).toBeInViewport();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-letter-send");
    await sending.getByRole("button", { name: "Cancel", exact: true }).click();
    await expect(sending).toBeHidden();

    await page.goto(`${base}/letters`);
    await expect(seen(page.getByTestId("letter-row"))).toHaveCount(2);
    await seen(page.getByRole("button", { name: "More filters" })).click();
    await expect(seen(page.getByLabel("Dated from"))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-letters");
  });

  test("IT staff ask for a transfer, record that it left, and see it on the case", async ({ page }) => {
    await signInFromStart(page, post.officer.email);
    await expect(page.getByTestId("number-transfers-waiting")).not.toHaveText("");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-home-officer-transfers");

    // From the case: the equipment is filled in already.
    await page.goto(`${base}/cases/${post.repair.id}`);
    const transfers = seen(page.getByTestId("case-transfers"));
    await transfers.getByRole("button", { name: "Ask for a transfer" }).click();
    const form = page.getByRole("dialog", { name: "Ask for a transfer" });
    await expect(form.getByTestId("chosen-equipment")).toContainText(post.desktop.assetNumber);
    await form.getByLabel("Why is it being moved?").fill("To be repaired at head office.");
    const to = form.getByRole("group", { name: "Where is it going?" });
    await to.getByRole("combobox", { name: "Location" }).selectOption({ label: post.headOffice.name });
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-transfer-form");
    await expect(form.getByRole("button", { name: "Ask for transfer" })).toBeInViewport();
    await form.getByRole("button", { name: "Ask for transfer" }).click();
    await expect(form).toBeHidden();
    await expect(transfers.getByTestId("case-transfer")).toHaveCount(1);
    await expect(seen(page.getByTestId("case-letters")).getByTestId("case-letter")).toHaveCount(1);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-case-letters-transfers");

    await transfers.getByTestId("case-transfer").getByRole("link").first().click();
    await expect(seen(page.getByTestId("whereabouts"))).toContainText("It has not left yet");
    await expect(seen(page.getByTestId("transfer-progress"))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-transfer-waiting");

    await seen(page.getByRole("button", { name: "Record that it left" })).click();
    const leaving = page.getByRole("dialog", { name: /Record that TR-.* left/ });
    await leaving.getByLabel("Who handed it over?").fill("S. Perera (Kandy)");
    await leaving.getByLabel("Who or what is carrying it?").fill("Office vehicle");
    expect(await fitsTheScreen(page)).toBe(true);
    await expect(leaving.getByRole("button", { name: "Record as left" })).toBeInViewport();
    await leaving.getByRole("button", { name: "Record as left" }).click();
    await expect(leaving).toBeHidden();
    await expect(seen(page.getByTestId("whereabouts"))).toContainText("On its way from");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-transfer-on-the-way");

    await seen(page.getByRole("button", { name: "More actions" })).click();
    await expect(page.getByRole("menuitem", { name: "Correct details" })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await page.keyboard.press("Escape");

    await page.goto(`${base}/transfers`);
    await expect(seen(page.getByTestId("transfer-row"))).toHaveCount(1);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-transfers");
  });

  test("the person who reported the case sees where their equipment is", async ({ page }) => {
    await signInFromStart(page, post.reporter.email);
    await page.goto(`${base}/cases/${post.repair.id}`);
    await expect(seen(page.getByTestId("case-transfers")).getByTestId("case-transfer-where")).toContainText("On its way");
    await expect(seen(page.getByTestId("case-letters")).getByTestId("case-letter")).toHaveCount(1);
    // Basic facts only: nothing to open, nothing to do.
    await expect(seen(page.getByTestId("case-transfers")).getByRole("link")).toHaveCount(0);
    await expect(seen(page.getByRole("button", { name: "Ask for a transfer" }))).toHaveCount(0);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-case-staff-transfers");
  });
});

test.describe("assets on a phone", () => {
  const store = seed.store;
  const base = `/i/${store.institution.id}`;
  const seen = (locator: Locator) => locator.filter({ visible: true });

  test("whoever keeps the register finds, enters and gives out equipment", async ({ page }) => {
    await signInFromStart(page, store.keeper.email);
    await expect(page.getByTestId("number-assets-in-register")).not.toHaveText("");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-home-asset-manager");

    await page.goto(`${base}/assets`);
    await expect(seen(page.getByTestId("asset-row")).first()).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await seen(page.getByRole("button", { name: "More filters" })).click();
    await expect(seen(page.getByRole("combobox", { name: "Warranty" }))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-assets");

    await seen(page.getByRole("button", { name: "Enter equipment" })).first().click();
    const form = page.getByRole("dialog", { name: "Enter equipment" });
    const name = `Lenovo ThinkCentre desktop, entered on a phone ${seed.tag}`;
    await form.getByLabel("What kind of equipment?").selectOption({ label: "Desktop computer" });
    await form.getByLabel("Make and model").fill(name);
    await form.getByLabel("Where is it kept?").selectOption({ label: store.headOffice.name });
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-asset-form");
    await expect(form.getByRole("button", { name: "Enter in register" })).toBeInViewport();
    await form.getByRole("button", { name: "Enter in register" }).click();
    await expect(form).toBeHidden();

    // Its page: who has it comes first, and the steps are within reach.
    await expect(page.getByRole("heading", { level: 1, name }).filter({ visible: true })).toBeVisible();
    await expect(seen(page.getByTestId("whereabouts"))).toContainText("Nobody holds it.");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-asset-detail");

    await seen(page.getByRole("button", { name: "Give to someone" })).click();
    const giving = page.getByRole("dialog", { name: /Give AST-.* to someone/ });
    await giving.getByRole("radio", { name: /A department as a whole/ }).check();
    await giving.getByRole("combobox", { name: /^Department/ }).selectOption({ label: store.administration.name });
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-asset-give");
    await expect(giving.getByRole("button", { name: "Give", exact: true })).toBeInViewport();
    await giving.getByRole("button", { name: "Give", exact: true }).click();
    await expect(giving).toBeHidden();
    await expect(seen(page.getByTestId("whereabouts"))).toContainText(`It is with ${store.administration.name}.`);
    await expect(seen(page.getByTestId("asset-story"))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);

    await seen(page.getByRole("button", { name: "More actions" })).click();
    await expect(page.getByRole("menuitem", { name: "Record disposal" })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-asset-actions");
    // A mistake made on the way is withdrawn again, so the register is left as it was found.
    await page.getByRole("menuitem", { name: "Withdraw entry" }).click();
    const withdrawing = page.getByRole("alertdialog", { name: /Withdraw AST-.*\?/ });
    await withdrawing.getByLabel("Why was it a mistake?").fill("Entered only to try the phone.");
    expect(await fitsTheScreen(page)).toBe(true);
    await withdrawing.getByRole("button", { name: "Withdraw the entry" }).click();
    await expect(withdrawing).toBeHidden();
    await expect(seen(page.getByText("This entry was withdrawn"))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
  });

  test("a member of staff sees the equipment in their care", async ({ page }) => {
    await signInFromStart(page, store.clerk.email);
    await expect(seen(page.getByTestId("your-equipment"))).toContainText(store.printer.description);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-home-staff-equipment");

    await page.goto(`${base}/assets`);
    await expect(seen(page.getByTestId("held-asset"))).toHaveCount(1);
    await expect(seen(page.getByRole("button", { name: /Report a problem with/ }))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-my-equipment");
  });

  test("a department's manager sees what the department holds", async ({ page }) => {
    await signInFromStart(page, store.manager.email);
    await page.goto(`${base}/assets`);
    await expect(seen(page.getByTestId("department-equipment")).getByTestId("held-asset")).toHaveCount(2);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-my-equipment-department");
  });
});

test.describe("incidents and problems on a phone", () => {
  const watch = seed.watch;
  const base = `/i/${watch.institution.id}`;
  const seen = (locator: Locator) => locator.filter({ visible: true });
  let ongoing: Ongoing | undefined;

  test.describe.configure({ mode: "serial" });

  test("IT staff write an incident down, move it on and add an update", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, watch.officer.email);
    ongoing = await prepareOngoing(page, seed, "phone");
    await page.goto(base);
    await expect(seen(page.getByTestId("number-incidents-current"))).toHaveText("2");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-home-incidents");

    await page.goto(`${base}/incidents`);
    await expect(seen(page.getByTestId("incident-row"))).toHaveCount(2);
    expect(await fitsTheScreen(page)).toBe(true);
    await seen(page.getByRole("button", { name: "More filters" })).click();
    await expect(seen(page.getByRole("combobox", { name: "Place" }))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-incidents");

    await seen(page.getByRole("button", { name: "Write down an incident" })).first().click();
    const form = page.getByRole("dialog", { name: "Write down an incident" });
    const title = `Internet is down at head office, written on a phone (${seed.tag})`;
    await form.getByLabel("What is wrong?").fill(title);
    await form.getByRole("combobox", { name: /^What kind of disruption/ }).selectOption({ label: "Internet" });
    await form.getByRole("radio", { name: /^Medium/ }).check();
    await form.getByTestId("incident-places").getByRole("checkbox", { name: watch.headOffice.name }).check();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-incident-form");
    await expect(form.getByRole("button", { name: "Write it down" })).toBeInViewport();
    await form.getByRole("button", { name: "Write it down" }).click();
    await expect(form).toBeHidden();

    // Its page: how things stand comes first, the next step is within reach.
    await expect(seen(page.getByRole("heading", { level: 1, name: title }))).toBeVisible();
    await expect(seen(page.getByTestId("incident-standing"))).toContainText("Down for");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-incident-detail");

    await seen(page.getByRole("button", { name: "It is put right" })).click();
    const fixing = page.getByRole("dialog", { name: /^INC-.* is put right$/ });
    await fixing.getByLabel("What put it right?").fill("The router was restarted.");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-incident-put-right");
    await expect(fixing.getByRole("button", { name: "Record that it is put right" })).toBeInViewport();
    await fixing.getByRole("button", { name: "Record that it is put right" }).click();
    await expect(fixing).toBeHidden();
    await expect(seen(page.getByTestId("incident-standing"))).toContainText("Worked again after");

    await seen(page.getByRole("textbox", { name: "Add an update" })).fill("It has held for ten minutes.");
    await seen(page.getByRole("button", { name: "Add update" })).click();
    await expect(seen(page.getByTestId("timeline")).locator('li[data-kind="update"]')).toContainText("It has held for ten minutes.");
    expect(await fitsTheScreen(page)).toBe(true);

    await seen(page.getByRole("button", { name: "More actions" })).click();
    await expect(page.getByRole("menuitem", { name: "It broke again" })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await page.keyboard.press("Escape");

    // The one that is still down, with its cases and the problem behind it.
    await page.goto(`${base}/incidents/${ongoing.outage.id}`);
    await expect(seen(page.getByTestId("problems-behind"))).toContainText(ongoing.problem.title);
    await expect(seen(page.getByTestId("incident-cases")).getByRole("button", { name: /^Take off IT-/ })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-incident-down");
  });

  test("everyone sees what is disrupted before reporting it again", async ({ page }) => {
    await signInFromStart(page, watch.reporter.email);
    await expect(seen(page.getByTestId("disruption-notice"))).toContainText("The file server cannot be reached");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-home-disruptions");

    await seen(page.getByRole("button", { name: "Report a problem" })).click();
    const reporting = page.getByRole("dialog", { name: "Report a case" });
    await expect(reporting.getByTestId("disruption-notice")).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-case-form-disruptions");
    await reporting.getByRole("button", { name: "Cancel", exact: true }).click();
    await expect(reporting).toBeHidden();

    await page.goto(`${base}/incidents`);
    await expect(seen(page.getByTestId("disruption"))).toHaveCount(2);
    await expect(seen(page.getByTestId("disruption")).first()).toContainText("Major");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-service-status");
  });

  test("IT staff follow a problem, its actions and what repeats", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, watch.officer.email);
    const { problem, action } = ongoing ?? (await prepareOngoing(page, seed, "phone"));

    await page.goto(`${base}/problems`);
    await expect(seen(page.getByTestId("problem-row")).first()).toContainText(problem.title);
    await expect(seen(page.getByTestId("shortcut-actions"))).toContainText("1 open");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-problems");

    await seen(page.getByTestId("problem-row")).first().click();
    await expect(seen(page.getByRole("heading", { level: 1, name: problem.title }))).toBeVisible();
    // Five steps do not fit side by side: the line under the bars says where it is.
    await expect(seen(page.getByTestId("problem-progress"))).toContainText("Step 3 of 5");
    await expect(seen(page.getByTestId("problem-progress"))).toContainText("Cause known");
    await expect(seen(page.getByTestId("resolve-blocked"))).toBeVisible();
    await expect(seen(page.getByTestId("problem-action"))).toHaveCount(2);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-problem-detail");

    await seen(page.getByTestId("problem-actions")).getByRole("button", { name: "Add an action" }).click();
    const asking = page.getByRole("dialog", { name: "Add a corrective action" });
    await asking.getByLabel("What is to be done?").fill("Clean the dust filters");
    await asking.getByRole("combobox", { name: /^Who does it/ }).selectOption({ label: watch.reporter.displayName });
    await asking.getByLabel("By when?").fill(dayFromToday(20));
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-problem-action-form");
    await expect(asking.getByRole("button", { name: "Add the action" })).toBeInViewport();
    await asking.getByRole("button", { name: "Add the action" }).click();
    await expect(asking).toBeHidden();
    await expect(seen(page.getByTestId("problem-action"))).toHaveCount(3);

    await seen(page.getByRole("button", { name: `Mark as done: ${action}` })).click();
    const done = page.getByRole("alertdialog", { name: "Was this done?" });
    expect(await fitsTheScreen(page)).toBe(true);
    await done.getByRole("button", { name: "Mark as done" }).click();
    await expect(done).toBeHidden();
    await expect(seen(page.getByTestId("problem-action")).filter({ hasText: action })).toHaveAttribute("data-status", "DONE");
    expect(await fitsTheScreen(page)).toBe(true);

    await page.goto(`${base}/problems/repeats`);
    await expect(seen(page.getByTestId("repeat-line"))).toHaveCount(2);
    await seen(page.getByTestId("repeat-line")).first().getByText("Show them").click();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-problem-repeats");

    await page.goto(`${base}/problems/actions`);
    await expect(seen(page.getByTestId("open-action"))).toHaveCount(1);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-problem-open-actions");
  });
});

test.describe("procurement on a phone", () => {
  const depot = seed.depot;
  const base = `/i/${depot.institution.id}`;
  const seen = (locator: Locator) => locator.filter({ visible: true });
  const title = `Two monitors for the cashier, written on a phone (${seed.tag})`;

  test.describe.configure({ mode: "serial" });

  test("a request is written with its rows, and a quotation added", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, depot.officer.email);
    await expect(seen(page.getByTestId("number-procurement-to-order"))).toHaveText("1");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-home-procurement");

    await page.goto(`${base}/procurement`);
    await expect(seen(page.getByTestId("procurement-row"))).toHaveCount(4);
    expect(await fitsTheScreen(page)).toBe(true);
    await seen(page.getByRole("button", { name: /More filters/ })).click();
    await expect(seen(page.getByRole("combobox", { name: "Department" }))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-procurement");

    await seen(page.getByRole("button", { name: "Write a request", exact: true })).first().click();
    const form = page.getByRole("dialog", { name: "Write a request" });
    await form.getByLabel("What is needed?").fill(title);
    await form.getByRole("radio", { name: /^Equipment/ }).check();
    await form.getByLabel("Why is it needed?").fill("The cashier's two monitors flicker and cannot be read in the afternoon.");
    await form.getByLabel("For which department?").selectOption({ label: depot.finance.name });
    const row = (index: number) => form.getByTestId("request-item").nth(index);
    await row(0).getByLabel("What", { exact: true }).fill("24-inch monitor");
    await row(0).getByLabel("How many").fill("2");
    await row(0).getByLabel("Estimated price each (Rs)").fill("46,500");
    await form.getByRole("button", { name: "Add a row" }).click();
    await row(1).getByLabel("What", { exact: true }).fill("HDMI cable, 2 m");
    await row(1).getByLabel("How many").fill("2");
    await row(1).getByLabel("Estimated price each (Rs)").fill("1,250");
    await expect(form.getByTestId("request-total")).toHaveText("Rs. 95,500.00");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-procurement-form");
    await expect(form.getByRole("button", { name: "Save as a draft" })).toBeInViewport();
    await form.getByRole("button", { name: "Save as a draft" }).click();
    await expect(form).toBeHidden();

    // Its page: how things stand comes first, and the next step is within reach.
    await expect(seen(page.getByRole("heading", { level: 1, name: title }))).toBeVisible();
    await expect(seen(page.getByTestId("procurement-standing"))).toContainText("Being written.");
    // Seven steps do not fit side by side: the line under the bars says where it is.
    await expect(seen(page.getByTestId("procurement-progress"))).toContainText("Step 1 of 7");
    await expect(seen(page.getByTestId("procurement-progress"))).toContainText("Being written");
    await expect(seen(page.getByTestId("procurement-item"))).toHaveCount(2);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-procurement-draft");

    const quotations = seen(page.getByTestId("quotations"));
    await quotations.getByRole("button", { name: "Add a quotation" }).click();
    const adding = page.getByRole("dialog", { name: "Add a quotation" });
    await adding.getByLabel("Supplier", { exact: true }).fill("Singer Business Solutions");
    await adding.getByLabel("Amount (Rs)").fill("93,800");
    await adding.getByLabel("Valid until").fill(dayFromToday(30));
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-procurement-quotation-form");
    await expect(adding.getByRole("button", { name: "Add the quotation" })).toBeInViewport();
    await adding.getByRole("button", { name: "Add the quotation" }).click();
    await expect(adding).toBeHidden();

    const quotation = seen(page.getByTestId("quotation")).filter({ hasText: "Singer Business Solutions" });
    await quotation.getByRole("button", { name: /^Recommend this one/ }).click();
    const recommending = page.getByRole("alertdialog", { name: "Recommend the quotation of Singer Business Solutions?" });
    expect(await fitsTheScreen(page)).toBe(true);
    await recommending.getByRole("button", { name: "Recommend it" }).click();
    await expect(recommending).toBeHidden();
    await expect(quotation).toHaveAttribute("data-recommended", "true");
    await quotation.getByRole("button", { name: "Scanned copies (0)" }).click();
    await expect(quotation).toContainText("No scanned copy yet.");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-procurement-quotations");

    await seen(page.getByRole("button", { name: "Hand in", exact: true })).click();
    const handing = page.getByRole("alertdialog", { name: /^Hand in PR-/ });
    expect(await fitsTheScreen(page)).toBe(true);
    await handing.getByRole("button", { name: "Hand it in" }).click();
    await expect(handing).toBeHidden();
    await expect(seen(page.getByTestId("procurement-state"))).toContainText("Handed in");
    await seen(page.getByRole("button", { name: "More actions" })).click();
    await expect(page.getByRole("menuitem", { name: "Take it back to change it" })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await page.keyboard.press("Escape");
  });

  test("whoever decides is told so on the home page, and approves", async ({ page }) => {
    await signInFromStart(page, depot.manager.email);
    await expect(seen(page.getByTestId("number-procurement-deciding"))).toHaveText("2");
    expect(await fitsTheScreen(page)).toBe(true);
    await seen(page.getByTestId("number-procurement-deciding")).click();
    await expect(seen(page.getByTestId("procurement-row"))).toHaveCount(2);
    await expect(seen(page.getByTestId("your-turn"))).toHaveCount(1);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-procurement-deciding");

    await seen(page.getByTestId("procurement-row")).filter({ hasText: depot.waiting.title }).click();
    await expect(seen(page.getByRole("heading", { level: 1, name: depot.waiting.title }))).toBeVisible();
    const box = seen(page.getByTestId("decision-box"));
    await expect(box).toContainText(`does ${depot.records.name} want this?`);
    await expect(seen(page.getByTestId("quotation"))).toHaveCount(2);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-procurement-decision");

    await box.getByRole("button", { name: "Approve", exact: true }).click();
    const approving = page.getByRole("alertdialog", { name: `Approve ${depot.waiting.requestNumber}?` });
    await approving.getByLabel("Anything to add?").fill("Needed before the stock count.");
    expect(await fitsTheScreen(page)).toBe(true);
    await expect(approving.getByRole("button", { name: "Approve it" })).toBeInViewport();
    await approving.getByRole("button", { name: "Approve it" }).click();
    await expect(approving).toBeHidden();
    await expect(page.getByText(`${depot.waiting.requestNumber} was approved for the department.`, { exact: false })).toBeVisible();
    await expect(seen(page.getByTestId("procurement-progress"))).toContainText("Step 3 of 7");
    await expect(seen(page.getByTestId("decision-box"))).toHaveCount(0);
    expect(await fitsTheScreen(page)).toBe(true);
  });

  test("what was ordered arrives and goes into the asset register", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, depot.keeper.email);
    await page.goto(`${base}/procurement?view=onOrder`);
    await expect(seen(page.getByTestId("procurement-row"))).toHaveCount(1);
    await expect(seen(page.getByTestId("procurement-row"))).toContainText("Late");
    expect(await fitsTheScreen(page)).toBe(true);
    await seen(page.getByTestId("procurement-row")).click();
    await expect(seen(page.getByRole("heading", { level: 1, name: depot.late.title }))).toBeVisible();
    await expect(seen(page.getByTestId("procurement-standing"))).toContainText("It should have arrived by now.");
    await expect(seen(page.getByTestId("procurement-order"))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-procurement-late");

    await seen(page.getByRole("button", { name: "Record that it arrived" })).click();
    const receiving = page.getByRole("dialog", { name: `Record that ${depot.late.requestNumber} arrived` });
    await receiving.getByLabel("Delivery note or invoice number").fill("LC/DN/9004");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-procurement-receipt-form");
    await expect(receiving.getByRole("button", { name: "Record that it arrived" })).toBeInViewport();
    await receiving.getByRole("button", { name: "Record that it arrived" }).click();
    await expect(receiving).toBeHidden();
    await expect(seen(page.getByTestId("procurement-item-entered"))).toHaveText("0 of 1 entered in the asset register");
    expect(await fitsTheScreen(page)).toBe(true);

    await seen(page.getByRole("button", { name: /^Enter in the asset register/ })).click();
    const entering = page.getByRole("dialog", { name: "Enter in the asset register" });
    await entering.getByLabel("What kind of equipment is it?").selectOption("PRINTER");
    await entering.getByLabel("Where is it kept?").selectOption({ label: depot.headOffice.name });
    await entering.getByLabel("Serial number").fill(`SN-LBL-${seed.tag}`);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-procurement-register-form");
    await expect(entering.getByRole("button", { name: "Enter it" })).toBeInViewport();
    await entering.getByRole("button", { name: "Enter it" }).click();
    await expect(entering).toBeHidden();
    await expect(seen(page.getByTestId("procurement-item-entered"))).toHaveText("1 of 1 entered in the asset register");
    await expect(seen(page.getByTestId("registered-asset"))).toHaveCount(1);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-procurement-arrived");

    await seen(page.getByRole("button", { name: "Close", exact: true })).click();
    const closing = page.getByRole("alertdialog", { name: `Close ${depot.late.requestNumber}?` });
    await expect(closing).toContainText("Everything it asked for is in the asset register.");
    await closing.getByLabel("Closing note").fill("Arrived in good order.");
    expect(await fitsTheScreen(page)).toBe(true);
    await closing.getByRole("button", { name: "Close it" }).click();
    await expect(closing).toBeHidden();
    await expect(seen(page.getByTestId("procurement-ended"))).toContainText("Arrived in good order.");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-procurement-closed");
  });
});

test.describe("reports on a phone", () => {
  const tally = seed.tally;
  const base = `/i/${tally.institution.id}`;
  const seen = (locator: Locator) => locator.filter({ visible: true });
  const report = (page: Page) => seen(page.getByTestId("report"));
  const tabs = (page: Page) => seen(page.getByRole("navigation", { name: "Reports" }));

  async function counted(page: Page) {
    await expect(report(page)).toHaveAttribute("aria-busy", "false");
  }

  test("every report fits, and its numbers are read in the table under the chart", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.admin.email);
    await page.getByRole("button", { name: "Open menu" }).click();
    await page.getByRole("dialog", { name: "Menu" }).getByRole("link", { name: "Reports" }).click();
    await expect(seen(page.getByRole("heading", { level: 1, name: "Reports" }))).toBeVisible();
    await counted(page);

    await expect(seen(page.getByTestId("figure-opened"))).toContainText("4");
    await expect(report(page).getByTestId("chart").locator("svg")).toHaveCount(3);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-report-cases");

    // The tabs do not all fit: the row scrolls sideways, and the page does not.
    for (const [name, charts] of [
      ["Repair times", 1],
      ["Breakdowns", 1],
      ["Workload", 1],
      ["Assets", 2],
      ["Maintenance", 1],
    ] as const) {
      await tabs(page).getByRole("link", { name }).click();
      await expect(tabs(page).getByRole("link", { name })).toHaveAttribute("aria-current", "page");
      await counted(page);
      await expect(report(page).getByTestId("chart").locator("svg")).toHaveCount(charts);
      expect(await fitsTheScreen(page), name).toBe(true);
      await snap(page, `mobile-report-${name.toLowerCase().replace(" ", "-")}`);
    }

    // A wide table is still all there.
    await tabs(page).getByRole("link", { name: "Assets" }).click();
    await counted(page);
    await seen(page.getByRole("group", { name: "Split by" })).getByRole("button", { name: "Location" }).click();
    const table = report(page).getByRole("region", { name: "Assets, by location: the numbers" });
    await expect(table.getByRole("row", { name: "Kandy District Office 1 25% Rs. 285,000.50", exact: true })).toBeVisible();
    await seen(page.getByRole("group", { name: "Show" })).getByRole("button", { name: "Purchase value" }).click();
    await expect(report(page).getByTestId("chart").first().locator("svg")).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-report-assets-value");

    // Days chosen by hand, and what is wrong with them, fit as well.
    await tabs(page).getByRole("link", { name: "Cases" }).click();
    await seen(page.getByRole("group", { name: "Period" })).getByRole("button", { name: "Choose days" }).click();
    await seen(page.getByLabel("To", { exact: true })).fill(dayFromToday(-60));
    await expect(page.getByRole("alert").filter({ hasText: "The last day is before the first day." })).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-report-period-wrong");
  });

  test("a department's manager is told whose numbers they see", async ({ page }) => {
    await signInFromStart(page, tally.manager.email);
    await page.goto(`${base}/reports`);
    await counted(page);
    await expect(report(page).getByText(`For ${tally.records.name}`, { exact: true })).toBeVisible();
    await expect(seen(page.getByTestId("figure-opened"))).toContainText("2");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-report-manager");
  });
});

test.describe("the audit logs on a phone", () => {
  const tally = seed.tally;
  const base = `/i/${tally.institution.id}`;
  const seen = (locator: Locator) => locator.filter({ visible: true });
  const log = (page: Page) => seen(page.getByRole("region", { name: "Audit log", exact: true }));
  const lines = (page: Page) => seen(page.getByTestId("audit-line"));
  const filters = (page: Page) => seen(page.getByRole("group", { name: "Narrow the log" }));

  async function settled(page: Page) {
    await expect(log(page)).toHaveAttribute("aria-busy", "false");
  }

  test("an institution's log is read top to bottom, narrowed, and nothing overflows", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, tally.admin.email);
    await page.getByRole("button", { name: "Open menu" }).click();
    await page.getByRole("dialog", { name: "Menu" }).getByRole("link", { name: "Audit log" }).click();
    await expect(seen(page.getByRole("heading", { level: 1, name: "Audit log" }))).toBeVisible();
    await settled(page);
    expect(await lines(page).count()).toBeGreaterThan(20);
    // The longest things in it, an email address and a long sentence, wrap instead of pushing the page wide.
    await expect(lines(page).filter({ hasText: tally.clerk.email }).first()).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-audit-log");

    await filters(page).getByRole("combobox", { name: "Area" }).selectOption({ label: "Cases" });
    await expect(page).toHaveURL(/[?&]area=CASE\b/);
    await settled(page);
    const closed = lines(page).filter({ hasText: "The fuser unit was replaced on site." });
    await expect(closed.getByTestId("audit-who")).toHaveText(tally.officer.displayName);
    expect(await fitsTheScreen(page)).toBe(true);

    await closed.getByRole("link", { name: /Everything done to this/ }).click();
    await expect(page).toHaveURL(/[?&]subject=/);
    await settled(page);
    await expect(lines(page)).toHaveCount(4);
    await expect(seen(page.getByRole("link", { name: "Show the whole log" }))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-audit-log-one-record");

    // Days the wrong way round, and what is said about them, fit as well.
    await page.goto(`${base}/audit-log?from=${dayFromToday(-2)}`);
    await settled(page);
    await filters(page).getByLabel("To").fill(dayFromToday(-30));
    await expect(filters(page).getByRole("alert")).toContainText("The last day is before the first day.");
    await expect(seen(page.getByRole("button", { name: "Download as CSV" }))).toBeDisabled();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-audit-log-wrong-period");

    // An address that leads nowhere.
    await page.goto(`${base}/no-such-section`);
    await expect(seen(page.getByRole("heading", { name: "We could not find that page" }))).toBeVisible();
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-not-found");
  });

  test("the platform's log fits, with its long addresses", async ({ page }) => {
    test.setTimeout(240_000);
    await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);
    await page.getByRole("button", { name: "Open menu" }).click();
    await page.getByRole("dialog", { name: "Menu" }).getByRole("link", { name: "Audit log" }).click();
    await expect(page).toHaveURL(/\/platform\/audit-log$/);
    await expect(seen(page.getByRole("heading", { level: 1, name: "Audit log" }))).toBeVisible();
    await settled(page);
    await expect(lines(page).first()).toHaveAttribute("data-action", "SIGNED_IN");
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-platform-audit-log");

    await filters(page).getByRole("searchbox", { name: "Email or institution code" }).fill(tally.institution.code);
    await expect(page).toHaveURL(new RegExp(`[?&]ref=${tally.institution.code}\\b`));
    await settled(page);
    await expect(lines(page)).toHaveCount(3);
    await expect(lines(page).filter({ hasText: "Institution created" })).toContainText(tally.institution.name);
    expect(await fitsTheScreen(page)).toBe(true);
    await snap(page, "mobile-platform-audit-log-institution");
  });
});
