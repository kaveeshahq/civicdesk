import { z } from "zod";

import type { Transfer, TransferPlace } from "@/lib/api/types";
import { optionalText, requiredText } from "@/lib/forms/rules";
import { formatDay, isDay } from "@/lib/format";
import type { Messages } from "@/lib/messages/en";
import { fill } from "@/lib/messages/fill";

/** The limits are the backend's own, so a slip is caught before anything is sent. */
export const ITEM_MAX = 300;
export const IDENTIFIER_MAX = 100;
export const ACCESSORIES_MAX = 500;
export const REASON_MAX = 1000;
export const PLACE_MAX = 200;
export const NAME_MAX = 200;
export const NOTE_MAX = 1000;
export const CLOSE_REASON_MAX = 500;

export const PLACE_KINDS = ["LOCATION", "OUTSIDE"] as const;
export type PlaceKind = (typeof PLACE_KINDS)[number];

/** A day typed into a date field, or nothing. */
const day = (requiredMessage: string) => z.string().refine((value) => isDay(value), requiredMessage);

/**
 * One form serves asking for a transfer and correcting one. Each end of the journey is one
 * of the institution's locations or an outside place in words, never both; a journey with
 * both ends outside, or both ends the same, makes no sense and is caught here.
 *
 * @param checkRoute false once the route can no longer be changed: then it is not asked for
 */
export function transferSchema(t: Messages, checkRoute: boolean) {
  const f = t.transfers.form;
  return z
    .object({
      /** The asset from the register, or empty for an item that is only described in words. */
      assetId: z.string(),
      itemDescription: optionalText(t, ITEM_MAX),
      itemIdentifier: optionalText(t, IDENTIFIER_MAX),
      accessories: optionalText(t, ACCESSORIES_MAX),
      reason: requiredText(t, REASON_MAX, f.reasonRequired),
      fromKind: z.string(),
      fromLocationId: z.string(),
      fromPlace: optionalText(t, PLACE_MAX),
      toKind: z.string(),
      toLocationId: z.string(),
      toPlace: optionalText(t, PLACE_MAX),
    })
    .superRefine((values, context) => {
      const problem = (path: string, message: string) => context.addIssue({ code: "custom", path: [path], message });
      if (values.assetId === "" && values.itemDescription === "") {
        problem("itemDescription", f.itemRequired);
      }
      if (!checkRoute) {
        return;
      }
      let complete = true;
      for (const end of ["from", "to"] as const) {
        const kind = values[`${end}Kind`];
        if (kind === "LOCATION") {
          if (values[`${end}LocationId`] === "") {
            problem(`${end}LocationId`, f.locationRequired);
            complete = false;
          }
        } else if (kind === "OUTSIDE") {
          if (values[`${end}Place`] === "") {
            problem(`${end}Place`, f.placeRequired);
            complete = false;
          }
        } else {
          problem(`${end}Kind`, f.kindRequired);
          complete = false;
        }
      }
      if (!complete) {
        return;
      }
      if (values.fromKind === "OUTSIDE" && values.toKind === "OUTSIDE") {
        problem("toKind", f.bothOutside);
      } else if (
        values.fromKind === "LOCATION" &&
        values.toKind === "LOCATION" &&
        values.fromLocationId === values.toLocationId
      ) {
        problem("toLocationId", f.samePlace);
      }
    });
}

export type TransferValues = z.infer<ReturnType<typeof transferSchema>>;

export const TRANSFER_FIELDS = ["itemDescription", "itemIdentifier", "accessories", "reason"] as const;

/** What a new transfer starts from: the equipment and the place of the case it is asked for, if any. */
export interface TransferStart {
  assetId?: string | null;
  itemDescription?: string | null;
  itemIdentifier?: string | null;
  fromLocationId?: string | null;
}

/** A new transfer starts between two of the institution's own locations: the usual case, one click to change. */
export function transferFormValues(existing: Transfer | null | undefined, start: TransferStart = {}): TransferValues {
  if (existing) {
    return {
      assetId: existing.asset?.id ?? "",
      itemDescription: existing.itemDescription,
      itemIdentifier: existing.itemIdentifier ?? "",
      accessories: existing.accessories ?? "",
      reason: existing.reason,
      ...endValues("from", existing.from),
      ...endValues("to", existing.to),
    } as TransferValues;
  }
  return {
    assetId: start.assetId ?? "",
    itemDescription: start.itemDescription ?? "",
    itemIdentifier: start.itemIdentifier ?? "",
    accessories: "",
    reason: "",
    fromKind: "LOCATION",
    fromLocationId: start.fromLocationId ?? "",
    fromPlace: "",
    toKind: "LOCATION",
    toLocationId: "",
    toPlace: "",
  };
}

