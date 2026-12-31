import type { AuditArea, AuditEntry, PlatformAuditAction, PlatformAuditEntry } from "@/lib/api/types";
import { daysBetween } from "@/lib/format";
import { routes } from "@/lib/routes";

/**
 * What the audit log screens need to know, kept apart from them so it can be tested: which
 * record a line leads to, and how the search is asked of the backend. The log itself is the
 * backend's. Nothing here changes a line: there is no request that could.
 */

/** In the order of the menu: the people and the structure first, then the work, then the numbers. */
export const AUDIT_AREAS: readonly AuditArea[] = [
  "MEMBER",
  "STRUCTURE",
  "CASE",
  "LETTER",
  "TRANSFER",
  "ASSET",
  "INCIDENT",
  "PROBLEM",
  "PROCUREMENT",
  "REPORT",
  "AUDIT",
];

/** How many lines a page holds, and the most one file may hold. */
export const AUDIT_PAGE_SIZE = 50;
export const AUDIT_DOWNLOAD_MAX = 10_000;

export interface AuditFilters {
  from: string | null;
  to: string | null;
  /** A membership id: what one person did. */
  actor: string | null;
  area: AuditArea | null;
  /** The id of one record: everything done to it. */
  subjectId: string | null;
  /** Starts at 1, as people count. */
  page: number;
}

/** The search as the backend is asked. The file takes the same, without the page. */
export function auditQuery(filters: AuditFilters): Record<string, string> {
  const query: Record<string, string> = {};
  if (filters.from) {
    query.from = filters.from;
  }
  if (filters.to) {
    query.to = filters.to;
  }
  if (filters.actor) {
    query.actor = filters.actor;
  }
  if (filters.area) {
    query.area = filters.area;
  }
  if (filters.subjectId) {
    query.subjectId = filters.subjectId;
  }
  return query;
}

/** Whether two days are the wrong way round. Either may be missing: the log has no end to guess. */
export function daysOutOfOrder(from: string | null, to: string | null): boolean {
  if (!from || !to) {
    return false;
  }
  return (daysBetween(from, to) ?? 0) < 0;
}

/** How many filters narrow the log right now. */
export function narrowedBy(filters: Pick<AuditFilters, "from" | "to" | "actor" | "area" | "subjectId">): number {
  return [filters.from || filters.to, filters.actor, filters.area, filters.subjectId].filter(Boolean).length;
}

/**
 * The page of the record a line is about, or null when it has none of its own: a person
 * (the list of people has no page per person), a downloaded report, the log itself.
 * A department or location leads to its list, searched for its code.
 */
export function subjectHref(institutionId: string, entry: Pick<AuditEntry, "area" | "action" | "subject">): string | null {
  const id = entry.subject?.id;
  if (!id) {
    return null;
  }
  switch (entry.area) {
    case "CASE":
      return routes.case(institutionId, id);
    case "LETTER":
      return routes.letter(institutionId, id);
    case "TRANSFER":
      return routes.transfer(institutionId, id);
    case "ASSET":
      return routes.asset(institutionId, id);
    case "INCIDENT":
      return routes.incident(institutionId, id);
    case "PROBLEM":
      return routes.problem(institutionId, id);
    case "PROCUREMENT":
      return routes.procurementRequest(institutionId, id);
    case "STRUCTURE": {
      const list = entry.action.startsWith("LOCATION_") ? routes.locations(institutionId) : routes.departments(institutionId);
      const code = entry.subject?.reference;
      // The list shows those no longer in use as well, unless told otherwise: the log is
      // where one looks for what was switched off.
      return code ? `${list}?${new URLSearchParams({ q: code }).toString()}` : list;
    }
    default:
      return null;
  }
}

// --- the platform's log --------------------------------------------------------------------

/** Signing in first, then what was done to institutions. */
export const PLATFORM_ACTIONS: readonly PlatformAuditAction[] = [
  "SIGNED_IN",
  "SIGNED_OUT",
  "SIGN_IN_FAILED",
  "SIGN_IN_BLOCKED",
  "INSTITUTION_CREATED",
  "INSTITUTION_CHANGED",
  "INSTITUTION_ACTIVATED",
  "INSTITUTION_SUSPENDED",
  "INSTITUTION_REINSTATED",
  "INSTITUTION_DEACTIVATED",
  "ADMINISTRATOR_INVITED",
];

export interface PlatformAuditFilters {
  from: string | null;
  to: string | null;
  action: PlatformAuditAction | null;
  /** An account's email or an institution's code, exactly as it is written. */
  reference: string;
  page: number;
}

export function platformAuditQuery(filters: PlatformAuditFilters): Record<string, string> {
  const query: Record<string, string> = {};
  if (filters.from) {
    query.from = filters.from;
  }
  if (filters.to) {
    query.to = filters.to;
  }
  if (filters.action) {
    query.action = filters.action;
  }
  if (filters.reference.trim()) {
    query.reference = filters.reference.trim();
  }
  return query;
}

/** The colour that goes with an action: trouble at the door stands out, the rest is calm. */
export function platformActionTone(action: string): "neutral" | "info" | "success" | "warning" | "danger" {
  switch (action) {
    case "SIGN_IN_BLOCKED":
      return "danger";
    case "SIGN_IN_FAILED":
    case "INSTITUTION_SUSPENDED":
    case "INSTITUTION_DEACTIVATED":
      return "warning";
    case "INSTITUTION_CREATED":
    case "INSTITUTION_ACTIVATED":
    case "INSTITUTION_REINSTATED":
    case "ADMINISTRATOR_INVITED":
      return "info";
    default:
      return "neutral";
  }
}

/** The institution a line of the platform's log is about, as a page of the console; null for an account. */
export function platformSubjectHref(entry: Pick<PlatformAuditEntry, "subject">): string | null {
  return entry.subject?.type === "INSTITUTION" && entry.subject.id ? routes.platformInstitution(entry.subject.id) : null;
}

/**
 * The sentence of a line of the platform's log, or null when it would only repeat what
 * the line says already: "Signed in" under a badge that says "Signed in", or "Sign-in
 * failed for kamala@bor.lk" above that very address. A reason or a length of time is kept.
 */
export function platformSentence(entry: Pick<PlatformAuditEntry, "action" | "summary" | "subject">, label: string): string | null {
  const summary = entry.summary.trim();
  const said = summary.toLowerCase();
  const badge = label.trim().toLowerCase();
  if (said === badge) {
    return null;
  }
  const reference = entry.subject?.reference?.toLowerCase();
  if (reference && said === `${badge} for ${reference}`) {
    return null;
  }
  // Without an account there is no address to show; the line says so in its own words.
  if (entry.action === "SIGN_IN_FAILED" && !entry.subject) {
    return null;
  }
  return summary;
}
