import type { BadgeTone } from "@/components/status-badge";
import type { AssetRef, IncidentCategory, PlaceRef, Problem, ProblemAction, ProblemCategory, ProblemStatus } from "@/lib/api/types";
import { fill } from "@/lib/messages/fill";

/**
 * What the screens need to know about problems, kept apart from the screens so it can be
 * tested. It mirrors the backend's rules so that people are not offered what would be
 * refused; the backend still decides.
 */

export const PROBLEM_CATEGORIES = [
  "HARDWARE",
  "NETWORK",
  "INTERNET",
  "EMAIL",
  "SERVER",
  "SOFTWARE",
  "SECURITY",
  "POWER",
  "OTHER",
] as const;

export const PROBLEM_STATUSES = ["OPEN", "INVESTIGATING", "IDENTIFIED", "RESOLVED", "CLOSED", "WITHDRAWN"] as const;

/** The quick views of the list. */
export const PROBLEM_VIEWS = ["current", "known", "over", "all"] as const;
export type ProblemView = (typeof PROBLEM_VIEWS)[number];

/** What a view asks the backend for. A known issue is only worth recognising while it is worked on. */
export function problemViewQuery(view: ProblemView): { open?: boolean; knownIssue?: boolean } {
  switch (view) {
    case "current":
      return { open: true };
    case "known":
      return { open: true, knownIssue: true };
    case "over":
      return { open: false };
    default:
      return {};
  }
}

/** Nothing more can be done to it. */
export function isFinal(status: ProblemStatus): boolean {
  return status === "CLOSED" || status === "WITHDRAWN";
}

/** The cause is known: from here on the problem always says what it is. */
export function causeKnown(status: ProblemStatus): boolean {
  return status === "IDENTIFIED" || status === "RESOLVED" || status === "CLOSED";
}

export function problemStatusTone(status: ProblemStatus): BadgeTone {
  switch (status) {
    case "OPEN":
      return "warning";
    case "INVESTIGATING":
      return "warning";
    case "IDENTIFIED":
      return "info";
    case "RESOLVED":
      return "success";
    default:
      return "neutral";
  }
}

// --- how far it is ------------------------------------------------------------------------

export const PROBLEM_STEPS = ["OPEN", "INVESTIGATING", "IDENTIFIED", "RESOLVED", "CLOSED"] as const;
export type StepState = "done" | "current" | "upcoming";

/**
 * Where a problem is on its way from being written down to being closed. Nothing for a
 * withdrawn one: it is on no way at all.
 */
export function problemProgress(status: ProblemStatus): { key: ProblemStatus; state: StepState }[] | null {
  const at = PROBLEM_STEPS.indexOf(status as (typeof PROBLEM_STEPS)[number]);
  if (at < 0) {
    return null;
  }
  return PROBLEM_STEPS.map((key, index) => ({
    key,
    state: index < at ? "done" : index === at ? "current" : "upcoming",
  }));
}

// --- what can be done next ------------------------------------------------------------------

/** The steps a problem can take, named for what they mean and not for the stage reached. */
export type ProblemStep = "investigate" | "identify" | "resolve" | "close" | "notCause" | "cameBack";

export interface ProblemMove {
  step: ProblemStep;
  status: ProblemStatus;
}

function stepOf(from: ProblemStatus, to: ProblemStatus): ProblemStep | null {
  switch (to) {
    case "INVESTIGATING":
      return from === "IDENTIFIED" ? "notCause" : "investigate";
    case "IDENTIFIED":
      return from === "RESOLVED" ? "cameBack" : "identify";
    case "RESOLVED":
      return "resolve";
    case "CLOSED":
      return "close";
    default:
      return null;
  }
}

const ORDER: Record<ProblemStatus, readonly ProblemStep[]> = {
  OPEN: ["investigate", "identify"],
  INVESTIGATING: ["identify"],
  IDENTIFIED: ["resolve", "notCause"],
  RESOLVED: ["close", "cameBack"],
  CLOSED: [],
  WITHDRAWN: [],
};

