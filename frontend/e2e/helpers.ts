import { expect, type Page } from "@playwright/test";
import path from "node:path";

import { PASSWORD } from "./seed";

export { PASSWORD };

/** Fills in the sign-in form and sends it. */
export async function signIn(page: Page, email: string, password: string = PASSWORD) {
  await page.getByLabel("Email address").fill(email);
  await page.getByLabel("Password", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Sign in" }).click();
}

/** Opens the app as somebody who is not signed in yet, and signs in. */
export async function signInFromStart(page: Page, email: string, password: string = PASSWORD) {
  await page.goto("/");
  await expect(page).toHaveURL(/\/login/);
  await signIn(page, email, password);
  // Signing in is finished once the app has moved on from the sign-in page.
  await expect(page).not.toHaveURL(/\/login/);
}

/** The labels of the menu, top to bottom. */
export async function menuLabels(page: Page): Promise<string[]> {
  const menu = page.getByRole("navigation", { name: "Main menu" }).first();
  await expect(menu).toBeVisible();
  return (await menu.getByRole("link").allInnerTexts()).map((label) => label.trim());
}

/** Keeps a picture of the screen under test-results/screens, to look at afterwards. */
export async function snap(page: Page, name: string) {
  await page.screenshot({ path: path.join("test-results", "screens", `${name}.png`), fullPage: true });
}

export function invitationUrl(token: string): string {
  return `/invitation#token=${encodeURIComponent(token)}`;
}
