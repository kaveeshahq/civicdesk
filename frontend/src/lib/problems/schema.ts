import { z } from "zod";

import type { Problem, ProblemAction, ProblemCategory } from "@/lib/api/types";
import { optionalText, requiredChoice, requiredText } from "@/lib/forms/rules";
import { isDay } from "@/lib/format";
import { moreAbout } from "@/lib/incidents/rules";
import type { Messages } from "@/lib/messages/en";
import { causeKnown, PROBLEM_CATEGORIES, type ProblemStart } from "@/lib/problems/rules";

/** The limits are the backend's own, so a slip is caught before anything is sent. */
export const TITLE_MAX = 200;
export const DESCRIPTION_MAX = 4000;
export const CAUSE_MAX = 4000;
export const WORKAROUND_MAX = 4000;
export const RESOLUTION_MAX = 4000;
export const NOTE_MAX = 2000;
export const UPDATE_MAX = 4000;
export const WITHDRAW_MAX = 500;
export const ACTION_MAX = 1000;
export const ACTION_NOTE_MAX = 1000;

/**
 * One form serves writing a problem down and correcting one.
 *
 * @param withCause the cause is known: from then on it can be reworded, but not left out
 */
export function problemSchema(t: Messages, withCause: boolean) {
  const f = t.problems.form;
  return z
    .object({
      title: requiredText(t, TITLE_MAX, f.titleRequired),
      description: optionalText(t, DESCRIPTION_MAX),
      category: requiredChoice(PROBLEM_CATEGORIES, f.categoryRequired),
      /** The asset the trouble keeps happening to, or empty. */
      assetId: z.string(),
      rootCause: withCause ? requiredText(t, CAUSE_MAX, f.rootCauseRequired) : z.string(),
      workaround: optionalText(t, WORKAROUND_MAX),
      knownIssue: z.boolean(),
    })
    .superRefine((values, context) => {
      // A known issue tells people what to do meanwhile.
      if (values.knownIssue && values.workaround === "") {
        context.addIssue({ code: "custom", path: ["workaround"], message: f.workaroundRequired });
      }
    });
}

export type ProblemValues = z.infer<ReturnType<typeof problemSchema>>;

export const PROBLEM_FIELDS = ["title", "description", "category", "rootCause", "workaround", "knownIssue"] as const;

export function problemFormValues(existing: Problem | null | undefined, start?: ProblemStart | null): ProblemValues {
  if (existing) {
    return {
      title: existing.title,
      description: moreAbout(existing) ?? "",
      category: existing.category,
      assetId: existing.asset?.id ?? "",
      rootCause: existing.rootCause ?? "",
      workaround: existing.workaround ?? "",
      knownIssue: existing.knownIssue,
    };
  }
  return {
    title: start?.title.slice(0, TITLE_MAX) ?? "",
    description: "",
    category: start?.category ?? "",
    assetId: start?.asset?.id ?? "",
    rootCause: "",
    workaround: "",
    knownIssue: false,
  };
}

export interface ProblemDetails {
  title: string;
  description: string;
  category: ProblemCategory;
  assetId: string | null;
  workaround: string | null;
  knownIssue: boolean;
  /** Only once the cause is known; before that the problem does not claim to know it. */
  rootCause?: string;
}

const orNull = (text: string) => (text.trim() === "" ? null : text.trim());

/**
 * What is sent.
 *
 * @param existing the problem being corrected, or null for a new one
 */
export function problemDetails(values: ProblemValues, existing: Pick<Problem, "status"> | null): ProblemDetails {
  const title = values.title.trim();
  return {
    title,
    // The backend wants a description; a few words are enough of one.
    description: values.description.trim() || title,
    category: values.category as ProblemCategory,
    assetId: orNull(values.assetId),
    workaround: orNull(values.workaround),
    knownIssue: values.knownIssue,
    ...(existing && causeKnown(existing.status) ? { rootCause: values.rootCause.trim() } : {}),
  };
}

// --- corrective actions ---------------------------------------------------------------------

/**
 * Asking for something to be done, or changing what was asked.
 *
 * @param today the day it is, as `2026-12-19`
 * @param keepDay the day an action already has: that one is not checked again, so a late
 *     action can still be reworded or given to someone else
 */
export function actionSchema(t: Messages, today: string, keepDay: string | null) {
  const a = t.problems.actions.form;
  return z.object({
    description: requiredText(t, ACTION_MAX, a.descriptionRequired),
    assignedTo: z.string().min(1, a.assignedToRequired),
    dueOn: z
      .string()
      .refine((value) => isDay(value), a.dueOnRequired)
      .refine((value) => !isDay(value) || value === keepDay || value >= today, a.dueOnPast),
  });
}

export type ActionValues = z.infer<ReturnType<typeof actionSchema>>;

export const ACTION_FIELDS = ["description", "dueOn"] as const;

export function actionFormValues(existing: ProblemAction | null | undefined): ActionValues {
  return {
    description: existing?.description ?? "",
    assignedTo: existing?.assignedTo?.membershipId ?? "",
    dueOn: existing?.dueOn ?? "",
  };
}