const BACKWARD: readonly ProblemStep[] = ["notCause", "cameBack"];

/**
 * What can be done next: `main` as buttons, the usual step first, and `more` for the menu,
 * where going back sits. Only what the backend says the problem can move to is offered.
 */
export function problemMoves(item: Pick<Problem, "status" | "nextStatuses">): { main: ProblemMove[]; more: ProblemMove[] } {
  const possible = new Map<ProblemStep, ProblemMove>();
  for (const status of item.nextStatuses) {
    const step = stepOf(item.status, status);
    if (step) {
      possible.set(step, { step, status });
    }
  }
  const ordered = ORDER[item.status].flatMap((step) => possible.get(step) ?? []);
  return {
    main: ordered.filter((move) => !BACKWARD.includes(move.step)),
    more: ordered.filter((move) => BACKWARD.includes(move.step)),
  };
}

/**
 * Why a problem cannot be called resolved yet, if it cannot: something is still to be done.
 * A problem is not over while an action is open.
 */
export function resolveBlocked(
  item: Pick<Problem, "openActionCount">,
  words: { one: string; many: string },
): string | null {
  if (item.openActionCount <= 0) {
    return null;
  }
  return item.openActionCount === 1 ? words.one : fill(words.many, { count: item.openActionCount });
}

/** New actions are asked for while the problem is being worked on. */
export function canAskAction(item: Pick<Problem, "status">): boolean {
  return item.status === "OPEN" || item.status === "INVESTIGATING" || item.status === "IDENTIFIED";
}

// --- corrective actions ---------------------------------------------------------------------

export function actionTone(action: Pick<ProblemAction, "status" | "overdue">): BadgeTone {
  if (action.status === "DONE") {
    return "success";
  }
  if (action.status === "DROPPED") {
    return "neutral";
  }
  return action.overdue ? "danger" : "info";
}

/** Open ones first, the soonest due leading, so the late ones come before all; then what has ended. */
export function sortActions<T extends Pick<ProblemAction, "status" | "dueOn" | "closedAt">>(actions: readonly T[]): T[] {
  return [...actions].sort((a, b) => {
    const openA = a.status === "OPEN";
    const openB = b.status === "OPEN";
    if (openA !== openB) {
      return openA ? -1 : 1;
    }
    if (openA) {
      return a.dueOn.localeCompare(b.dueOn);
    }
    return (b.closedAt ?? "").localeCompare(a.closedAt ?? "");
  });
}

// --- where trouble repeats ------------------------------------------------------------------

/** What a new problem starts from when it is written down from a line of "where trouble repeats". */
export interface ProblemStart {
  title: string;
  category: ProblemCategory;
  asset: AssetRef | null;
  incidentIds: string[];
  caseIds: string[];
}

export function startFromAsset(
  line: { asset: AssetRef; cases: readonly { id: string }[] },
  words: { forAsset: string },
): ProblemStart {
  return {
    title: fill(words.forAsset, { asset: line.asset.description?.trim() || line.asset.assetNumber }),
    // Trouble that follows one piece of equipment is most often the equipment itself.
    category: "HARDWARE",
    asset: line.asset,
    incidentIds: [],
    caseIds: line.cases.map((item) => item.id),
  };
}

export function startFromPlace(
  line: { category: IncidentCategory; location: PlaceRef; incidents: readonly { id: string }[] },
  words: { forPlace: string },
  kinds: Record<string, string>,
): ProblemStart {
  return {
    title: fill(words.forPlace, { kind: kinds[line.category] ?? line.category, place: line.location.name }),
    // Every kind of incident is a kind of problem too.
    category: line.category,
    asset: null,
    incidentIds: line.incidents.map((item) => item.id),
    caseIds: [],
  };
}
