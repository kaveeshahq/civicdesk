/** Small helpers that turn data into words. No React in here, so they are easy to test. */

import { fill } from "@/lib/messages/fill";

/** Up to two letters to stand for a person where there is no picture: "Nimal Silva" gives "NS". */
export function initials(name: string): string {
  const words = name.trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) {
    return "?";
  }
  const first = Array.from(words[0])[0] ?? "";
  const last = words.length > 1 ? (Array.from(words[words.length - 1])[0] ?? "") : "";
  return (first + last).toUpperCase();
}

const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;

/**
 * How long ago something happened, the way people say it: "5 minutes ago", "yesterday".
 * After a week the date itself is clearer, so that is shown instead.
 */
export function timeAgo(iso: string, now: Date, justNow: string, locale = "en"): string {
  const then = new Date(iso);
  const elapsed = now.getTime() - then.getTime();
  if (Number.isNaN(elapsed)) {
    return "";
  }
  if (elapsed < MINUTE) {
    return justNow;
  }
  const relative = new Intl.RelativeTimeFormat(locale, { numeric: "auto" });
  if (elapsed < HOUR) {
    return relative.format(-Math.floor(elapsed / MINUTE), "minute");
  }
  if (elapsed < DAY) {
    return relative.format(-Math.floor(elapsed / HOUR), "hour");
  }
  if (elapsed < 7 * DAY) {
    return relative.format(-Math.floor(elapsed / DAY), "day");
  }
  return formatDate(iso, locale, now);
}

/** A day, such as "24 Dec" or, in another year, "24 Dec 2025". */
export function formatDate(iso: string, locale = "en", now: Date = new Date()): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  return new Intl.DateTimeFormat(locale === "en" ? "en-GB" : locale, {
    day: "numeric",
    month: "short",
    year: date.getFullYear() === now.getFullYear() ? undefined : "numeric",
  }).format(date);
}

/** A day and time in full, such as "24 December 2026 at 14:05". Used where precision matters. */
export function formatDateTime(iso: string, locale = "en"): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  return new Intl.DateTimeFormat(locale === "en" ? "en-GB" : locale, {
    dateStyle: "long",
    timeStyle: "short",
  }).format(date);
}

export type PartOfDay = "morning" | "afternoon" | "evening";

export function partOfDay(hour: number): PartOfDay {
  if (hour < 12) {
    return "morning";
  }
  return hour < 17 ? "afternoon" : "evening";
}

/** The first name, for a greeting. "Nimal Silva" gives "Nimal". */
export function firstName(displayName: string): string {
  return displayName.trim().split(/\s+/)[0] ?? displayName;
}

/** A count for a small badge: 0 shows nothing, more than 99 shows "99+". */
export function badgeCount(count: number): string | null {
  if (!Number.isFinite(count) || count <= 0) {
    return null;
  }
  return count > 99 ? "99+" : String(count);
}

const DAY_SHAPE = /^(\d{4})-(\d{2})-(\d{2})$/;

/** Whether text is a real calendar day written as `2026-12-19`. */
export function isDay(value: string): boolean {
  const parts = DAY_SHAPE.exec(value);
  if (!parts) {
    return false;
  }
  const [year, month, day] = [Number(parts[1]), Number(parts[2]), Number(parts[3])];
  const date = new Date(year, month - 1, day);
  return date.getFullYear() === year && date.getMonth() === month - 1 && date.getDate() === day;
}

/**
 * A day in full, such as "19 December 2026". The day is taken as written: it is a date on a
 * letter, not a moment, so no time zone may move it to the day before.
 */
export function formatDay(day: string | null | undefined, locale = "en"): string {
  if (!day || !isDay(day)) {
    return "";
  }
  const [year, month, date] = day.split("-").map(Number);
  return new Intl.DateTimeFormat(locale === "en" ? "en-GB" : locale, { dateStyle: "long" }).format(
    new Date(year, month - 1, date),
  );
}

/** Today as `2026-12-19`, by the clock of the person's own computer. */
export function todayAsDay(now: Date = new Date()): string {
  const two = (value: number) => String(value).padStart(2, "0");
  return `${now.getFullYear()}-${two(now.getMonth() + 1)}-${two(now.getDate())}`;
}

