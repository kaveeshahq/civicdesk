import { expect, test } from "@playwright/test";

import { invitationUrl, menuLabels, PASSWORD, signIn, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();

test.describe("accepting an invitation", () => {
  test("a link without a token, or with a wrong one, is explained", async ({ page }) => {
    await page.goto("/invitation");
    await expect(page.getByRole("heading", { name: "This link is not complete" })).toBeVisible();

    await page.goto(invitationUrl(`${seed.institution.id}.not-a-real-secret`));
    await expect(page.getByRole("heading", { name: "This invitation link no longer works" })).toBeVisible();
    await expect(page.getByText("Ask your administrator to send a new one.")).toBeVisible();
    await snap(page, "invitation-invalid");
  });

  test("a new person chooses a password and is taken straight in", async ({ page }) => {
    await page.goto(invitationUrl(seed.newcomer.token));

    await expect(page.getByRole("heading", { name: `Join ${seed.institution.name}` })).toBeVisible();
    await expect(page.getByText("Welcome, Kamala Jayasuriya.")).toBeVisible();
    await expect(page.getByText(seed.newcomer.email)).toBeVisible();
    // The token is taken out of the address bar at once.
    await expect(page).toHaveURL(/\/invitation$/);

    const password = page.getByLabel("Choose a password");
    const confirm = page.getByLabel("Type it once more");
    const submit = page.getByRole("button", { name: "Set password and join" });

    await password.fill("short");
    await expect(page.getByText("5 of at least 12 characters")).toBeVisible();
    await confirm.fill("short");
    await submit.click();
    await expect(page.getByText("Use at least 12 characters. You have typed 5.")).toBeVisible();

    await password.fill(PASSWORD);
    await expect(page.getByText("Long enough")).toBeVisible();
    await confirm.fill(`${PASSWORD}-typo`);
    await submit.click();
    await expect(page.getByText("The two passwords are not the same.")).toBeVisible();
    await snap(page, "invitation-new-account");

    await confirm.fill(PASSWORD);
    await submit.click();

    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}$`));
    await expect(page.getByRole("heading", { level: 1 })).toContainText("Kamala");
    expect(await menuLabels(page)).toEqual(["Home", "My cases", "My equipment", "Service status"]);
  });

  test("a link that was used once does not work a second time", async ({ page }) => {
    await page.goto(invitationUrl(seed.newcomer.token));

    await expect(page.getByRole("heading", { name: "This invitation link no longer works" })).toBeVisible();
  });

  test("someone who has an account signs in to it and joins with one click", async ({ page }) => {
    await page.goto(invitationUrl(seed.officerSecondToken));

    await expect(page.getByRole("heading", { name: `Join ${seed.second.name}` })).toBeVisible();
    await expect(page.getByLabel("Choose a password")).toHaveCount(0);
    await page.getByRole("button", { name: "Sign in to accept" }).click();

    await expect(page).toHaveURL(/\/login\?next=%2Finvitation$/);
    await expect(page.getByText(`Sign in as ${seed.officer.email} to accept your invitation.`)).toBeVisible();
    await expect(page.getByLabel("Email address")).toHaveValue(seed.officer.email);
    await page.getByLabel("Password", { exact: true }).fill(PASSWORD);
    await page.getByRole("button", { name: "Sign in" }).click();

    await expect(page).toHaveURL(/\/invitation$/);
    await page.getByRole("button", { name: `Join ${seed.second.name}` }).click();

    await expect(page).toHaveURL(new RegExp(`/i/${seed.second.id}$`));
    await expect(page.getByText(`You have joined ${seed.second.name}.`)).toBeVisible();
    // In the second institution this person is ordinary staff: the menu follows the role there.
    expect(await menuLabels(page)).toEqual(["Home", "My cases", "My equipment", "Service status"]);
  });

  test("a member of two institutions can choose and switch between them", async ({ page }) => {
    await signInFromStart(page, seed.officer.email);

    await expect(page).toHaveURL(/\/institutions$/);
    await expect(page.getByRole("heading", { name: "Where would you like to work?" })).toBeVisible();
    await expect(page.getByRole("link", { name: new RegExp(seed.institution.name) })).toBeVisible();
    await expect(page.getByRole("link", { name: new RegExp(seed.second.name) })).toBeVisible();
    await snap(page, "institutions-picker");

    await page.getByRole("link", { name: new RegExp(seed.institution.name) }).click();
    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}$`));
    expect(await menuLabels(page)).toContain("Letters");

    await page.getByTestId("current-institution").first().click();
    await page.getByRole("menuitem", { name: seed.second.name }).click();
    await expect(page).toHaveURL(new RegExp(`/i/${seed.second.id}$`));
    expect(await menuLabels(page)).not.toContain("Letters");

    // Next time the app goes straight back to the institution used last.
    await page.goto("/");
    await expect(page).toHaveURL(new RegExp(`/i/${seed.second.id}$`));
  });

  test("someone signed in to a different account is asked to switch first", async ({ page }) => {
    await signInFromStart(page, seed.admin.email);
    await page.goto(invitationUrl(seed.staffSecondToken));

    await expect(page.getByText("You are signed in as someone else")).toBeVisible();
    await expect(page.getByRole("button", { name: /^Join/ })).toHaveCount(0);
    await snap(page, "invitation-wrong-account");
    await page.getByRole("button", { name: "Sign out and switch account" }).click();

    await expect(page).toHaveURL(/\/login\?next=%2Finvitation$/);
    await expect(page.getByLabel("Email address")).toHaveValue(seed.staff.email);
    await signIn(page, seed.staff.email);

    await expect(page).toHaveURL(/\/invitation$/);
    await page.getByRole("button", { name: `Join ${seed.second.name}` }).click();
    await expect(page).toHaveURL(new RegExp(`/i/${seed.second.id}$`));
    expect(await menuLabels(page)).toContain("People");
  });
});
