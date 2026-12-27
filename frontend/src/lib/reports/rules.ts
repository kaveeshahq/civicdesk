import type { ReportLine, ReportScope } from "@/lib/api/types";
import { daysBetween, isDay } from "@/lib/format";

/**
 * What the report screens need to know, kept apart from them so it can be tested: which
 * reports a person gets, what a period is, and how a report's lines become a chart. The
 * numbers themselves are the backend's; nothing is counted here.
 */

export const REPORTS = ["cases", "repair-turnaround", "breakdowns", "workload", "assets", "maintenance"] as const;
export type ReportName = (typeof REPORTS)[number];

type Can = (permission: string) => boolean;

/**
 * The reports a person may open, in the order they are offered. It mirrors the backend's
 * rule: a report never counts records its reader could not open.
 */
export function reportsFor(can: Can): ReportName[] {
  if (!can("institution.report.view")) {
    return [];
  }
  const cases = can("institution.case.view-all") || can("institution.case.view-department");
  const allowed: Record<ReportName, boolean> = {
    cases,
    "repair-turnaround": cases,
    breakdowns: cases,
    workload: can("institution.case.view-all"),
    assets: can("institution.asset.view") || can("institution.asset.view-department"),
    maintenance: can("institution.asset.view"),
  };
  return REPORTS.filter((report) => allowed[report]);
}

/**
 * Whether this reader gets the report for the whole institution, and so may narrow it to a
 * department. Anyone else gets their own department without asking.
 */
export function seesWholeInstitution(report: ReportName, can: Can): boolean {
  return report === "assets" || report === "maintenance"
    ? can("institution.asset.view")
    : can("institution.case.view-all");
}

/** What each report can be narrowed by. The register has no period: it is as it is today. */
export const REPORT_TAKES: Record<ReportName, { period: boolean; units: boolean }> = {
  cases: { period: true, units: true },
  "repair-turnaround": { period: true, units: true },
  breakdowns: { period: true, units: true },
  workload: { period: true, units: false },
  assets: { period: false, units: true },
  maintenance: { period: true, units: true },
};

// --- the period ----------------------------------------------------------------------------

/** The quick choices of a period, and "own" for two days chosen by hand. */
export const PERIODS = ["30d", "90d", "year", "12m", "own"] as const;
export type PeriodChoice = (typeof PERIODS)[number];

/** The longest period the backend counts, both ends included. */
export const PERIOD_MAX_DAYS = 366;

/** A day some days after another (before it, when negative), written as `2026-12-19`. */
export function addDays(day: string, days: number): string {
  const [year, month, date] = day.split("-").map(Number);
  return new Date(Date.UTC(year, month - 1, date + days)).toISOString().slice(0, 10);
}

/**
 * The days a choice stands for, as the backend is asked. The last 30 days are the backend's
 * own default, so nothing is sent for them: its calendar decides what "today" is.
 *
 * @param today the day as `2026-12-19`
 */
export function periodDays(
  choice: PeriodChoice,
  own: { from: string | null; to: string | null },
  today: string,
): { from?: string; to?: string } {
  switch (choice) {
    case "90d":
      return { from: addDays(today, -89), to: today };
    case "year":
      return { from: `${today.slice(0, 4)}-01-01`, to: today };
    case "12m":
      return { from: addDays(today, -364), to: today };
    case "own":
      return { ...(own.from ? { from: own.from } : {}), ...(own.to ? { to: own.to } : {}) };
    default:
      return {};
  }
}

export type PeriodProblem = "order" | "too-long";

/**
 * What is wrong with two days chosen by hand, or null. Either may be left empty: the
 * backend then ends the period today, or starts it 30 days before its end.
 */
export function periodProblem(from: string | null, to: string | null, today: string): PeriodProblem | null {
  const end = to ?? today;
  const start = from ?? addDays(end, -29);
  if (!isDay(start) || !isDay(end)) {
    return null;
  }
  const between = daysBetween(start, end) ?? 0;
  if (between < 0) {
    return "order";
  }
  return between + 1 > PERIOD_MAX_DAYS ? "too-long" : null;
}

// --- lines ---------------------------------------------------------------------------------

/**
 * What a line is called. This app's own word for a stage or a kind comes first, so that a
 * report says "Request for help" where every other screen does; then the name the report
 * brings along; and `none` for the line of records that have no department, place or the like.
 */
export function lineName(line: ReportLine, none: string, labels?: Record<string, string>): string {
  return (line.key !== null ? labels?.[line.key] : undefined) ?? line.name ?? none;
}

