import type { Case, CaseCategory, CasePriority, CaseStatus, CaseTimelineEntry, CaseType } from "@/lib/api/types";
import type { Messages } from "@/lib/messages/en";
import { fill } from "@/lib/messages/fill";

/**
 * What the screens need to know about cases, worked out from what the backend sends. No
 * React in here, so every rule can be tested on its own.
 *
 * None of this decides what is allowed: the backend does, on every request. These rules
 * only choose what to offer, and in which words.
 */

export const CASE_TYPES: readonly CaseType[] = ["SERVICE_REQUEST", "EQUIPMENT_REPAIR"];

export const CASE_CATEGORIES: readonly CaseCategory[] = [
  "COMPUTER",
  "PRINTER",
  "NETWORK",
  "SOFTWARE",
  "EMAIL_ACCOUNT",
  "OTHER",
];

export const CASE_PRIORITIES: readonly CasePriority[] = ["LOW", "NORMAL", "HIGH", "URGENT"];

/** Every stage, in the order a case goes through them. */
export const CASE_STATUSES: readonly CaseStatus[] = [
  "REPORTED",
  "IN_PROGRESS",
  "WAITING",
  "RESOLVED",
  "LETTER_PREPARED",
  "AWAITING_TRANSFER",
  "DISPATCHED",
  "RECEIVED",
  "UNDER_INSPECTION",
  "AWAITING_APPROVAL",
  "REPAIRING",
  "RETURNED",
  "CLOSED",
  "CANCELLED",
];

export type Tone = "neutral" | "info" | "success" | "warning" | "danger";

/** Nothing more can happen to a case in this stage. */
export function isFinished(status: CaseStatus): boolean {
  return status === "CLOSED" || status === "CANCELLED";
}

/** The colour that goes with a stage. Amber means "waiting for someone". */
export function statusTone(status: CaseStatus): Tone {
  switch (status) {
    case "WAITING":
    case "AWAITING_APPROVAL":
      return "warning";
    case "RESOLVED":
    case "RETURNED":
      return "success";
    case "CLOSED":
    case "CANCELLED":
      return "neutral";
    default:
      return "info";
  }
}

/** Only what stands out gets a colour. Normal is the usual case and is not marked at all. */
export function priorityTone(priority: CasePriority): Tone | null {
  switch (priority) {
    case "URGENT":
      return "danger";
    case "HIGH":
      return "warning";
    case "LOW":
      return "neutral";
    default:
      return null;
  }
}

// --- which cases to show -----------------------------------------------------------------

export const CASE_VIEWS = ["open", "assigned", "unassigned", "approval", "mine", "all"] as const;
export type CaseView = (typeof CASE_VIEWS)[number];

/** What somebody may do with cases, from their permissions. */
export interface CaseReader {
  membershipId: string;
  /** Works on cases: IT staff. */
  canManage: boolean;
  canApprove: boolean;
  /** Sees cases other people reported: every case, or those of their department. */
  seesOthers: boolean;
}

export function caseReader(membershipId: string, can: (permission: string) => boolean): CaseReader {
  return {
    membershipId,
    canManage: can("institution.case.manage"),
    canApprove: can("institution.case.approve"),
    seesOthers: can("institution.case.view-all") || can("institution.case.view-department"),
  };
}

/**
 * The quick views this person is offered. Someone who only ever sees their own cases needs
 * no more than "open" and "all"; the views about who has a case are for those who hand
 * cases out.
 */
export function viewsFor(reader: CaseReader): CaseView[] {
  if (reader.canManage) {
    return ["open", "assigned", "unassigned", "approval", "mine", "all"];
  }
  if (reader.seesOthers) {
    return reader.canApprove ? ["open", "approval", "mine", "all"] : ["open", "mine", "all"];
  }
  return ["open", "all"];
}

/** What a quick view asks the backend for. Every view but "all" is about unfinished work. */
export function viewQuery(view: CaseView, membershipId: string) {
  switch (view) {
    case "open":
      return { open: true };
    case "assigned":
      return { open: true, assignedTo: membershipId };
    case "unassigned":
      return { open: true, unassigned: true };
    case "approval":
      return { status: "AWAITING_APPROVAL" as CaseStatus };
    case "mine":
      return { open: true, mine: true };
    default:
      return {};
  }
}

export const CASE_SORTS = ["newest", "oldest", "updated"] as const;
export type CaseSort = (typeof CASE_SORTS)[number];

export function sortParam(sort: CaseSort): string {
  switch (sort) {
    case "oldest":
      return "createdAt,asc";
    case "updated":
      return "updatedAt,desc";
    default:
      return "createdAt,desc";
  }
}

// --- how far a case is -------------------------------------------------------------------

export type StepState = "done" | "current" | "upcoming" | "skipped";

export interface ProgressStep {
  /** Names the step; its wording is in the messages under `cases.progress.steps`. */
  key: string;
  state: StepState;
}