function endValues(end: "from" | "to", place: TransferPlace) {
  return {
    [`${end}Kind`]: place.outside ? "OUTSIDE" : "LOCATION",
    [`${end}LocationId`]: place.locationId ?? "",
    [`${end}Place`]: place.outside ? place.name : "",
  };
}

/** One end of a journey as the backend wants it: named exactly one way. */
export type PlaceRequest = { locationId: string } | { place: string };

export interface TransferDetails {
  itemDescription: string;
  itemIdentifier: string | null;
  accessories: string | null;
  reason: string;
  from: PlaceRequest;
  to: PlaceRequest;
  assetId: string | null;
}

const orNull = (text: string) => (text.trim() === "" ? null : text.trim());

function placeOf(kind: string, locationId: string, place: string): PlaceRequest {
  return kind === "OUTSIDE" ? { place: place.trim() } : { locationId };
}

/** The end of a journey that can no longer be changed, sent back exactly as it stands. */
export function samePlace(place: TransferPlace): PlaceRequest {
  return place.locationId ? { locationId: place.locationId } : { place: place.name };
}

/**
 * What is sent.
 *
 * @param fixedRoute the route as it stands, when it can no longer be changed
 */
export function transferDetails(
  values: TransferValues,
  fixedRoute: { from: TransferPlace; to: TransferPlace } | null = null,
): TransferDetails {
  return {
    itemDescription: values.itemDescription.trim(),
    // With an asset the register's own number is used, whatever the form still holds.
    itemIdentifier: values.assetId ? null : orNull(values.itemIdentifier),
    accessories: orNull(values.accessories),
    reason: values.reason.trim(),
    from: fixedRoute ? samePlace(fixedRoute.from) : placeOf(values.fromKind, values.fromLocationId, values.fromPlace),
    to: fixedRoute ? samePlace(fixedRoute.to) : placeOf(values.toKind, values.toLocationId, values.toPlace),
    assetId: orNull(values.assetId),
  };
}

// --- leaving, arriving, going back -------------------------------------------------------

/** Recording that the item left: not in the future. */
export function leaveSchema(t: Messages, today: string) {
  const l = t.transfers.leave;
  return z.object({
    dispatchedOn: day(l.dispatchedOnRequired).refine((value) => !isDay(value) || value <= today, l.dispatchedOnFuture),
    handedOverBy: requiredText(t, NAME_MAX, l.handedOverByRequired),
    carriedBy: optionalText(t, NAME_MAX),
    note: optionalText(t, NOTE_MAX),
  });
}

export type LeaveValues = z.infer<ReturnType<typeof leaveSchema>>;
export const LEAVE_FIELDS = ["dispatchedOn", "handedOverBy", "carriedBy", "note"] as const;

/** Recording that the item arrived: not in the future, and not before the day it left. */
export function arriveSchema(t: Messages, today: string, leftOn: string | null) {
  const a = t.transfers.arrive;
  return z.object({
    receivedOn: day(a.receivedOnRequired)
      .refine((value) => !isDay(value) || value <= today, a.receivedOnFuture)
      .refine(
        (value) => !isDay(value) || leftOn === null || value >= leftOn,
        fill(a.receivedBeforeLeft, { date: leftOn ? formatDay(leftOn) : "" }),
      ),
    receivedBy: requiredText(t, NAME_MAX, a.receivedByRequired),
    /** Only for a return. */
    handedBackTo: optionalText(t, NAME_MAX),
    note: optionalText(t, NOTE_MAX),
  });
}

export type ArriveValues = z.infer<ReturnType<typeof arriveSchema>>;
export const ARRIVE_FIELDS = ["receivedOn", "receivedBy", "handedBackTo", "note"] as const;

export function sendBackSchema(t: Messages) {
  const b = t.transfers.back;
  return z.object({
    reason: requiredText(t, REASON_MAX, b.reasonRequired),
    accessories: optionalText(t, ACCESSORIES_MAX),
  });
}

export type SendBackValues = z.infer<ReturnType<typeof sendBackSchema>>;
export const SEND_BACK_FIELDS = ["reason", "accessories"] as const;

export const emptyToNull = orNull;
