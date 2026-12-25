import { z } from "zod";

import type { DeliveryMethod, Letter, LetterDirection } from "@/lib/api/types";
import { optionalText, requiredChoice, requiredText } from "@/lib/forms/rules";
import { formatDay, isDay } from "@/lib/format";
import { DELIVERY_METHODS, LETTER_DIRECTIONS } from "@/lib/letters/rules";
import type { Messages } from "@/lib/messages/en";
import { fill } from "@/lib/messages/fill";

/** The limits are the backend's own, so a slip is caught before anything is sent. */
export const SUBJECT_MAX = 300;
export const REFERENCE_MAX = 100;
export const CORRESPONDENT_MAX = 200;
export const SUMMARY_MAX = 2000;
export const WITHDRAW_REASON_MAX = 500;

/** A day typed into a date field, or nothing. */
const day = (requiredMessage: string) => z.string().refine((value) => isDay(value), requiredMessage);

/**
 * One form serves entering a letter and correcting one. What an entry needs depends on which
 * way the letter went: one that came in has a day it arrived and cannot lie in the future;
 * one going out always carries a reference number, and may be entered before it is dated.
 */
export function letterSchema(t: Messages, today: string) {
  const f = t.letters.form;
  return z
    .object({
      direction: requiredChoice(LETTER_DIRECTIONS, f.directionRequired),
      subject: requiredText(t, SUBJECT_MAX, f.subjectRequired),
      referenceNumber: optionalText(t, REFERENCE_MAX),
      correspondent: requiredText(t, CORRESPONDENT_MAX, f.correspondentRequired),
      letterDate: day(f.letterDateRequired),
      /** Only for a letter that came in. */
      receivedOn: z.string(),
      /** Only for a letter that came in; empty when nobody noted how it arrived. */
      deliveryMethod: z.string(),
      summary: optionalText(t, SUMMARY_MAX),
    })
    .superRefine((values, context) => {
      const problem = (path: string, message: string) => context.addIssue({ code: "custom", path: [path], message });
      if (values.direction === "OUTGOING") {
        if (values.referenceNumber === "") {
          problem("referenceNumber", f.referenceRequired);
        }
        return;
      }
      if (values.direction !== "INCOMING") {
        return;
      }
      if (isDay(values.letterDate) && values.letterDate > today) {
        problem("letterDate", f.letterDateFuture);
      }
      if (!isDay(values.receivedOn)) {
        problem("receivedOn", f.receivedOnRequired);
      } else if (values.receivedOn > today) {
        problem("receivedOn", f.receivedOnFuture);
      }
    });
}

export type LetterValues = z.infer<ReturnType<typeof letterSchema>>;

export const LETTER_FIELDS = [
  "direction",
  "subject",
  "referenceNumber",
  "correspondent",
  "letterDate",
  "receivedOn",
  "deliveryMethod",
  "summary",
] as const;

/** A new entry starts dated today and, if it came in, received today: the usual case, one click to change. */
export function letterFormValues(existing: Letter | null | undefined, today: string): LetterValues {
  return {
    direction: existing?.direction ?? "",
    subject: existing?.subject ?? "",
    referenceNumber: existing?.referenceNumber ?? "",
    correspondent: existing?.correspondent ?? "",
    letterDate: existing?.letterDate ?? today,
    receivedOn: existing ? (existing.receivedOn ?? "") : today,
    deliveryMethod: existing?.deliveryMethod ?? "",
    summary: existing?.summary ?? "",
  };
}

export interface LetterDetails {
  referenceNumber: string | null;
  subject: string;
  letterDate: string;
  correspondent: string;
  receivedOn: string | null;
  deliveryMethod: DeliveryMethod | null;
  summary: string | null;
}

const orNull = (text: string) => (text.trim() === "" ? null : text.trim());

/** What is sent. A letter going out has no day of arrival and no way it came, whatever the form still holds. */
export function letterDetails(values: LetterValues): LetterDetails & { direction: LetterDirection } {
  const incoming = values.direction === "INCOMING";
  return {
    direction: values.direction as LetterDirection,
    referenceNumber: orNull(values.referenceNumber),
    subject: values.subject.trim(),
    letterDate: values.letterDate,
    correspondent: values.correspondent.trim(),
    receivedOn: incoming ? values.receivedOn : null,
    deliveryMethod: incoming ? ((orNull(values.deliveryMethod) as DeliveryMethod | null) ?? null) : null,
    summary: orNull(values.summary),
  };
}

/** Recording that an outgoing letter left: not in the future, and not before the date written on it. */
export function sendSchema(t: Messages, today: string, letterDate: string) {
  const s = t.letters.send;
  return z.object({
    sentOn: day(s.sentOnRequired)
      .refine((value) => !isDay(value) || value <= today, s.sentOnFuture)
      .refine((value) => !isDay(value) || value >= letterDate, fill(s.sentBeforeDated, { date: formatDay(letterDate) })),
    deliveryMethod: requiredChoice(DELIVERY_METHODS, s.methodRequired),
  });
}

export type SendValues = z.infer<ReturnType<typeof sendSchema>>;
export const SEND_FIELDS = ["sentOn", "deliveryMethod"] as const;
