import { expect, test, type Page } from "@playwright/test";

import {
  joinWithNewAccount,
  menuLabels,
  panel,
  PASSWORD,
  question,
  rowAction,
  signIn,
  signInFromStart,
  snap,
  takeInvitationLink,
} from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();
const tag = seed.tag;

/**
 * The whole chain, clicked through like a person would: a Platform Administrator sets up
 * an institution, its administrator sets up the departments and the people, and a member
 * joins. The tests build on each other, so they run in order and stop at the first failure.
 */
const institution = { code: `E2N${tag}`, name: `District Secretariat Polonnaruwa ${tag}` };
const administrator = { email: `chain.admin.${tag.toLowerCase()}@e2e.civicdesk.test`, displayName: "Chandani Wickramasinghe" };
const member = { email: `chain.member.${tag.toLowerCase()}@e2e.civicdesk.test`, displayName: "Tharindu Gunasekara" };

let institutionId = "";
let administratorLink = "";
let memberLink = "";

const rows = (page: Page, testId: "member-row" | "unit-row") => page.getByTestId(testId);
const rowOf = (page: Page, testId: "member-row" | "unit-row", text: string) =>
  rows(page, testId).filter({ hasText: text });

/** A status badge on the page in view. A page that was left stays alive, hidden, so only what is seen counts. */
const badge = (page: Page, text: string) => page.getByText(text, { exact: true }).filter({ visible: true });

async function openSection(page: Page, name: string) {
  await page.getByRole("navigation", { name: "Main menu" }).getByRole("link", { name, exact: true }).click();
  await expect(page.getByRole("heading", { level: 1, name })).toBeVisible();
}

async function signInAsAdministrator(page: Page) {
  await signInFromStart(page, administrator.email);
  await expect(page).toHaveURL(new RegExp(`/i/${institutionId}$`));
}

test.describe.configure({ mode: "serial" });

