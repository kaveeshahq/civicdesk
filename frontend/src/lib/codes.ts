/**
 * The short codes of institutions, departments and locations (BOR, IT, CENTRE-POLONNARUWA).
 * The rule is the backend's own: 2 to 20 characters, capital letters and digits in groups
 * joined by single hyphens, starting with a letter.
 */
export const CODE_MAX = 20;
export const CODE_SHAPE = /^(?=.{2,20}$)[A-Z][A-Z0-9]*(-[A-Z0-9]+)*$/;

/**
 * Tidies a code while it is typed: capitals, spaces and underscores become hyphens, and
 * anything that can never be part of a code is dropped. Typing "ds polonnaruwa" gives
 * "DS-POLONNARUWA" without the person having to know the rule.
 */
export function tidyCode(raw: string): string {
  return raw
    .toUpperCase()
    .replace(/[\s_]+/g, "-")
    .replace(/[^A-Z0-9-]/g, "")
    .replace(/-{2,}/g, "-")
    .replace(/^-+/, "")
    .slice(0, CODE_MAX);
}

export function isValidCode(code: string): boolean {
  return CODE_SHAPE.test(code);
}
