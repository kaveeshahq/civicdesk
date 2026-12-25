import { z } from "zod";

import { CODE_SHAPE } from "@/lib/codes";
import type { Messages } from "@/lib/messages/en";
import { fill } from "@/lib/messages/fill";

/**
 * The checks forms share. They only catch slips of the hand before anything is sent, with
 * the same limits the backend has; the backend still checks everything again.
 */

export const EMAIL_SHAPE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
export const EMAIL_MAX = 254;

/** Text that must be filled in. */
export function requiredText(t: Messages, max: number, requiredMessage: string) {
  return z
    .string()
    .trim()
    .min(1, requiredMessage)
    .max(max, fill(t.errors.field.tooLong, { max }));
}

/** Text that may be left empty. */
export function optionalText(t: Messages, max: number) {
  return z
    .string()
    .trim()
    .max(max, fill(t.errors.field.tooLong, { max }));
}

export function requiredEmail(t: Messages, requiredMessage: string) {
  return z
    .string()
    .trim()
    .min(1, requiredMessage)
    .max(EMAIL_MAX, t.errors.field.email)
    .regex(EMAIL_SHAPE, t.errors.field.email);
}

export function optionalEmail(t: Messages) {
  return z
    .string()
    .trim()
    .max(EMAIL_MAX, t.errors.field.email)
    .refine((value) => value === "" || EMAIL_SHAPE.test(value), t.errors.field.email);
}

/** The short code of an institution, department or location. */
export function codeRule(t: Messages, requiredMessage: string) {
  return z.string().trim().min(1, requiredMessage).regex(CODE_SHAPE, t.errors.field.code);
}

/**
 * One choice out of a fixed list, where "nothing chosen yet" is the empty string. The value
 * stays typed as text, because that is what a form holds; whoever sends it narrows it.
 */
export function requiredChoice(choices: readonly string[], requiredMessage: string) {
  // A group of radio buttons with none picked holds no text at all, not empty text: that
  // is "nothing chosen yet" too, and is told the same way.
  return z.string({ error: requiredMessage }).refine((value) => choices.includes(value), requiredMessage);
}