/** A sum of money in rupees, such as "Rs. 185,000.00". */
export function formatRupees(amount: number | null | undefined, locale = "en"): string {
  if (amount === null || amount === undefined || !Number.isFinite(amount)) {
    return "";
  }
  const number = new Intl.NumberFormat(locale === "en" ? "en-LK" : locale, {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(amount);
  return `Rs. ${number}`;
}

/**
 * A sentence the backend wrote, with every day in it (`2026-12-19`) written the way the rest
 * of the app writes days. Anything that is not a real day is left as it is.
 */
export function withFriendlyDays(sentence: string, locale = "en"): string {
  return sentence.replace(/\b\d{4}-\d{2}-\d{2}\b/g, (day) => formatDay(day, locale) || day);
}

/**
 * A sentence the backend wrote, with every amount in it (`Rs 12,500.00`) written the way
 * the rest of the app writes rupees (`Rs. 12,500.00`).
 */
export function withFriendlyAmounts(sentence: string): string {
  return sentence.replace(/\bRs (?=\d)/g, "Rs. ");
}

/** How many days lie between two days written as `2026-12-19`: positive when `to` is the later one. */
export function daysBetween(from: string, to: string): number | null {
  if (!isDay(from) || !isDay(to)) {
    return null;
  }
  const at = (day: string) => {
    const [year, month, date] = day.split("-").map(Number);
    return Date.UTC(year, month - 1, date);
  };
  return Math.round((at(to) - at(from)) / DAY);
}

const MOMENT_SHAPE = /^(\d{4}-\d{2}-\d{2})T([01]\d|2[0-3]):([0-5]\d)(?::[0-5]\d(?:\.\d+)?)?$/;

/** Whether text is a real day and time written as `2026-12-19T14:05`, the way a date-and-time field holds it. */
export function isMoment(value: string): boolean {
  const parts = MOMENT_SHAPE.exec(value);
  return parts !== null && isDay(parts[1]);
}

/** A moment the way a date-and-time field holds it, by the clock of the person's own computer. */
export function toMoment(at: Date | string | number): string {
  const date = at instanceof Date ? at : new Date(at);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  const two = (value: number) => String(value).padStart(2, "0");
  return `${todayAsDay(date)}T${two(date.getHours())}:${two(date.getMinutes())}`;
}

/** What a date-and-time field holds, as the exact moment the backend wants; nothing when it is not a moment. */
export function momentToIso(value: string): string | null {
  if (!isMoment(value)) {
    return null;
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date.toISOString();
}

export interface DurationWords {
  underMinute: string;
  minutes: string;
  hours: string;
  hoursMinutes: string;
  oneDay: string;
  days: string;
  oneDayHours: string;
  daysHours: string;
}

/** How long something took, the way people say it: "45 min", "1 h 15 min", "2 days 3 h". */
export function formatDuration(minutes: number, words: DurationWords): string {
  const whole = Math.max(0, Math.floor(minutes));
  if (whole < 1) {
    return words.underMinute;
  }
  if (whole < 60) {
    return fill(words.minutes, { m: whole });
  }
  const hours = Math.floor(whole / 60);
  if (hours < 24) {
    const m = whole % 60;
    return m === 0 ? fill(words.hours, { h: hours }) : fill(words.hoursMinutes, { h: hours, m });
  }
  // From a day on, the minutes no longer matter.
  const d = Math.floor(hours / 24);
  const h = hours % 24;
  if (h === 0) {
    return d === 1 ? words.oneDay : fill(words.days, { d });
  }
  return d === 1 ? fill(words.oneDayHours, { h }) : fill(words.daysHours, { d, h });
}

/** The whole minutes from one moment to another; never less than none. */
export function minutesBetween(from: string | number, to: string | number): number {
  const start = typeof from === "number" ? from : new Date(from).getTime();
  const end = typeof to === "number" ? to : new Date(to).getTime();
  if (Number.isNaN(start) || Number.isNaN(end)) {
    return 0;
  }
  return Math.max(0, Math.floor((end - start) / 60_000));
}
