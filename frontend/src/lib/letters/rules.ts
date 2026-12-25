import type { BadgeTone } from "@/components/status-badge";
import type { DeliveryMethod, Letter, LetterDirection, LetterStatus } from "@/lib/api/types";

/**
 * What the screens need to know about the correspondence register, kept apart from the
 * screens so it can be tested. It mirrors the backend's rules so that people are not offered
 * what would be refused; the backend still decides.
 */

export const LETTER_DIRECTIONS = ["INCOMING", "OUTGOING"] as const satisfies readonly LetterDirection[];
export const LETTER_STATUSES = ["RECEIVED", "PREPARED", "SENT", "WITHDRAWN"] as const satisfies readonly LetterStatus[];
export const DELIVERY_METHODS = ["POST", "BY_HAND", "EMAIL", "FAX", "OTHER"] as const satisfies readonly DeliveryMethod[];

export function letterStatusTone(status: LetterStatus): BadgeTone {
  switch (status) {
    case "PREPARED":
      // Something is still to be done about it.
      return "warning";
    case "SENT":
      return "success";
    case "RECEIVED":
      return "info";
    default:
      return "neutral";
  }
}

// --- the list --------------------------------------------------------------------------

export const LETTER_VIEWS = ["all", "incoming", "outgoing", "toSend"] as const;
export type LetterView = (typeof LETTER_VIEWS)[number];

/** What a quick view asks the backend for. */
export function letterViewQuery(view: LetterView): { direction?: LetterDirection; status?: LetterStatus } {
  switch (view) {
    case "incoming":
      return { direction: "INCOMING" };
    case "outgoing":
      return { direction: "OUTGOING" };
    case "toSend":
      return { status: "PREPARED" };
    default:
      return {};
  }
}

/** The statuses that can occur in a view, for its status filter. None when the view fixes the status itself. */
export function statusesIn(view: LetterView): readonly LetterStatus[] {
  switch (view) {
    case "incoming":
      return ["RECEIVED", "WITHDRAWN"];
    case "outgoing":
      return ["PREPARED", "SENT", "WITHDRAWN"];
    case "toSend":
      return [];
    default:
      return LETTER_STATUSES;
  }
}

export const LETTER_SORTS = ["newest", "dated", "datedOldest"] as const;
export type LetterSort = (typeof LETTER_SORTS)[number];

export function letterSortParam(sort: LetterSort): string {
  switch (sort) {
    case "dated":
      return "letterDate,desc";
    case "datedOldest":
      return "letterDate,asc";
    default:
      return "createdAt,desc";
  }
}

// --- one letter --------------------------------------------------------------------------

export interface LetterActions {
  /** Fix what the entry says. */
  correct: boolean;
  /** Record that an outgoing letter has left. */
  send: boolean;
  /** Fix when and how it left. */
  correctSending: boolean;
  withdraw: boolean;
  /** Link it to a case, or take a link off. */
  link: boolean;
  /** Add or withdraw scanned copies. */
  files: boolean;
}

const NOTHING: LetterActions = { correct: false, send: false, correctSending: false, withdraw: false, link: false, files: false };

/** What can still be done to an entry. A withdrawn entry is finished: it can only be read. */
export function letterActions(letter: Pick<Letter, "direction" | "status">, canManage: boolean): LetterActions {
  if (!canManage || letter.status === "WITHDRAWN") {
    return NOTHING;
  }
  return {
    correct: true,
    send: letter.direction === "OUTGOING" && letter.status === "PREPARED",
    correctSending: letter.direction === "OUTGOING" && letter.status === "SENT",
    withdraw: true,
    link: true,
    files: true,
  };
}

/** The day that matters most about a letter in a list: when it came in, or when it went out. */
export function keyDay(letter: Pick<Letter, "direction" | "receivedOn" | "sentOn">): { kind: "received" | "sent"; day: string } | null {
  if (letter.direction === "INCOMING") {
    return letter.receivedOn ? { kind: "received", day: letter.receivedOn } : null;
  }
  return letter.sentOn ? { kind: "sent", day: letter.sentOn } : null;
}