test.describe("setting up an institution, from nothing to a working team", () => {
  test("the list of institutions can be searched and filtered, and the address remembers it", async ({ page }) => {
    await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);
    await openSection(page, "Institutions");
    await expect(page).toHaveURL(/\/platform\/institutions$/);

    const list = page.getByRole("region", { name: "Institutions" });
    await expect(list.getByRole("link").nth(2)).toBeVisible();
    await snap(page, "platform-institutions");

    // By name or by code, in capitals or not.
    const search = page.getByRole("searchbox", { name: "Find an institution" });
    await search.fill(seed.institution.name.toUpperCase());
    await expect(list.getByRole("link")).toHaveCount(1);
    await expect(list.getByRole("link")).toContainText(seed.institution.code);
    await search.fill(seed.pending.code.toLowerCase());
    await expect(page).toHaveURL(new RegExp(`\\?q=${seed.pending.code.toLowerCase()}$`));
    await expect(list.getByRole("link")).toHaveCount(1);
    await expect(list.getByRole("link", { name: new RegExp(seed.pending.name) })).toContainText("Being set up");

    await page.getByRole("combobox", { name: "Status" }).selectOption({ label: "Suspended" });
    await expect(page).toHaveURL(/status=SUSPENDED/);
    await expect(page.getByRole("heading", { name: "No institution matches" })).toBeVisible();
    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(page).toHaveURL(/\/platform\/institutions$/);
    await expect(list.getByRole("link").nth(2)).toBeVisible();
    await expect(search).toHaveValue("");

    // A filter that arrives in the address (a bookmark, a shared link) is applied.
    await page.goto(`/platform/institutions?status=PENDING&q=${tag}`);
    await expect(page.getByRole("combobox", { name: "Status" })).toHaveValue("PENDING");
    await expect(search).toHaveValue(tag);
    await expect(list.getByRole("link")).toHaveCount(1);
    await expect(list.getByRole("link", { name: new RegExp(seed.pending.name) })).toBeVisible();
  });

  test("a Platform Administrator creates an institution, invites its administrator and switches it on", async ({
    page,
    context,
  }) => {
    await context.grantPermissions(["clipboard-read", "clipboard-write"]);
    await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);
    await page.goto("/platform/institutions");

    await page.getByRole("button", { name: "New institution" }).click();
    const form = panel(page, "New institution");
    await expect(form).toBeVisible();

    // Nothing filled in: each field says what it needs.
    await form.getByRole("button", { name: "Create institution" }).click();
    await expect(form.getByText("Enter the name of the institution.")).toBeVisible();
    await expect(form.getByText("Enter a short code.")).toBeVisible();
    await expect(form.getByText("Choose the kind of institution.")).toBeVisible();

    await form.getByLabel("Name", { exact: true }).fill(institution.name);
    // A code typed in small letters is put right while typing.
    const code = form.getByLabel("Short code");
    await code.fill(seed.institution.code.toLowerCase());
    await expect(code).toHaveValue(seed.institution.code);
    await form.getByLabel("Kind of institution").selectOption({ label: "District or divisional secretariat" });
    await form.getByLabel("Name in Sinhala").fill("දිස්ත්‍රික් ලේකම් කාර්යාලය");
    await form.getByLabel("Email address").fill("not-an-email");
    await form.getByRole("button", { name: "Create institution" }).click();
    await expect(form.getByText("Enter an email address like name@example.gov.lk.")).toBeVisible();
    await form.getByLabel("Email address").fill("ds.polonnaruwa@example.gov.lk");

    // The code is taken: said at the code, and nothing typed is lost.
    await form.getByRole("button", { name: "Create institution" }).click();
    await expect(form.getByText("Another institution already uses this code. Choose a different one.")).toBeVisible();
    await expect(form.getByLabel("Name", { exact: true })).toHaveValue(institution.name);
    await snap(page, "institution-form-error");

    await code.fill(institution.code);
    await form.getByRole("button", { name: "Create institution" }).click();

    await expect(page).toHaveURL(/\/platform\/institutions\/[0-9a-f-]{36}$/);
    institutionId = page.url().split("/").pop() ?? "";
    await expect(page.getByRole("heading", { level: 1, name: institution.name })).toBeVisible();
    await expect(page.getByText(`${institution.name} was created. Next, invite its administrator.`)).toBeVisible();
    await expect(badge(page, "Being set up")).toBeVisible();
    await expect(page.getByRole("heading", { name: `Two steps to get ${institution.name} started` })).toBeVisible();
    await expect(page.getByText("දිස්ත්‍රික් ලේකම් කාර්යාලය")).toBeVisible();
    await expect(page.getByText("Nothing has changed yet since it was created.")).toBeVisible();
    await snap(page, "institution-new");

    // Switching on too early is explained, not just refused.
    await page.getByRole("button", { name: "Switch on" }).click();
    const early = question(page, `Switch on ${institution.name}?`);
    await early.getByRole("button", { name: "Switch on" }).click();
    await expect(early.getByText(/Invite an Institution Administrator first\./)).toBeVisible();
    await snap(page, "institution-switch-on-too-early");
    await early.getByRole("button", { name: "Cancel" }).click();
    await expect(early).toBeHidden();

    await page.getByRole("button", { name: "Invite an administrator" }).click();
    const invite = panel(page, `Invite an administrator for ${institution.name}`);
    await invite.getByRole("button", { name: "Make invitation link" }).click();
    await expect(invite.getByText("Enter the person’s name.")).toBeVisible();
    await expect(invite.getByText("Enter the person’s email address.")).toBeVisible();
    await invite.getByLabel("Full name").fill(administrator.displayName);
    await invite.getByLabel("Email address").fill(administrator.email);
    await invite.getByRole("button", { name: "Make invitation link" }).click();

    // The link is shown once, with a button to copy it.
    const ready = page.getByRole("dialog", { name: "The invitation is ready" });
    await expect(ready.getByText("This link is shown only now")).toBeVisible();
    await expect(ready.getByText(new RegExp(`Send this link to ${administrator.displayName}`))).toBeVisible();
    await snap(page, "invitation-link");
    await ready.getByRole("button", { name: "Copy link" }).click();
    await expect(ready.getByRole("button", { name: "Link copied" })).toBeVisible();
    administratorLink = await page.evaluate(() => navigator.clipboard.readText());
    expect(administratorLink).toBe(await ready.getByTestId("invitation-link").inputValue());
    expect(administratorLink).toMatch(/\/invitation#token=.+/);
    await ready.getByRole("button", { name: "Done" }).click();
    await expect(ready).toBeHidden();
    await expect(page.getByTestId("invitation-link")).toHaveCount(0);
    await expect(page.getByText(`An invitation was made for ${administrator.email}.`)).toBeVisible();

    await page.getByRole("button", { name: "Switch on" }).click();
    const sure = question(page, `Switch on ${institution.name}?`);
    await sure.getByRole("button", { name: "Switch on" }).click();
    await expect(sure).toBeHidden();
    await expect(page.getByText(`${institution.name} is switched on.`)).toBeVisible();
    await expect(badge(page, "In use")).toBeVisible();
    await expect(page.getByRole("heading", { name: /Two steps to get/ })).toHaveCount(0);
    await expect(page.getByText("Switched on", { exact: true })).toBeVisible();
    await snap(page, "institution-in-use");
  });

  test("its administrator joins, and adds the departments and locations", async ({ page }) => {
    await joinWithNewAccount(page, administratorLink, institution.name);
    await expect(page).toHaveURL(new RegExp(`/i/${institutionId}$`));
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Chandani");

    await openSection(page, "Departments");
    await expect(page.getByRole("heading", { name: "No departments yet" })).toBeVisible();
    await snap(page, "departments-empty");

    await page.getByRole("button", { name: "New department" }).first().click();
    let form = panel(page, "New department");
    await form.getByRole("button", { name: "Add department" }).click();
    await expect(form.getByText("Enter a name.")).toBeVisible();
    await expect(form.getByText("Enter a short code.")).toBeVisible();
    await form.getByLabel("Name", { exact: true }).fill("Finance Division");
    await form.getByLabel("Short code").fill("finance");
    await expect(form.getByLabel("Short code")).toHaveValue("FINANCE");
    await form.getByLabel("Name in Sinhala").fill("මුදල් අංශය");
    await form.getByLabel("Name in Tamil").fill("நிதிப் பிரிவு");
    await form.getByRole("button", { name: "Add department" }).click();
    await expect(page.getByText("Finance Division was added.")).toBeVisible();
    await expect(rowOf(page, "unit-row", "Finance Division")).toContainText("FINANCE");
    await expect(rowOf(page, "unit-row", "Finance Division")).toContainText("මුදල් අංශය");

    await page.getByRole("button", { name: "New department" }).click();
    form = panel(page, "New department");
    // Every opening starts empty: nothing is left over from the last one.
    await expect(form.getByLabel("Name", { exact: true })).toHaveValue("");
    await form.getByLabel("Name", { exact: true }).fill("Administration");
    await form.getByLabel("Short code").fill("FINANCE");
    await form.getByRole("button", { name: "Add department" }).click();
    await expect(form.getByText("Another department already uses this code. Choose a different one.")).toBeVisible();
    await form.getByLabel("Short code").fill("ADMIN");
    await form.getByRole("button", { name: "Add department" }).click();
    await expect(rows(page, "unit-row")).toHaveCount(2);

    // Closing a form with something typed in it asks first.
    await page.getByRole("button", { name: "New department" }).click();
    form = panel(page, "New department");
    await form.getByLabel("Name", { exact: true }).fill("Typed by mistake");
    await form.getByRole("button", { name: "Cancel" }).click();
    const leave = question(page, "Leave without saving?");
    await leave.getByRole("button", { name: "Keep editing" }).click();
    await expect(form.getByLabel("Name", { exact: true })).toHaveValue("Typed by mistake");
    await page.keyboard.press("Escape");
    await question(page, "Leave without saving?").getByRole("button", { name: "Leave without saving" }).click();
    await expect(form).toBeHidden();
    await expect(rows(page, "unit-row")).toHaveCount(2);

    await rowAction(page, "Administration", "Edit");
    form = panel(page, "Edit Administration");
    await form.getByLabel("Name", { exact: true }).fill("Administration Division");
    await form.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByText("The changes to Administration Division were saved.")).toBeVisible();
    await expect(rowOf(page, "unit-row", "Administration Division")).toBeVisible();

    // No longer in use: asked first, marked clearly, and easy to bring back.
    await rowAction(page, "Administration Division", "Mark as no longer in use");
    const sure = question(page, "Mark Administration Division as no longer in use?");
    await expect(sure.getByText(/nothing is deleted/)).toBeVisible();
    await sure.getByRole("button", { name: "Mark as no longer in use" }).click();
    await expect(sure).toBeHidden();
    await expect(rowOf(page, "unit-row", "Administration Division")).toContainText("No longer in use");
    await snap(page, "departments");

    await page.getByRole("combobox", { name: "Show" }).selectOption({ label: "No longer in use" });
    await expect(page).toHaveURL(/\?show=inactive$/);
    await expect(rows(page, "unit-row")).toHaveCount(1);
    await rowAction(page, "Administration Division", "Bring back into use");
    await expect(page.getByText("Administration Division is in use again.")).toBeVisible();
    await expect(page.getByRole("heading", { name: "No department matches" })).toBeVisible();
    await page.getByRole("button", { name: "Clear filters" }).click();
    await expect(rows(page, "unit-row")).toHaveCount(2);

    await page.getByRole("searchbox", { name: "Find a department" }).fill("finan");
    await expect(page).toHaveURL(/\?q=finan$/);
    await expect(rows(page, "unit-row")).toHaveCount(1);

    await openSection(page, "Locations");
    await page.getByRole("button", { name: "New location" }).first().click();
    form = panel(page, "New location");
    await form.getByLabel("Name", { exact: true }).fill("Head Office");
    await form.getByLabel("Short code").fill("hq");
    await form.getByRole("button", { name: "Add location" }).click();
    await expect(form.getByText("Choose the kind of place.")).toBeVisible();
    await form.getByLabel("Kind of place").selectOption({ label: "Head office" });
    await form.getByLabel("District").fill("Polonnaruwa");
    await form.getByLabel("Address").fill("Kachcheri Road\nPolonnaruwa");
    await snap(page, "location-form");
    await form.getByRole("button", { name: "Add location" }).click();
    await expect(page.getByText("Head Office was added.")).toBeVisible();
    await expect(rowOf(page, "unit-row", "Head Office")).toContainText("HQ · Head office · Polonnaruwa");
  });

  test("when two people edit the same department, the second is told and loses nobody's work", async ({
    page,
    context,
  }) => {
    await signInAsAdministrator(page);
    await page.goto(`/i/${institutionId}/departments`);
    await rowAction(page, "Finance Division", "Edit");
    // Its title follows the department, which is about to be renamed under it.
    const mine = panel(page, /^Edit Finance/);
    await mine.getByLabel("Name", { exact: true }).fill("Finance and Accounts");

    // Meanwhile, in another window, somebody else saves a change to the same department.
    const other = await context.newPage();
    await other.goto(`/i/${institutionId}/departments`);
    await rowAction(other, "Finance Division", "Edit");
    const theirs = panel(other, "Edit Finance Division");
    await theirs.getByLabel("Name", { exact: true }).fill("Finance Branch");
    await theirs.getByRole("button", { name: "Save changes" }).click();
    await expect(rowOf(other, "unit-row", "Finance Branch")).toBeVisible();
    await other.close();

    await mine.getByRole("button", { name: "Save changes" }).click();
    await expect(mine.getByText("Someone else changed this while you were editing")).toBeVisible();
    await snap(page, "stale-edit");
    await mine.getByRole("button", { name: "Load the latest version" }).click();
    await expect(mine.getByLabel("Name", { exact: true })).toHaveValue("Finance Branch");
    await expect(mine.getByText("Someone else changed this while you were editing")).toHaveCount(0);

    await mine.getByLabel("Name", { exact: true }).fill("Finance and Accounts");
    await mine.getByRole("button", { name: "Save changes" }).click();
    await expect(rowOf(page, "unit-row", "Finance and Accounts")).toBeVisible();
    await expect(rowOf(page, "unit-row", "Finance Branch")).toHaveCount(0);
  });

  test("the administrator invites a member, who joins with the roles and place they were given", async ({
    page,
    browser,
  }) => {
    await signInAsAdministrator(page);
    await openSection(page, "People");

    const own = rowOf(page, "member-row", administrator.email);
    await expect(own).toContainText("You");
    await expect(own).toContainText("Institution Administrator");
    await expect(own).toContainText("Active");

    // What cannot be done is explained, not hidden: nobody suspends or removes themselves.
    await page.getByRole("button", { name: `Actions for ${administrator.displayName}` }).click();
    const blocked = page.getByRole("menuitem", { name: /Suspend/ });
    await expect(blocked).toBeDisabled();
    await expect(blocked).toContainText("You cannot do this to yourself");
    await snap(page, "member-self-actions");
    await page.keyboard.press("Escape");

    await page.getByRole("button", { name: "Invite a person" }).click();
    let form = panel(page, "Invite a person");
    await form.getByRole("button", { name: "Make invitation link" }).click();
    await expect(form.getByText("Enter the person’s name.")).toBeVisible();
    await expect(form.getByText("Enter the person’s email address.")).toBeVisible();
    await expect(form.getByText("Choose at least one role.")).toBeVisible();

    await form.getByLabel("Full name").fill(member.displayName);
    // Somebody who is a member already cannot be invited twice: said at the email field.
    await form.getByLabel("Email address").fill(administrator.email);
    await form.getByRole("checkbox", { name: "Staff", exact: true }).check();
    await form.getByRole("button", { name: "Make invitation link" }).click();
    await expect(form.getByText("This person is already a member of this institution.")).toBeVisible();
    await form.getByLabel("Email address").fill(member.email);

    // Each role says what it allows, and a Department Manager without a department is warned about.
    await expect(form.getByText(/Keeps the asset register/)).toBeVisible();
    await form.getByRole("checkbox", { name: "Department Manager", exact: true }).check();
    await expect(form.getByText(/Choose their department, or they will see nothing\./)).toBeVisible();
    await form.getByLabel("Department (optional)").selectOption({ label: "Finance and Accounts" });
    await expect(form.getByText(/Choose their department, or they will see nothing\./)).toHaveCount(0);
    await form.getByLabel("Location (optional)").selectOption({ label: "Head Office" });
    await snap(page, "member-invite-form");
    await form.getByRole("button", { name: "Make invitation link" }).click();
    const firstLink = await takeInvitationLink(page);

    const invited = rowOf(page, "member-row", member.email);
    await expect(invited).toContainText("Invited");
    await expect(invited).toContainText("Department Manager");
    await expect(invited).toContainText("Staff");
    await expect(invited).toContainText("Finance and Accounts · Head Office");
    await expect(invited).toContainText("Link valid until");

    // The link got lost: "Invite again" makes a new one, and the old one stops working.
    await rowAction(page, member.displayName, "Invite again");
    form = panel(page, `Invite ${member.displayName} again`);
    await expect(form.getByLabel("Email address")).toHaveValue(member.email);
    await expect(form.getByRole("checkbox", { name: "Department Manager", exact: true })).toBeChecked();
    await expect(form.getByLabel("Department (optional)")).not.toHaveValue("");
    await form.getByRole("button", { name: "Make invitation link" }).click();
    memberLink = await takeInvitationLink(page);
    expect(memberLink).not.toBe(firstLink);

    const theirs = await browser.newContext();
    const memberPage = await theirs.newPage();
    await memberPage.goto(firstLink);
    await expect(memberPage.getByRole("heading", { name: "This invitation link no longer works" })).toBeVisible();

    await joinWithNewAccount(memberPage, memberLink, institution.name);
    await expect(memberPage).toHaveURL(new RegExp(`/i/${institutionId}$`));
    await expect(memberPage.getByRole("heading", { level: 1 })).toContainText("Tharindu");

    // A Department Manager may look at the people, but not change them.
    await openSection(memberPage, "People");
    await expect(memberPage.getByText("Only an Institution Administrator can invite people or change roles.")).toBeVisible();
    await expect(rows(memberPage, "member-row")).toHaveCount(2);
    await expect(memberPage.getByRole("button", { name: "Invite a person" })).toHaveCount(0);
    await expect(memberPage.getByRole("button", { name: /^Actions for/ })).toHaveCount(0);
    await snap(memberPage, "members-read-only");
    await openSection(memberPage, "Departments");
    await expect(memberPage.getByText("Only an Institution Administrator can change these.")).toBeVisible();
    await expect(memberPage.getByRole("button", { name: "New department" })).toHaveCount(0);
    await theirs.close();

    await page.reload();
    await expect(rowOf(page, "member-row", member.email)).toContainText("Active");
    await expect(rowOf(page, "member-row", member.email)).toContainText("Joined");
    await snap(page, "members");
  });

  test("the administrator changes roles, suspends, reinstates and removes a member", async ({ page, browser }) => {
    await signInAsAdministrator(page);
    await page.goto(`/i/${institutionId}/members`);
    const theirs = rowOf(page, "member-row", member.email);
    await expect(theirs).toBeVisible();

    // Filters live in the address, so Back undoes them.
    await page.getByRole("combobox", { name: "Role" }).selectOption({ label: "Department Manager" });
    await expect(page).toHaveURL(/\?role=DEPARTMENT_MANAGER$/);
    await expect(rows(page, "member-row")).toHaveCount(1);
    await page.getByRole("combobox", { name: "Department" }).selectOption({ label: "Administration Division" });
    await expect(page.getByRole("heading", { name: "Nobody matches these filters" })).toBeVisible();
    await page.goBack();
    await expect(rows(page, "member-row")).toHaveCount(1);
    await page.goBack();
    await expect(page).toHaveURL(/\/members$/);
    await expect(rows(page, "member-row")).toHaveCount(2);
    await expect(page.getByRole("combobox", { name: "Role" })).toHaveValue("");

    await rowAction(page, member.displayName, "Change roles and placement");
    const access = panel(page, `Roles and placement of ${member.displayName}`);
    await expect(access.getByRole("checkbox", { name: "Staff", exact: true })).toBeChecked();
    await access.getByRole("checkbox", { name: "Department Manager", exact: true }).uncheck();
    await access.getByRole("checkbox", { name: "Staff", exact: true }).uncheck();
    await access.getByRole("button", { name: "Save changes" }).click();
    await expect(access.getByText("Choose at least one role.")).toBeVisible();
    await access.getByRole("checkbox", { name: "IT Officer", exact: true }).check();
    await access.getByLabel("Location (optional)").selectOption({ label: "No location" });
    await access.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByText(`The roles and placement of ${member.displayName} were saved.`)).toBeVisible();
    await expect(theirs).toContainText("IT Officer");
    await expect(theirs).not.toContainText("Department Manager");
    await expect(theirs).not.toContainText("Head Office");

    // The change is felt on the member's very next visit: an IT Officer has the full menu.
    const memberContext = await browser.newContext();
    const memberPage = await memberContext.newPage();
    await signInFromStart(memberPage, member.email);
    expect(await menuLabels(memberPage)).toContain("Letters");

    await rowAction(page, member.displayName, "Suspend");
    let sure = question(page, `Suspend ${member.displayName}?`);
    await expect(sure.getByText(/Their roles and everything they did are kept\./)).toBeVisible();
    await snap(page, "member-suspend-confirm");
    await sure.getByRole("button", { name: "Suspend" }).click();
    await expect(sure).toBeHidden();
    await expect(page.getByText(`${member.displayName} is suspended.`)).toBeVisible();
    await expect(theirs).toContainText("Suspended");

    // Suspended means locked out at once, not at the next sign-in.
    await memberPage.goto(`/i/${institutionId}/members`);
    await expect(memberPage.getByRole("heading", { name: "This institution cannot be opened" })).toBeVisible();
    await memberContext.close();

    await rowAction(page, member.displayName, "Reinstate");
    sure = question(page, `Reinstate ${member.displayName}?`);
    await sure.getByRole("button", { name: "Reinstate" }).click();
    await expect(page.getByText(`${member.displayName} can sign in again.`)).toBeVisible();
    await expect(theirs).toContainText("Active");

    await rowAction(page, member.displayName, "Remove");
    sure = question(page, `Remove ${member.displayName}?`);
    await expect(sure.getByText(/What they did stays on record under their name\./)).toBeVisible();
    await sure.getByRole("button", { name: "Remove" }).click();
    await expect(page.getByText(`${member.displayName} was removed.`)).toBeVisible();
    await expect(theirs).toHaveCount(0);

    // Removed people are kept out of the everyday list, and found under "Removed".
    await page.getByRole("combobox", { name: "Status" }).selectOption({ label: "Removed" });
    await expect(page).toHaveURL(/\?status=REMOVED$/);
    await expect(theirs).toContainText("Removed");
    await page.getByRole("button", { name: `Actions for ${member.displayName}` }).click();
    await expect(page.getByRole("menuitem")).toHaveText(["Invite again"]);
    await page.keyboard.press("Escape");
    await page.getByRole("combobox", { name: "Status" }).selectOption({ label: "Everyone except removed" });

    // An invitation that should not have been sent is cancelled.
    await page.getByRole("button", { name: "Invite a person" }).click();
    const form = panel(page, "Invite a person");
    await form.getByLabel("Full name").fill("Sent By Mistake");
    await form.getByLabel("Email address").fill(`mistake.${tag.toLowerCase()}@e2e.civicdesk.test`);
    await form.getByRole("checkbox", { name: "Asset Manager", exact: true }).check();
    await form.getByRole("button", { name: "Make invitation link" }).click();
    await takeInvitationLink(page);
    await rowAction(page, "Sent By Mistake", "Cancel invitation");
    sure = question(page, "Cancel the invitation for Sent By Mistake?");
    await sure.getByRole("button", { name: "Cancel invitation" }).click();
    await expect(page.getByText("The invitation for Sent By Mistake was cancelled.")).toBeVisible();
    await expect(rows(page, "member-row")).toHaveCount(1);

    // The last administrator cannot give the role away and leave the institution headless.
    await rowAction(page, administrator.displayName, "Change roles and placement");
    const own = panel(page, `Roles and placement of ${administrator.displayName}`);
    await own.getByRole("checkbox", { name: "Institution Administrator", exact: true }).uncheck();
    await expect(own.getByText(/You are taking away your own Institution Administrator role\./)).toBeVisible();
    await own.getByRole("checkbox", { name: "Staff", exact: true }).check();
    await own.getByRole("button", { name: "Save changes" }).click();
    await expect(own.getByText(/This would leave the institution without a working Institution Administrator\./)).toBeVisible();
    await snap(page, "member-last-administrator");
    await own.getByRole("button", { name: "Cancel" }).click();
    await question(page, "Leave without saving?").getByRole("button", { name: "Leave without saving" }).click();
    await expect(rowOf(page, "member-row", administrator.email)).toContainText("Institution Administrator");
  });

  test("the Platform Administrator edits, suspends, reinstates and closes the institution", async ({ page, browser }) => {
    await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);
    await page.goto(`/platform/institutions/${institutionId}`);
    await expect(page.getByRole("heading", { level: 1, name: institution.name })).toBeVisible();

    // Once switched on, the code is fixed; the rest can still be changed.
    await page.getByRole("button", { name: "Edit" }).click();
    const edit = panel(page, `Edit ${institution.name}`);
    await expect(edit.getByLabel("Short code")).toHaveAttribute("readonly", "");
    await expect(edit.getByText("The code can no longer be changed, because the institution has been switched on.")).toBeVisible();
    await edit.getByLabel("Phone number").fill("027 222 2222");
    await edit.getByLabel("Address (optional)", { exact: true }).fill("Kachcheri Road\nPolonnaruwa");
    await edit.getByRole("button", { name: "Save changes" }).click();
    await expect(page.getByText(`The changes to ${institution.name} were saved.`)).toBeVisible();
    await expect(page.getByText("027 222 2222")).toBeVisible();

    // Suspending needs a reason, which goes into the history.
    await page.getByRole("button", { name: "Suspend" }).click();
    let sure = question(page, `Suspend ${institution.name}?`);
    await sure.getByRole("button", { name: "Suspend institution" }).click();
    await expect(sure.getByText("Please say why. The reason is kept on record.")).toBeVisible();
    await sure.getByLabel("Reason").fill("Annual review of the agreement is overdue.");
    await snap(page, "institution-suspend-confirm");
    await sure.getByRole("button", { name: "Suspend institution" }).click();
    await expect(sure).toBeHidden();
    await expect(page.getByText(`${institution.name} is suspended.`)).toBeVisible();
    await expect(page.getByText("Reason: Annual review of the agreement is overdue.")).toBeVisible();
    await expect(page.getByText("Nobody can be invited to an institution that is suspended or closed.")).toBeVisible();
    await expect(page.getByRole("button", { name: "Invite an administrator" })).toHaveCount(0);

    // Its administrator is locked out meanwhile, and told why.
    const theirs = await browser.newContext();
    const adminPage = await theirs.newPage();
    await adminPage.goto("/login");
    await signIn(adminPage, administrator.email, PASSWORD);
    await expect(adminPage).toHaveURL(/\/institutions$/);
    await expect(adminPage.getByText(institution.name).first()).toBeVisible();
    await expect(adminPage.getByText("Suspended", { exact: true })).toBeVisible();
    await expect(adminPage.getByRole("link", { name: new RegExp(institution.name) })).toHaveCount(0);
    await theirs.close();

    await page.getByRole("button", { name: "Reinstate" }).click();
    sure = question(page, `Reinstate ${institution.name}?`);
    await sure.getByRole("button", { name: "Reinstate" }).click();
    await expect(page.getByText(`${institution.name} is in use again.`)).toBeVisible();
    await expect(page.getByText("Reinstated", { exact: true })).toBeVisible();
    await snap(page, "institution-history");

    // Closing cannot be undone, so it asks for a reason and for the code to be typed.
    await page.getByRole("button", { name: "Close permanently" }).click();
    sure = question(page, `Close ${institution.name} for good?`);
    await sure.getByLabel("Reason").fill("Merged into the Divisional Secretariat.");
    await sure.getByLabel(`To confirm, type ${institution.code}`).fill("WRONG");
    await sure.getByRole("button", { name: "Close permanently" }).click();
    await expect(sure.getByText(`That does not match. Type ${institution.code} exactly.`)).toBeVisible();
    await snap(page, "institution-close-confirm");
    await sure.getByLabel(`To confirm, type ${institution.code}`).fill(institution.code.toLowerCase());
    await sure.getByRole("button", { name: "Close permanently" }).click();
    await expect(sure).toBeHidden();
    await expect(page.getByText(`${institution.name} is closed.`)).toBeVisible();
    await expect(badge(page, "Closed")).toBeVisible();
    await expect(page.getByText("Closed for good. Its records are kept, but it can never be used again.")).toBeVisible();
    await expect(page.getByRole("button", { name: "Edit" })).toHaveCount(0);
    await expect(page.getByRole("button", { name: /Reinstate|Suspend|Switch on|Close permanently/ })).toHaveCount(0);
    await expect(page.getByText("Reason: Merged into the Divisional Secretariat.")).toBeVisible();
    await snap(page, "institution-closed");

    await page.getByRole("link", { name: "All institutions" }).click();
    await expect(page).toHaveURL(/\/platform\/institutions$/);
    await page.getByRole("searchbox", { name: "Find an institution" }).fill(institution.code);
    await expect(page.getByRole("link", { name: new RegExp(institution.name) })).toContainText("Closed");
  });

  test("an institution that does not exist is said to be missing", async ({ page }) => {
    await signInFromStart(page, seed.platformAdmin.email, seed.platformAdmin.password);
    await page.goto("/platform/institutions/00000000-0000-4000-8000-000000000000");
    await expect(page.getByRole("heading", { name: "We could not find this institution" })).toBeVisible();
    await page.getByRole("link", { name: "All institutions" }).click();
    await expect(page).toHaveURL(/\/platform\/institutions$/);
  });
});