const REQUEST_STEPS: readonly { key: string; statuses: readonly CaseStatus[] }[] = [
  { key: "reported", statuses: ["REPORTED"] },
  { key: "inProgress", statuses: ["IN_PROGRESS", "WAITING"] },
  { key: "resolved", statuses: ["RESOLVED"] },
  { key: "closed", statuses: ["CLOSED"] },
];

const REPAIR_STEPS: readonly { key: string; statuses: readonly CaseStatus[] }[] = [
  { key: "reported", statuses: ["REPORTED"] },
  { key: "sending", statuses: ["LETTER_PREPARED", "AWAITING_TRANSFER", "DISPATCHED", "RECEIVED"] },
  { key: "inspection", statuses: ["UNDER_INSPECTION", "AWAITING_APPROVAL"] },
  { key: "repair", statuses: ["REPAIRING"] },
  { key: "returned", statuses: ["RETURNED"] },
  { key: "closed", statuses: ["CLOSED"] },
];

/**
 * The stages a case has been through, read from its history. Null while the history is
 * not complete, because then a stage that is missing may simply not be loaded yet.
 */
export function stagesReached(entries: readonly CaseTimelineEntry[], complete: boolean): Set<CaseStatus> | null {
  if (!complete) {
    return null;
  }
  const reached = new Set<CaseStatus>();
  for (const entry of entries) {
    if (entry.toStatus) {
      reached.add(entry.toStatus);
    }
  }
  return reached;
}

/**
 * The line of steps shown on a case: which are behind it, where it is, and what is still
 * to come. An equipment repair done on the spot never travels, so its travelling steps are
 * shown as not needed. A cancelled case has no line: it did not get anywhere.
 *
 * @param reached the stages the case has been through, if its whole history is known
 */
export function progressOf(
  current: Pick<Case, "type" | "status" | "nextStatuses">,
  reached: ReadonlySet<CaseStatus> | null,
): ProgressStep[] | null {
  if (current.status === "CANCELLED") {
    return null;
  }
  const steps = current.type === "SERVICE_REQUEST" ? REQUEST_STEPS : REPAIR_STEPS;
  const at = steps.findIndex((step) => step.statuses.includes(current.status));
  if (at < 0) {
    return null;
  }
  const closed = current.status === "CLOSED";
  // Without the history, the case itself still tells whether its equipment went away:
  // only then can it be "returned".
  const wentAway =
    current.status === "RETURNED" ||
    current.nextStatuses.includes("RETURNED") ||
    REPAIR_STEPS[1].statuses.includes(current.status);

  return steps.map((step, index) => {
    if (index > at) {
      // What can no longer happen is not dangled in front of people as still to come.
      const impossible = step.key === "returned" && !closed && at >= 2 && !wentAway;
      return { key: step.key, state: impossible ? "skipped" : "upcoming" };
    }
    if (index === at) {
      return { key: step.key, state: closed ? "done" : "current" };
    }
    let passed = true;
    if (reached) {
      passed = step.statuses.some((status) => reached.has(status));
    } else if (step.key === "sending" && !closed) {
      passed = wentAway;
    }
    return { key: step.key, state: passed ? "done" : "skipped" };
  });
}

// --- what can be done to a case ----------------------------------------------------------

function isOwnUntouched(current: Pick<Case, "status" | "reportedBy">, reader: CaseReader): boolean {
  return current.status === "REPORTED" && current.reportedBy?.membershipId === reader.membershipId;
}

/** IT staff may correct a case until it is finished; its reporter until IT has started. */
export function canCorrect(current: Pick<Case, "status" | "reportedBy">, reader: CaseReader): boolean {
  if (isFinished(current.status)) {
    return false;
  }
  return reader.canManage || isOwnUntouched(current, reader);
}

export function canDecideApproval(current: Pick<Case, "status">, reader: CaseReader): boolean {
  return current.status === "AWAITING_APPROVAL" && reader.canApprove;
}

/** Who a case is with can change until it is finished. */
export function canAssign(current: Pick<Case, "status">, reader: CaseReader): boolean {
  return reader.canManage && !isFinished(current.status);
}

/**
 * What a move asks the person to write.
 * - `none`: nothing, and no question either: one click.
 * - `note`: asks "are you sure", with room for a remark.
 * - `resolution`: what was done. Needed to resolve, and to close unless already said.
 * - `reason`: why. Needed to cancel.
 */
export type MoveWords = "none" | "note" | "resolution" | "reason";

export interface CaseMove {
  status: CaseStatus;
  words: MoveWords;
  /** The reporter taking back their own case, which is a cancellation in other words. */
  withdraw: boolean;
  destructive: boolean;
}

