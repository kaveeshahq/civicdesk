/** Light, dark, or whatever the device itself is set to. */
export type ThemeChoice = "light" | "dark" | "system";

export const THEME_STORAGE_KEY = "civicdesk.theme";

export function parseThemeChoice(stored: string | null | undefined): ThemeChoice {
  return stored === "light" || stored === "dark" ? stored : "system";
}

export function resolveTheme(choice: ThemeChoice, deviceIsDark: boolean): "light" | "dark" {
  if (choice === "system") {
    return deviceIsDark ? "dark" : "light";
  }
  return choice;
}

/**
 * Runs before the page is first painted and sets the right theme straight away, so a
 * person who chose dark never sees a flash of white. It must stay in step with
 * `parseThemeChoice` and `resolveTheme` above.
 */
export const themeScript = `(function(){try{var c=localStorage.getItem(${JSON.stringify(THEME_STORAGE_KEY)});var d=c==="dark"||(c!=="light"&&window.matchMedia("(prefers-color-scheme: dark)").matches);document.documentElement.classList.toggle("dark",d)}catch(e){}})()`;
