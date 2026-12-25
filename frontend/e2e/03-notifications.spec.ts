import { expect, test } from "@playwright/test";

import { signInFromStart, snap } from "./helpers";
import { loadSeed } from "./seed";

const seed = loadSeed();

test.describe("the notification bell", () => {
  test("shows what is unread, opens the record, and remembers it was read", async ({ page }) => {
    await signInFromStart(page, seed.officer.email);

    // A member of staff reported a case: the IT Officer has one unread notification.
    const bell = page.getByTestId("notification-bell");
    await expect(bell).toHaveAccessibleName("Notifications, 1 unread");
    await expect(page.getByTestId("unread-count")).toHaveText("1");
    await expect(page.getByRole("region", { name: "New for you" })).toContainText(seed.tag);

    await bell.click();
    const popup = page.getByRole("dialog");
    await expect(popup.getByRole("link").first()).toContainText(seed.tag);
    await snap(page, "bell-open");

    await popup.getByRole("link").first().click();

    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}/cases/[0-9a-f-]{36}$`));
    // The notification leads to the case itself.
    await expect(page.getByRole("heading", { level: 1, name: seed.caseTitle })).toBeVisible();
    await expect(popup).toBeHidden();
    await expect(bell).toHaveAccessibleName("Notifications");
    await expect(page.getByTestId("unread-count")).toHaveCount(0);
  });

  test("the inbox lists everything and can show only what is unread", async ({ page }) => {
    await signInFromStart(page, seed.officer.email);
    await page.getByTestId("notification-bell").click();
    await page.getByRole("dialog").getByRole("link", { name: "See all" }).click();

    await expect(page).toHaveURL(new RegExp(`/i/${seed.institution.id}/notifications$`));
    const inbox = page.getByRole("region", { name: "Notifications", exact: true });
    await expect(inbox.getByRole("link")).toHaveCount(1);
    await expect(inbox).toContainText(seed.tag);
    await snap(page, "notifications");

    await page.getByRole("button", { name: "Unread" }).click();
    await expect(page.getByRole("heading", { name: "You are all caught up" })).toBeVisible();
    await expect(page.getByRole("button", { name: "Mark all as read" })).toBeDisabled();
  });

  test("somebody with nothing in their inbox is told so kindly", async ({ page }) => {
    await signInFromStart(page, seed.staff.email);

    await expect(page.getByTestId("notification-bell")).toHaveAccessibleName("Notifications");
    await expect(page.getByRole("heading", { name: "Nothing new" })).toBeVisible();
    await page.getByTestId("notification-bell").click();
    await expect(page.getByRole("dialog").getByRole("heading", { name: "No notifications yet" })).toBeVisible();
  });
});
