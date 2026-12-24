import type { FieldPath, FieldValues, UseFormSetError } from "react-hook-form";

import { fill } from "@/lib/messages/fill";
import type { Messages } from "@/lib/messages/en";

import { ApiError } from "./client";

/**
 * Turns a failure into a sentence a person can act on.
 *
 * The backend's `code` decides the wording. Where the app has no wording of its own for a
 * code, the backend's own explanation is shown: it is written for people too. Server faults
 * never show their detail.
 */
export function describeError(error: unknown, t: Messages): string {
  if (!(error instanceof ApiError)) {
    return t.errors.generic;
  }
  const known = t.errors.byCode[error.code];
  if (known) {
    return known;
  }
  if (error.status >= 400 && error.status < 500 && error.detail) {
    return error.detail;
  }
  const byStatus = (t.errors.byStatus as Record<number, string>)[error.status];
  if (byStatus) {
    return byStatus;
  }
  return error.status >= 500 ? t.errors.byStatus[500] : t.errors.generic;
}

/** The reference to quote when asking for help, for faults the person cannot fix themselves. */
export function errorReference(error: unknown, t: Messages): string | null {
  if (error instanceof ApiError && error.status >= 500 && error.requestId) {
    return fill(t.errors.reference, { requestId: error.requestId });
  }
  return null;
}

/**
 * The backend's field messages are the standard validation phrases ("must not be blank").
 * This says the same thing the way a person would.
 */
export function describeFieldError(message: string, t: Messages): string {
  const text = message.trim();
  if (/^must not be (blank|null|empty)$/i.test(text)) {
    return t.errors.field.required;
  }
  if (/well-formed email/i.test(text)) {
    return t.errors.field.email;
  }
  const between = /^size must be between (\d+) and (\d+)$/i.exec(text);
  if (between) {
    const [min, max] = [Number(between[1]), Number(between[2])];
    if (min === 0) {
      return fill(t.errors.field.tooLong, { max });
    }
    if (max >= 2147483647) {
      return fill(t.errors.field.tooShort, { min });
    }
    return fill(t.errors.field.length, { min, max });
  }
  if (!text) {
    return t.errors.field.required;
  }
  const sentence = text.charAt(0).toUpperCase() + text.slice(1);
  return /[.!?]$/.test(sentence) ? sentence : `${sentence}.`;
}

/**
 * Shows a failed save on a form: each field message next to its field, and whatever does
 * not belong to a field as one message for the whole form.
 *
 * @returns the message for the whole form, or null when every problem found its field
 */
export function applyServerErrors<T extends FieldValues>(
  error: unknown,
  setError: UseFormSetError<T>,
  fields: readonly FieldPath<T>[],
  t: Messages,
): string | null {
  if (!(error instanceof ApiError) || error.fieldErrors.length === 0) {
    return describeError(error, t);
  }
  const unplaced: string[] = [];
  let focused = false;
  for (const fieldError of error.fieldErrors) {
    const field = fields.find((candidate) => candidate === fieldError.field);
    const message = describeFieldError(fieldError.message, t);
    if (field) {
      setError(field, { type: "server", message }, { shouldFocus: !focused });
      focused = true;
    } else {
      unplaced.push(message);
    }
  }
  return unplaced.length > 0 ? unplaced.join(" ") : null;
}