/** For each stage, the moves in the order they are offered: the usual next step first. */
const PREFERENCE: Record<CaseStatus, readonly CaseStatus[]> = {
  REPORTED: ["IN_PROGRESS", "UNDER_INSPECTION", "LETTER_PREPARED"],
  IN_PROGRESS: ["RESOLVED", "WAITING"],
  WAITING: ["IN_PROGRESS", "RESOLVED"],
  RESOLVED: ["CLOSED", "IN_PROGRESS"],
  LETTER_PREPARED: ["AWAITING_TRANSFER"],
  AWAITING_TRANSFER: ["DISPATCHED"],
  DISPATCHED: ["RECEIVED"],
  RECEIVED: ["UNDER_INSPECTION"],
  UNDER_INSPECTION: ["REPAIRING", "AWAITING_APPROVAL", "RETURNED", "CLOSED"],
  AWAITING_APPROVAL: [],
  REPAIRING: ["RETURNED", "CLOSED"],
  RETURNED: ["CLOSED"],
  CLOSED: [],
  CANCELLED: [],
};

function wordsFor(current: Pick<Case, "type" | "status" | "resolution">, target: CaseStatus): MoveWords {
  if (target === "CANCELLED") {
    return "reason";
  }
  if (target === "RESOLVED") {
    return "resolution";
  }
  if (target === "CLOSED") {
    return current.resolution ? "note" : "resolution";
  }
  // Starting or resuming a request can be undone by putting it on hold, so it needs no
  // question. A repair never moves backwards, so every step of one is asked about.
  if (current.type === "SERVICE_REQUEST" && target === "IN_PROGRESS" && current.status !== "RESOLVED") {
    return "none";
  }
  return "note";
}

/**
 * The moves to offer on a case, the usual next step first and cancelling last.
 *
 * A case waiting for approval offers none: that decision is made in its own box, by those
 * who may approve. Someone who does not work on cases can only take back their own report,
 * and only while nobody has started on it.
 */
export function movesFor(
  current: Pick<Case, "type" | "status" | "nextStatuses" | "resolution" | "reportedBy">,
  reader: CaseReader,
): CaseMove[] {
  if (current.status === "AWAITING_APPROVAL") {
    return [];
  }
  const allowed = current.nextStatuses;
  if (!reader.canManage) {
    return isOwnUntouched(current, reader) && allowed.includes("CANCELLED")
      ? [{ status: "CANCELLED", words: "reason", withdraw: true, destructive: true }]
      : [];
  }
  const order = PREFERENCE[current.status] ?? [];
  const rank = (status: CaseStatus) => {
    if (status === "CANCELLED") {
      return Number.MAX_SAFE_INTEGER;
    }
    const index = order.indexOf(status);
    return index < 0 ? order.length : index;
  };
  return [...allowed]
    .sort((a, b) => rank(a) - rank(b))
    .map((status) => ({
      status,
      words: wordsFor(current, status),
      withdraw: false,
      destructive: status === "CANCELLED",
    }));
}

/** Wording for a move: one written for exactly this step if there is one, else for where it leads. */
export function moveText(table: Record<string, string>, from: CaseStatus, to: CaseStatus): string | undefined {
  return table[`${from}>${to}`] ?? table[to];
}

// --- the history, in sentences -----------------------------------------------------------

export interface HistoryLine {
  /** A comment is shown as what the person wrote; everything else as what happened. */
  kind: "comment" | "event";
  sentence: string;
  /** What was written along with it: the comment, the reason, the next step. */
  note: string | null;
}

/** One entry of a case's history as a sentence. */
export function describeEntry(entry: CaseTimelineEntry, t: Messages): HistoryLine {
  const text = t.cases.history;
  const actor = entry.actor?.displayName ?? text.someone;
  const name = (person: { displayName: string } | null) => person?.displayName ?? text.someone;
  const say = (template: string, more: Record<string, string> = {}) => fill(template, { actor, ...more });
  const note = entry.note?.trim() ? entry.note.trim() : null;

  switch (entry.type) {
    case "COMMENT":
      return { kind: "comment", sentence: say(text.commented), note };
    case "REPORTED":
      return { kind: "event", sentence: say(text.reported), note };
    case "DETAILS_CHANGED":
      return { kind: "event", sentence: say(text.detailsChanged), note };
    case "STATUS_CHANGED": {
      const label = (status: CaseStatus | null) => (status ? (t.caseStatus[status] ?? status) : "");
      return {
        kind: "event",
        sentence: say(text.moved, { from: label(entry.fromStatus), to: label(entry.toStatus) }),
        note,
      };
    }
    case "ASSIGNED": {
      if (!entry.toAssignee) {
        return { kind: "event", sentence: say(text.unassigned, { from: name(entry.fromAssignee) }), note };
      }
      if (entry.actor && entry.toAssignee.membershipId === entry.actor.membershipId) {
        return { kind: "event", sentence: say(text.tookIt), note };
      }
      if (entry.fromAssignee) {
        return {
          kind: "event",
          sentence: say(text.passed, { from: name(entry.fromAssignee), to: name(entry.toAssignee) }),
          note,
        };
      }
      return { kind: "event", sentence: say(text.gave, { to: name(entry.toAssignee) }), note };
    }
    case "NEXT_ACTION_CHANGED":
      return { kind: "event", sentence: say(note ? text.nextActionSet : text.nextActionCleared), note };
    default:
      return { kind: "event", sentence: say(text.other[entry.type] ?? text.unknown), note };
  }
}
