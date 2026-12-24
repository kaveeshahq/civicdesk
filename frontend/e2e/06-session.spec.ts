import { expect, test } from "@playwright/test";

import { PASSWORD, signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();

test.describe("when the session ends while someone is working", () => {
  test("they sign in again on the spot and carry on where they were", async ({ page, context }) => {
    await signInFromStart(page, seed.admin.email);
    await page.goto(`/i/${seed.institution.id}/notifications`);
    await expect(page.getByRole("heading", { level: 1, name: "Notifications" })).toBeVisible();

    // The backend forgets the session, as it does after 30 minutes without use.
    await context.clearCookies({ name: "CIVICDESK_SESSION" });
    await page.getByRole("button", { name: "Unread" }).click();

    const lock = page.getByRole("alertdialog", { name: "Please sign in again" });
    await expect(lock).toBeVisible();
    await expect(lock).toContainText(seed.admin.email);
    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}/notifications$`));
    await snap(page, "session-lock");

    await lock.getByLabel("Password", { exact: true }).fill("not-the-password-1");
    await lock.getByRole("button", { name: "Carry on" }).click();
    await expect(lock.getByRole("alert")).toContainText("do not match");

    await lock.getByLabel("Password", { exact: true }).fill(PASSWORD);
    await lock.getByRole("button", { name: "Carry on" }).click();

    await expect(lock).toBeHidden();
    await expect(page.getByText("Welcome back. You can carry on.")).toBeVisible();
    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}/notifications$`));
    await expect(page.getByRole("heading", { name: "You are all caught up" })).toBeVisible();
  });

  test("somebody else at the same computer can sign in as themselves instead", async ({ page, context }) => {
    await signInFromStart(page, seed.admin.email);
    await expect(page.getByTestId("notification-bell")).toBeVisible();
    await context.clearCookies({ name: "CIVICDESK_SESSION" });
    await page.getByTestId("notification-bell").click();

    const lock = page.getByRole("alertdialog", { name: "Please sign in again" });
    await expect(lock).toBeVisible();
    await lock.getByRole("button", { name: "Not you? Sign in as someone else" }).click();

    await expect(page).toHaveURL(/\/login/);
    await expect(page.getByLabel("Email address")).toHaveValue("");
  });
});