/** How a report can be split up, and which part of the report holds each split. */
export const SPLITS = {
  cases: ["type", "category", "priority", "department", "location"],
  breakdowns: ["category", "department", "location"],
  assets: ["status", "category", "condition", "department", "location"],
  maintenance: ["kind", "category", "department", "location"],
} as const;
export type SplitOf<R extends keyof typeof SPLITS> = (typeof SPLITS)[R][number];

/**
 * The splits worth offering: a report narrowed to one department has one line by
 * department, which says nothing.
 */
export function splitsFor<R extends keyof typeof SPLITS>(report: R, scope: ReportScope): SplitOf<R>[] {
  const all: readonly SplitOf<R>[] = SPLITS[report];
  return all.filter(
    (split) => !(split === "department" && scope.department) && !(split === "location" && scope.location),
  );
}

/** The part of a report a split is read from: `category` is found under `byCategory`. */
export function splitField<S extends string>(split: S): `by${Capitalize<S>}` {
  return `by${split.charAt(0).toUpperCase()}${split.slice(1)}` as `by${Capitalize<S>}`;
}

/** The most bars a chart draws before the rest are gathered into one. The table lists them all. */
export const CHART_MAX_BARS = 10;

export interface ChartRow {
  /** Stable within a chart. */
  id: string;
  name: string;
  values: number[];
  /** How many lines were gathered into this row, when it is the row of the rest. */
  gathered?: number;
}

/**
 * The rows of a chart from the lines of a report, in the report's order. Lines beyond what
 * a chart can show legibly are added up into one last row.
 *
 * @param read the numbers of a line, one per series
 * @param words what the line without a name is called, the row of the rest (told how many it
 *   gathers), and this app's own words for the lines it has words for
 */
export function chartRows<L extends ReportLine>(
  lines: readonly L[],
  read: (line: L) => number[],
  words: { none: string; others: (count: number) => string; labels?: Record<string, string> },
  max = CHART_MAX_BARS,
): ChartRow[] {
  const rows = lines.map((line, index) => ({
    id: line.key ?? `none-${index}`,
    name: lineName(line, words.none, words.labels),
    values: read(line),
  }));
  if (rows.length <= max) {
    return rows;
  }
  const rest = rows.slice(max - 1);
  const sums = rest[0].values.map((_, series) => rest.reduce((sum, row) => sum + row.values[series], 0));
  return [...rows.slice(0, max - 1), { id: "others", name: words.others(rest.length), values: sums, gathered: rest.length }];
}

function shorten(name: string, room: number): string {
  return name.length > room ? `${name.slice(0, Math.max(1, room - 1)).trimEnd()}\u2026` : name;
}

/**
 * A name on one line, or on two when it is too long for one: whole words on the first, and
 * the rest on the second, cut short only if even that does not fit.
 */
export function nameLines(name: string, room: number): string[] {
  if (name.length <= room) {
    return [name];
  }
  const words = name.split(" ");
  let first = "";
  let taken = 0;
  for (const word of words) {
    const next = first ? `${first} ${word}` : word;
    if (next.length > room) {
      break;
    }
    first = next;
    taken += 1;
  }
  if (taken === 0) {
    return [shorten(name, room)];
  }
  return [first, shorten(words.slice(taken).join(" "), room)];
}

/** Whether a chart has anything to draw. */
export function nothingToDraw(rows: readonly ChartRow[]): boolean {
  return rows.every((row) => row.values.every((value) => value === 0));
}

// --- figures -------------------------------------------------------------------------------

/** A whole number with separators: 12,480. */
export function formatCount(value: number): string {
  return new Intl.NumberFormat("en-LK", { maximumFractionDigits: 0 }).format(value);
}

/**
 * A length of time in days, as the reports give it (one decimal). Nothing to say is a dash,
 * not a zero: no repairs took no time.
 */
export function formatDays(value: number | null | undefined, words: { day: string; days: string; none: string }): string {
  if (value === null || value === undefined || !Number.isFinite(value)) {
    return words.none;
  }
  const shown = new Intl.NumberFormat("en-LK", { minimumFractionDigits: 0, maximumFractionDigits: 1 }).format(value);
  return `${shown} ${value === 1 ? words.day : words.days}`;
}

/** Money short enough for the end of a bar: Rs. 1.3M. The table next to the chart has it in full. */
export function formatAmountShort(value: number): string {
  return `Rs. ${new Intl.NumberFormat("en", { notation: "compact", maximumFractionDigits: 1 }).format(value)}`;
}

/** A share of a whole, in whole percent; nothing when there is no whole. */
export function share(part: number, whole: number): string {
  return whole > 0 ? `${Math.round((part / whole) * 100)}%` : "";
}
