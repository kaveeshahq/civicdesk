import type { BadgeTone } from "@/components/status-badge";
import type { ProcurementRequest, ProcurementStatus, Quotation } from "@/lib/api/types";
import { fill } from "@/lib/messages/fill";

/**
 * What the screens need to know about procurement requests, kept apart from the screens so
 * it can be tested. It mirrors the backend's rules so that people are not offered what would
 * be refused; the backend still decides.
 */

export const PROCUREMENT_KINDS = ["EQUIPMENT", "SOFTWARE", "REPAIR_SERVICE", "OTHER"] as const;

export const PROCUREMENT_STATUSES = [
  "DRAFT",
  "SUBMITTED",
  "DEPARTMENT_APPROVED",
  "APPROVED",
  "ORDERED",
  "RECEIVED",
  "CLOSED",
  "REJECTED",
  "CANCELLED",
] as const;

/** The most a request holds, as the backend counts. */
export const ITEMS_MAX = 50;
export const QUOTATIONS_MAX = 20;
export const QUOTATION_FILES_MAX = 5;

// --- the list ----------------------------------------------------------------------------

/** The quick views of the list, in the order they are offered. */
export const PROCUREMENT_VIEWS = ["open", "deciding", "toOrder", "onOrder", "mine", "all"] as const;
export type ProcurementView = (typeof PROCUREMENT_VIEWS)[number];

/** "My requests" is only for someone who writes requests. */
export function viewsFor(canRequest: boolean): ProcurementView[] {
  return PROCUREMENT_VIEWS.filter((view) => view !== "mine" || canRequest);
}

/** What a view asks the backend for. */
export function viewQuery(view: ProcurementView): {
  open?: true;
  awaitingDecision?: true;
  status?: ProcurementStatus;
  mine?: true;
} {
  switch (view) {
    case "open":
      return { open: true };
    case "deciding":
      return { awaitingDecision: true };
    case "toOrder":
      return { status: "APPROVED" };
    case "onOrder":
      return { status: "ORDERED" };
    case "mine":
      return { mine: true };
    default:
      return {};
  }
}

/** Only the views that leave the stage open can be narrowed by one. */
export function viewTakesStage(view: ProcurementView): boolean {
  return view === "all" || view === "mine";
}

// --- stages ------------------------------------------------------------------------------

/** Nothing more can be done to it. */
export function isFinal(status: ProcurementStatus): boolean {
  return status === "CLOSED" || status === "REJECTED" || status === "CANCELLED";
}

/** Waiting for somebody to approve or reject it. */
export function awaitsDecision(status: ProcurementStatus): boolean {
  return status === "SUBMITTED" || status === "DEPARTMENT_APPROVED";
}

/** It has its final approval, whatever became of it since. */
export function isApproved(status: ProcurementStatus): boolean {
  return status === "APPROVED" || status === "ORDERED" || status === "RECEIVED" || status === "CLOSED";
}

/** Quotations can be added, corrected, withdrawn and recommended until the final approval. */
export function quotationsOpen(status: ProcurementStatus): boolean {
  return status === "DRAFT" || awaitsDecision(status);
}

export function procurementStatusTone(status: ProcurementStatus): BadgeTone {
  switch (status) {
    case "SUBMITTED":
    case "DEPARTMENT_APPROVED":
      return "warning";
    case "APPROVED":
    case "ORDERED":
      return "info";
    case "RECEIVED":
      return "success";
    case "REJECTED":
      return "danger";
    default:
      return "neutral";
  }
}

export const PROCUREMENT_STEPS = [
  "DRAFT",
  "SUBMITTED",
  "DEPARTMENT_APPROVED",
  "APPROVED",
  "ORDERED",
  "RECEIVED",
  "CLOSED",
] as const;
export type StepState = "done" | "current" | "upcoming";

/**
 * Where a request is on its way from being written to being closed. Nothing for one that
 * was rejected or cancelled: it left that way.
 */
export function procurementProgress(status: ProcurementStatus): { key: ProcurementStatus; state: StepState }[] | null {
  const at = PROCUREMENT_STEPS.indexOf(status as (typeof PROCUREMENT_STEPS)[number]);
  if (at < 0) {
    return null;
  }
  return PROCUREMENT_STEPS.map((key, index) => ({
    key,
    // A closed request has nothing left to do: every step is behind it.
    state: index < at || status === "CLOSED" ? "done" : index === at ? "current" : "upcoming",
  }));
}

// --- who may do what ---------------------------------------------------------------------

