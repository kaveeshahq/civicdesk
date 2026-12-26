import type { BadgeTone } from "@/components/status-badge";
import type { CurrentIncident, Incident, IncidentSeverity, IncidentStatus } from "@/lib/api/types";
import { formatDuration, minutesBetween, type DurationWords } from "@/lib/format";
import { fill } from "@/lib/messages/fill";

/**
 * What the screens need to know about incidents, kept apart from the screens so it can be
 * tested. It mirrors the backend's rules so that people are not offered what would be
 * refused; the backend still decides.
 */

export const INCIDENT_CATEGORIES = [
  "NETWORK",
  "INTERNET",
  "EMAIL",
  "SERVER",
  "SOFTWARE",
  "SECURITY",
  "POWER",
  "OTHER",
] as const;

/** From the least to the worst, the way the form offers them. */
export const INCIDENT_SEVERITIES = ["LOW", "MEDIUM", "HIGH", "CRITICAL"] as const;

export const INCIDENT_STATUSES = ["OPEN", "INVESTIGATING", "MITIGATED", "RESOLVED", "CLOSED", "WITHDRAWN"] as const;

/** The quick views of the list: what is going on now, what is over, everything. */
export const INCIDENT_VIEWS = ["current", "over", "all"] as const;
export type IncidentView = (typeof INCIDENT_VIEWS)[number];

/** What a view asks the backend for: those not yet resolved, the others, or no narrowing. */
export function incidentViewOpen(view: IncidentView): boolean | null {
  return view === "current" ? true : view === "over" ? false : null;
}

/** Still being dealt with: not yet resolved, closed or withdrawn. */
export function isGoingOn(status: IncidentStatus): boolean {
  return status === "OPEN" || status === "INVESTIGATING" || status === "MITIGATED";
}

/** Nothing more can be done to it. */
export function isFinal(status: IncidentStatus): boolean {
  return status === "CLOSED" || status === "WITHDRAWN";
}

export function incidentStatusTone(status: IncidentStatus): BadgeTone {
  switch (status) {
    case "OPEN":
      return "danger";
    case "INVESTIGATING":
      return "warning";
    case "MITIGATED":
      return "info";
    case "RESOLVED":
      return "success";
    default:
      return "neutral";
  }
}

export function severityTone(severity: IncidentSeverity): BadgeTone {
  switch (severity) {
    case "CRITICAL":
      return "danger";
    case "HIGH":
      return "warning";
    case "MEDIUM":
      return "info";
    default:
      return "neutral";
  }
}

export interface StandingWords {
  down: string;
  downNow: string;
  workaround: string;
  restored: string;
  withdrawn: string;
  duration: DurationWords;
}

/**
 * How things stand, in one sentence: "Down for 1 h 15 min" while they do not work, "Worked
 * again after 1 h 15 min" once they do.
 *
 * @param now the current time; 0 while it is not known yet, and then no duration is claimed
 */
export function standing(
  item: Pick<CurrentIncident, "status" | "startedAt" | "restoredAt">,
  now: number,
  words: StandingWords,
): string {
  if (item.status === "WITHDRAWN") {
    return words.withdrawn;
  }
  if (item.restoredAt) {
    const duration = formatDuration(minutesBetween(item.startedAt, item.restoredAt), words.duration);
    return fill(item.status === "MITIGATED" ? words.workaround : words.restored, { duration });
  }
  if (now <= 0) {
    return words.downNow;
  }
  return fill(words.down, { duration: formatDuration(minutesBetween(item.startedAt, now), words.duration) });
}

/** The places an incident affects, in a line; nothing when it is tied to no place. */
export function placesOf(item: Pick<CurrentIncident, "locations">): string {
  return item.locations.map((location) => location.name).join(", ");
}

/**
 * The steps an incident can take, named for what they mean and not for the stage reached:
 * going back to "being looked into" is "it broke again", not a stage to pick.
 */
export type IncidentStep = "start" | "workaround" | "resolve" | "again" | "close";

export interface IncidentMove {
  step: IncidentStep;
  status: IncidentStatus;
}

function stepOf(from: IncidentStatus, to: IncidentStatus): IncidentStep | null {
  switch (to) {
    case "INVESTIGATING":
      return from === "OPEN" ? "start" : "again";
    case "MITIGATED":
      return "workaround";
    case "RESOLVED":
      return "resolve";
    case "CLOSED":
      return "close";
    default:
      return null;
  }
}

/** The usual next step first. What is rarely needed goes under "More actions". */
const ORDER: Record<IncidentStatus, readonly IncidentStep[]> = {
  OPEN: ["start", "resolve", "workaround"],
  INVESTIGATING: ["resolve", "workaround"],
  MITIGATED: ["resolve", "again"],
  RESOLVED: ["close", "again"],
  CLOSED: [],
  WITHDRAWN: [],
};

/** How many steps are offered as buttons; the rest go in the menu. */
const BUTTONS = 2;

/**
 * What can be done next: `main` as buttons, the usual step first, and `more` for the menu.
 * Only what the backend says the incident can move to is offered.
 */
export function incidentMoves(item: Pick<Incident, "status" | "nextStatuses">): {
  main: IncidentMove[];
  more: IncidentMove[];
} {
  const possible = new Map<IncidentStep, IncidentMove>();
  for (const status of item.nextStatuses) {
    const step = stepOf(item.status, status);
    if (step) {
      possible.set(step, { step, status });
    }
  }
  const ordered = ORDER[item.status].flatMap((step) => possible.get(step) ?? []);
  // "It broke again" is never the usual step: it stays out of the way.
  const forward = ordered.filter((move) => move.step !== "again");
  return {
    main: forward.slice(0, BUTTONS),
    more: [...forward.slice(BUTTONS), ...ordered.filter((move) => move.step === "again")],
  };
}

/** Whether what the incident says can still be corrected, updates added, cases linked. */
export function canChange(item: Pick<Incident, "status">): boolean {
  return !isFinal(item.status);
}

/** A closed incident stays on record as it is; anything else entered by mistake can be withdrawn. */
export function canWithdraw(item: Pick<Incident, "status">): boolean {
  return !isFinal(item.status);
}

/**
 * The longer description, when there is one. The form asks only for a few words; when
 * nothing more was written, those words are the description too, and are not shown twice.
 */
export function moreAbout(item: { title: string; description: string }): string | null {
  const description = item.description.trim();
  return description === "" || description === item.title.trim() ? null : description;
}

/**
 * What to do meanwhile, for an incident that works again by a workaround. The incident does
 * not carry it as a fact of its own: it is what was written when the workaround was recorded.
 */
export function workaroundOf(
  item: Pick<Incident, "status">,
  entries: readonly { type: string; toStatus: string | null; note: string | null }[],
): string | null {
  if (item.status !== "MITIGATED") {
    return null;
  }
  for (let index = entries.length - 1; index >= 0; index--) {
    const entry = entries[index];
    if (entry.type === "STATUS_CHANGED" && entry.toStatus === "MITIGATED") {
      return entry.note?.trim() || null;
    }
  }
  return null;
}
