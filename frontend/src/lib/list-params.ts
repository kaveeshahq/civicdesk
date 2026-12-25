import { isDay } from "@/lib/format";

/**
 * A list's filters and page live in the address bar (`?q=finance&status=ACTIVE&page=2`).
 * The Back button then undoes a filter, a reload keeps it, and a link to a filtered list can
 * be passed to a colleague. These helpers read and write that part of the address.
 */

/** The page number in the address is the one people see: it starts at 1. */
export function readPage(value: string | null | undefined): number {
  const page = Number.parseInt(value ?? "", 10);
  return Number.isFinite(page) && page >= 1 && page <= 100_000 ? page : 1;
}

/** Accepts only one of the allowed values, so a mistyped address simply means "no filter". */
export function readChoice<T extends string>(value: string | null | undefined, allowed: readonly T[]): T | null {
  return allowed.includes(value as T) ? (value as T) : null;
}

/** Search text, trimmed and never longer than a person would type. */
export function readText(value: string | null | undefined, max = 100): string {
  return (value ?? "").trim().slice(0, max);
}

const UUID_SHAPE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function readId(value: string | null | undefined): string | null {
  return value && UUID_SHAPE.test(value) ? value : null;
}

/**
 * The address after some filters change. Changing any filter goes back to the first page,
 * because page 3 of the old result means nothing in the new one. Empty values are dropped,
 * and so is page 1, to keep the address short.
 */
export function withListParams(
  pathname: string,
  current: URLSearchParams | string,
  changes: Record<string, string | number | null | undefined>,
): string {
  const params = new URLSearchParams(typeof current === "string" ? current : current.toString());
  if (!("page" in changes)) {
    params.delete("page");
  }
  for (const [key, value] of Object.entries(changes)) {
    if (value === null || value === undefined || value === "" || (key === "page" && Number(value) <= 1)) {
      params.delete(key);
    } else {
      params.set(key, String(value));
    }
  }
  const search = params.toString();
  return search ? `${pathname}?${search}` : pathname;
}

/** "21 to 40 of 57", from a page of results. Null when there is nothing to count. */
export function shownRange(page: { number: number; size: number; totalElements: number }, shown: number) {
  if (page.totalElements === 0 || shown === 0) {
    return null;
  }
  const from = page.number * page.size + 1;
  return { from, to: from + shown - 1, total: page.totalElements };
}

/** A day such as `2026-12-19`, or nothing: a mistyped date in the address simply means "no filter". */
export function readDay(value: string | null | undefined): string | null {
  return value && isDay(value) ? value : null;
}