/** What the person looking at a request may do with requests in general. */
export interface ProcurementReader {
  membershipId: string;
  canRequest: boolean;
  /** Looks after procurement: sees every request, orders, receives and closes. */
  canManage: boolean;
  /** Holds one of the two permissions to decide. Whether a given request is theirs to decide, the request says. */
  decides: boolean;
  /** May enter equipment in the asset register. */
  canRegister: boolean;
}

export function procurementReader(membershipId: string, can: (permission: string) => boolean): ProcurementReader {
  return {
    membershipId,
    canRequest: can("institution.procurement.request"),
    canManage: can("institution.procurement.manage"),
    decides: can("institution.procurement.approve") || can("institution.procurement.approve-department"),
    canRegister: can("institution.asset.manage"),
  };
}

/** Whether anything about procurement is this person's to see. */
export function seesProcurement(can: (permission: string) => boolean): boolean {
  return (
    can("institution.procurement.request") ||
    can("institution.procurement.manage") ||
    can("institution.procurement.view-department")
  );
}

export function wroteIt(reader: ProcurementReader, item: Pick<ProcurementRequest, "requestedBy">): boolean {
  return item.requestedBy?.membershipId === reader.membershipId;
}

/** Seeing is not changing: whoever wrote it, and those who look after procurement. */
export function mayWorkOn(reader: ProcurementReader, item: Pick<ProcurementRequest, "requestedBy">): boolean {
  return reader.canManage || (reader.canRequest && wroteIt(reader, item));
}

export interface RequestActions {
  /** Change what the draft says and asks for. */
  change: boolean;
  handIn: boolean;
  /** Approve or reject it: it is this person's turn. */
  decide: boolean;
  /** Send it back to be changed: whoever works on it, and whoever is to decide it. */
  sendBack: boolean;
  cancel: boolean;
  /** Add, correct, withdraw and recommend quotations, and their scanned copies. */
  quotations: boolean;
  order: boolean;
  receive: boolean;
  /** Enter what arrived in the asset register. */
  register: boolean;
  close: boolean;
}

type Acted = Pick<ProcurementRequest, "status" | "nextStatuses" | "requestedBy" | "canDecide">;

/** What this person may do to this request where it stands. */
export function requestActions(reader: ProcurementReader, item: Acted): RequestActions {
  const works = mayWorkOn(reader, item);
  const can = (status: ProcurementStatus) => item.nextStatuses.includes(status);
  const waiting = awaitsDecision(item.status);
  return {
    change: works && item.status === "DRAFT",
    handIn: works && item.status === "DRAFT" && can("SUBMITTED"),
    decide: waiting && item.canDecide,
    sendBack: waiting && can("DRAFT") && (works || item.canDecide),
    // Once approved an order may have to be called off: that is for those who look after procurement.
    cancel: can("CANCELLED") && (isApproved(item.status) ? reader.canManage : works),
    quotations: works && quotationsOpen(item.status),
    order: reader.canManage && item.status === "APPROVED",
    receive: reader.canManage && item.status === "ORDERED",
    register: reader.canManage && reader.canRegister && item.status === "RECEIVED",
    close: reader.canManage && item.status === "RECEIVED" && can("CLOSED"),
  };
}

// --- what stands in the way --------------------------------------------------------------

export type HandInBlocker = "no-items" | "unexplained";

/** Why a draft cannot be handed in yet, or null when nothing stands in the way. */
export function handInBlocker(item: Pick<ProcurementRequest, "items" | "recommendation">): HandInBlocker | null {
  if (item.items.length === 0) {
    return "no-items";
  }
  return unexplained(item) ? "unexplained" : null;
}

function unexplained(item: Pick<ProcurementRequest, "recommendation">): boolean {
  const recommended = item.recommendation;
  return recommended !== null && !recommended.cheapest && !recommended.reason?.trim();
}

/** Which step a decision is: the department's, or the institution's final approval. */
export function decisionStep(status: ProcurementStatus): "department" | "final" | null {
  return status === "SUBMITTED" ? "department" : status === "DEPARTMENT_APPROVED" ? "final" : null;
}

export type ApprovalBlocker = "no-recommendation" | "expired" | "unexplained";

/**
 * Why the final approval cannot be given yet: it is given on one quotation, the recommended
 * one, which has to be still valid and the cheapest or say why not. The department's
 * approval needs none of this.
 *
 * @param quotations the request's quotations, or null while they are not known
 */
