import type { BadgeTone } from "@/components/status-badge";
import type { CaseTransfer, Transfer, TransferRef, TransferStatus } from "@/lib/api/types";
import { fill } from "@/lib/messages/fill";

/**
 * What the screens need to know about equipment transfers, kept apart from the screens so it
 * can be tested. It mirrors the backend's rules so that people are not offered what would be
 * refused; the backend still decides.
 */

export const TRANSFER_STATUSES = [
  "REQUESTED",
  "DISPATCHED",
  "RECEIVED",
  "CANCELLED",
  "WITHDRAWN",
] as const satisfies readonly TransferStatus[];

export function transferStatusTone(status: TransferStatus): BadgeTone {
  switch (status) {
    case "REQUESTED":
      // Something is still to be done about it.
      return "warning";
    case "DISPATCHED":
      return "info";
    case "RECEIVED":
      return "success";
    default:
      return "neutral";
  }
}

/** The item is no longer where it started. */
export function hasLeft(status: TransferStatus): boolean {
  return status === "DISPATCHED" || status === "RECEIVED";
}

/** Called off or entered by mistake: on record, and finished. */
export function isClosed(status: TransferStatus): boolean {
  return status === "CANCELLED" || status === "WITHDRAWN";
}

// --- the list --------------------------------------------------------------------------

export const TRANSFER_VIEWS = ["all", "waiting", "onTheWay", "arrived"] as const;
export type TransferView = (typeof TRANSFER_VIEWS)[number];

/** The stage a quick view shows, or none for the view that shows everything. */
export function transferViewStatus(view: TransferView): TransferStatus | null {
  switch (view) {
    case "waiting":
      return "REQUESTED";
    case "onTheWay":
      return "DISPATCHED";
    case "arrived":
      return "RECEIVED";
    default:
      return null;
  }
}

// --- one transfer ------------------------------------------------------------------------

/** A return that still counts: one that was cancelled or withdrawn no longer stands in the way. */
export function standingReturn(transfer: Pick<Transfer, "returnTransfer">): TransferRef | null {
  const back = transfer.returnTransfer;
  return back && !isClosed(back.status) ? back : null;
}

export interface TransferActions {
  /** Fix what the transfer says. */
  correct: boolean;
  /** Record that the item left. */
  leave: boolean;
  correctLeaving: boolean;
  /** Record that the item arrived. */
  arrive: boolean;
  correctArriving: boolean;
  /** A return has arrived and nobody has said yet who the item was given back to. */
  handBack: boolean;
  /** Ask for the item to go back the way it came. */
  sendBack: boolean;
  cancel: boolean;
  withdraw: boolean;
  /** The return that has to be withdrawn first, when that is what stands in the way. */
  withdrawBlockedBy: TransferRef | null;
  /** Tie it to a case, or take the tie off. */
  link: boolean;
  files: boolean;
}

const NOTHING: TransferActions = {
  correct: false,
  leave: false,
  correctLeaving: false,
  arrive: false,
  correctArriving: false,
  handBack: false,
  sendBack: false,
  cancel: false,
  withdraw: false,
  withdrawBlockedBy: null,
  link: false,
  files: false,
};

/** What can still be done to a transfer. A cancelled or withdrawn one is finished: it can only be read. */
export function transferActions(
  transfer: Pick<Transfer, "status" | "returnOf" | "returnTransfer" | "receipt">,
  canManage: boolean,
): TransferActions {
  if (!canManage || isClosed(transfer.status)) {
    return NOTHING;
  }
  const { status } = transfer;
  const isReturn = transfer.returnOf !== null;
  const back = standingReturn(transfer);
  return {
    correct: true,
    leave: status === "REQUESTED",
    correctLeaving: hasLeft(status),
    arrive: status === "DISPATCHED",
    correctArriving: status === "RECEIVED",
    handBack: isReturn && status === "RECEIVED" && !transfer.receipt?.handedBackTo,
    // Only what has arrived can go back, once at a time, and a return is not sent back again.
    sendBack: status === "RECEIVED" && !isReturn && back === null,
    cancel: status === "REQUESTED",
    withdraw: back === null,
    withdrawBlockedBy: back,
    link: true,
    files: true,
  };
}

