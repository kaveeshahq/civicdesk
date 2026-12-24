import { expect, test } from "@playwright/test";

import { menuLabels, signIn, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();

test.describe("signing in and out", () => {
  test("the sign-in form says what is missing before anything is sent", async ({ page }) => {
    await page.goto("/login");
    await page.getByRole("button", { name: "Sign in" }).click();

    await expect(page.getByText("Enter your email address.")).toBeVisible();
    await expect(page.getByText("Enter your password.")).toBeVisible();
    await snap(page, "login-empty");
  });

  test("a wrong password is explained in plain words, and the email stays", async ({ page }) => {
    await page.goto("/login");
    await signIn(page, seed.staff.email, "this-is-not-my-password");

    await expect(page.getByRole("alert").filter({ hasText: "That email and password do not match" })).toBeVisible();
    await expect(page.getByLabel("Email address")).toHaveValue(seed.staff.email);
    await expect(page).toHaveURL(/\/login$/);
    await snap(page, "login-wrong-password");
  });

  test("an address inside the app leads to sign-in first, and back there afterwards", async ({ page }) => {
    const wanted = `/i/${seed.institution.id}/notifications`;
    await page.goto(wanted);

    await expect(page).toHaveURL(/\/login\?next=/);
    await expect(page.getByText("Please sign in to carry on.")).toBeVisible();
    await signIn(page, seed.staff.email);

    await expect(page).toHaveURL(new RegExp(`${wanted}$`));
    await expect(page.getByRole("heading", { level: 1, name: "Notifications" })).toBeVisible();
  });

  test("a member of staff lands in their institution with a short menu, and can sign out", async ({ page }) => {
    await signInFromStart(page, seed.staff.email);

    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}$`));
    await expect(page.getByRole("heading", { level: 1 })).toHaveText(/^Good (morning|afternoon|evening), Nimal$/);
    await expect(page.getByTestId("current-institution").first()).toContainText(seed.institution.name);
    expect(await menuLabels(page)).toEqual(["Home", "My cases", "My equipment", "Service status"]);
    await snap(page, "home-staff");

    await page.getByRole("button", { name: /Your account/ }).click();
    await expect(page.getByText(seed.staff.email)).toBeVisible();
    await page.getByRole("menuitem", { name: "Sign out" }).click();

    await expect(page).toHaveURL(/\/login\?reason=signed-out$/);
    await expect(page.getByText("You have signed out.")).toBeVisible();

    // Signed out really means out: the institution is closed again.
    await page.goto(`/i/${seed.institution.id}`);
    await expect(page).toHaveURL(/\/login/);
  });

  test("someone already signed in skips the sign-in page", async ({ page }) => {
    await signInFromStart(page, seed.staff.email);
    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}$`));

    await page.goto("/login");
    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}$`));
  });
});