export function approvalBlocker(
  item: Pick<ProcurementRequest, "status" | "recommendation">,
  quotations: readonly Pick<Quotation, "id" | "expired" | "withdrawn">[] | null,
): ApprovalBlocker | null {
  if (decisionStep(item.status) !== "final") {
    return null;
  }
  const recommended = item.recommendation;
  if (!recommended) {
    return "no-recommendation";
  }
  if (quotations?.find((quotation) => quotation.id === recommended.quotationId)?.expired) {
    return "expired";
  }
  return unexplained(item) ? "unexplained" : null;
}

// --- how things stand --------------------------------------------------------------------

/** How many pieces a request asks for, and how many of them are in the asset register. */
export function pieces(item: Pick<ProcurementRequest, "items">): { asked: number; entered: number } {
  return item.items.reduce(
    (sum, line) => ({ asked: sum.asked + line.quantity, entered: sum.entered + line.registeredCount }),
    { asked: 0, entered: 0 },
  );
}

/** How many more pieces of a line can still be entered in the register. */
export function lineLeft(line: { quantity: number; registeredCount: number }): number {
  return Math.max(0, line.quantity - line.registeredCount);
}

export interface StandingWords {
  draft: string;
  draftEmpty: string;
  yourDecision: string;
  yourFinalDecision: string;
  waitingDepartment: string;
  waitingDepartmentNamed: string;
  waitingFinal: string;
  approved: string;
  approvedFrom: string;
  ordered: string;
  orderedExpected: string;
  orderedLate: string;
  received: string;
  receivedEntered: string;
  closed: string;
  rejected: string;
  cancelled: string;
}

type Standing = Pick<
  ProcurementRequest,
  "status" | "items" | "department" | "canDecide" | "approval" | "order" | "receipt"
>;

/**
 * How things stand, in one sentence: whose turn it is, or what happened last.
 *
 * @param today the day as `2026-12-19`; empty while it is not known, and then nothing is called late
 * @param day how to write a day
 */
export function standing(item: Standing, today: string, words: StandingWords, day: (iso: string) => string): string {
  switch (item.status) {
    case "DRAFT":
      return item.items.length === 0 ? words.draftEmpty : words.draft;
    case "SUBMITTED":
      if (item.canDecide) {
        return words.yourDecision;
      }
      return item.department
        ? fill(words.waitingDepartmentNamed, { department: item.department.name })
        : words.waitingDepartment;
    case "DEPARTMENT_APPROVED":
      return item.canDecide ? words.yourFinalDecision : words.waitingFinal;
    case "APPROVED":
      return item.approval?.supplier ? fill(words.approvedFrom, { supplier: item.approval.supplier }) : words.approved;
    case "ORDERED": {
      const order = item.order;
      if (!order) {
        return fill(words.ordered, { day: "" }).trim();
      }
      if (!order.expectedOn) {
        return fill(words.ordered, { day: day(order.orderedOn) });
      }
      const late = today !== "" && order.expectedOn < today;
      return fill(late ? words.orderedLate : words.orderedExpected, {
        day: day(order.orderedOn),
        expected: day(order.expectedOn),
      });
    }
    case "RECEIVED": {
      const arrived = item.receipt ? day(item.receipt.receivedOn) : "";
      const { asked, entered } = pieces(item);
      return entered > 0
        ? fill(words.receivedEntered, { day: arrived, entered, asked })
        : fill(words.received, { day: arrived });
    }
    case "CLOSED":
      return words.closed;
    case "REJECTED":
      return words.rejected;
    default:
      return words.cancelled;
  }
}

/** Whether what was ordered should have arrived by now. */
export function isLate(item: Pick<ProcurementRequest, "status" | "order">, today: string): boolean {
  return item.status === "ORDERED" && Boolean(item.order?.expectedOn) && today !== "" && item.order!.expectedOn! < today;
}

// --- money -------------------------------------------------------------------------------

/**
 * What a line comes to, worked out in cents so that 3 × 0.10 is 0.30 and not 0.30000000000000004.
 * Null when either part is not a number yet.
 */
export function lineTotal(quantity: number | null, unitPrice: number | null): number | null {
  if (quantity === null || unitPrice === null || !Number.isFinite(quantity) || !Number.isFinite(unitPrice)) {
    return null;
  }
  return (Math.round(unitPrice * 100) * quantity) / 100;
}

/** What all the lines that can be worked out come to together. */
export function itemsTotal(lines: readonly { quantity: number | null; unitPrice: number | null }[]): number {
  const cents = lines.reduce((sum, line) => {
    const total = lineTotal(line.quantity, line.unitPrice);
    return total === null ? sum : sum + Math.round(total * 100);
  }, 0);
  return cents / 100;
}