/** Once the item has left, its route is a fact. A return always goes back the way the item came. */
export function routeFixed(transfer: Pick<Transfer, "status" | "returnOf">): "left" | "return" | null {
  if (transfer.returnOf !== null) {
    return "return";
  }
  return hasLeft(transfer.status) ? "left" : null;
}

export type StepState = "done" | "current" | "upcoming";

export interface TransferStep {
  key: "asked" | "left" | "arrived" | "arrivedBack";
  state: StepState;
  /** The day it happened, once it has: `2026-12-19`. */
  day: string | null;
}

/** The line of steps on a transfer's page. A closed transfer has none: it is not on its way anywhere. */
export function transferSteps(
  transfer: Pick<Transfer, "status" | "createdAt" | "dispatch" | "receipt" | "returnOf">,
): TransferStep[] | null {
  if (isClosed(transfer.status)) {
    return null;
  }
  const { status } = transfer;
  return [
    { key: "asked", state: status === "REQUESTED" ? "current" : "done", day: null },
    {
      key: "left",
      state: status === "REQUESTED" ? "upcoming" : status === "DISPATCHED" ? "current" : "done",
      day: transfer.dispatch?.dispatchedOn ?? null,
    },
    {
      key: transfer.returnOf ? "arrivedBack" : "arrived",
      state: status === "RECEIVED" ? "done" : "upcoming",
      day: transfer.receipt?.receivedOn ?? null,
    },
  ];
}

export interface WhereWords {
  atOrigin: string;
  cancelled: string;
  inTransit: string;
  atDestination: string;
  returning: string;
  returned: string;
  carriedBy: string;
  heldBy: string;
  withdrawn: string;
}

/**
 * Where the item is right now, in a sentence or two. The backend works out the state, the
 * place, who has it and since when; the words and the dates are put together here, so they
 * read like the rest of the screen.
 */
export function whereabouts(
  transfer: Pick<Transfer | CaseTransfer, "status" | "from" | "to" | "whereabouts">,
  words: WhereWords,
  formatDay: (day: string) => string,
): string {
  const where = transfer.whereabouts;
  if (!where) {
    return words.withdrawn;
  }
  const date = where.since ? formatDay(where.since) : "";
  const place = where.place?.name ?? "";
  const withName = (sentence: string, template: string) =>
    where.heldBy ? `${sentence} ${fill(template, { name: where.heldBy })}` : sentence;
  switch (where.state) {
    case "AT_ORIGIN":
      return fill(transfer.status === "CANCELLED" ? words.cancelled : words.atOrigin, { place: place || transfer.from.name });
    case "IN_TRANSIT":
      return withName(fill(words.inTransit, { from: transfer.from.name, to: transfer.to.name, date }), words.carriedBy);
    case "AT_DESTINATION":
      return withName(fill(words.atDestination, { place: place || transfer.to.name, date }), words.heldBy);
    case "RETURNING":
      return withName(fill(words.returning, { place: transfer.from.name, date }), words.carriedBy);
    case "RETURNED":
      return withName(fill(words.returned, { place: place || transfer.from.name, date }), words.heldBy);
    default:
      // A state added to the backend later: its own sentence is better than none.
      return where.summary;
  }
}

/** The return of a transfer among the transfers of the same case, if it is there. */
export function returnAmong<T extends Pick<CaseTransfer, "id" | "returnOf" | "status">>(
  transfer: Pick<CaseTransfer, "id">,
  others: readonly T[],
): T | null {
  return others.find((other) => other.returnOf?.id === transfer.id && !isClosed(other.status)) ?? null;
}
