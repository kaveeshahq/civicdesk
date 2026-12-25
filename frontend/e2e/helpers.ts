import AxeBuilder from "@axe-core/playwright";
import { expect, type Locator, type Page } from "@playwright/test";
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

/** Problems a person with a disability would actually run into. */
export async function seriousProblems(page: Page): Promise<string[]> {
  const results = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]).analyze();
  return results.violations
    .filter((violation) => violation.impact === "serious" || violation.impact === "critical")
    .map((violation) => {
      const where = violation.nodes.map((node) => {
        // For contrast, say how far off it is: that is what tells a near miss from a real one.
        const data = node.any[0]?.data as { contrastRatio?: number; fgColor?: string; bgColor?: string } | undefined;
        const detail = data?.contrastRatio ? ` (${data.contrastRatio}:1, ${data.fgColor} on ${data.bgColor})` : "";
        return `${node.target.join(" ")}${detail}`;
      });
      return `${violation.id}: ${where.join(" | ")}`;
    });
}

/** Nothing sticks out of the screen sideways. */
export async function fitsTheScreen(page: Page): Promise<boolean> {
  return page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth);
}

/** The form panel at the side, found by its title. */
export function panel(page: Page, title: string | RegExp): Locator {
  return page.getByRole("dialog", { name: title });
}

/** The "are you sure" question, found by its title. */
export function question(page: Page, title: string | RegExp): Locator {
  return page.getByRole("alertdialog", { name: title });
}

/** Opens the "…" menu of a row and picks one of its entries. */
export async function rowAction(page: Page, rowName: string, action: string) {
  await page.getByRole("button", { name: `Actions for ${rowName}`, exact: true }).click();
  await page.getByRole("menuitem", { name: action }).click();
}

/** Reads the link out of "The invitation is ready", and closes it. */
export async function takeInvitationLink(page: Page): Promise<string> {
  const ready = page.getByRole("dialog", { name: "The invitation is ready" });
  await expect(ready).toBeVisible();
  const link = await ready.getByTestId("invitation-link").inputValue();
  expect(link).toMatch(/\/invitation#token=.+/);
  await ready.getByRole("button", { name: /Close without copying|Done/ }).click();
  await expect(ready).toBeHidden();
  return link;
}

/** A new person opens their link, chooses a password, and is taken in. */
export async function joinWithNewAccount(page: Page, link: string, institutionName: string) {
  await page.goto(link);
  await expect(page.getByRole("heading", { name: `Join ${institutionName}` })).toBeVisible();
  await page.getByLabel("Choose a password").fill(PASSWORD);
  await page.getByLabel("Type it once more").fill(PASSWORD);
  await page.getByRole("button", { name: "Set password and join" }).click();
}

/**
 * Asks the backend for something as the person signed in on this page, the way the app
 * itself would. For preparing what a test starts from, when clicking it together is not
 * what the test is about.
 */
export async function callApi<T>(page: Page, method: "GET" | "POST" | "PUT", apiPath: string, body?: unknown): Promise<T> {
  const cookies = await page.context().cookies();
  const token = cookies.find((cookie) => cookie.name === "XSRF-TOKEN")?.value ?? "";
  const headers: Record<string, string> = { Accept: "application/json", "X-XSRF-TOKEN": decodeURIComponent(token) };
  if (method !== "GET") {
    // The backend wants to know what is coming even when nothing is: a PUT without a body
    // and without this is answered with 415.
    headers["Content-Type"] = "application/json";
  }
  const response = await page.request.fetch(`/api/v1${apiPath}`, {
    method,
    data: body === undefined ? undefined : JSON.stringify(body),
    headers,
  });
  const text = await response.text();
  expect(response.ok(), `${method} ${apiPath} answered ${response.status()}: ${text}`).toBe(true);
  return (text ? JSON.parse(text) : undefined) as T;
}
