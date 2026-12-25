import { z } from "zod";

import type { Case, CaseCategory, CasePriority, CaseType } from "@/lib/api/types";
import type { CaseDetails } from "@/lib/cases/queries";
import { CASE_CATEGORIES, CASE_PRIORITIES, CASE_TYPES } from "@/lib/cases/rules";
import { optionalText, requiredChoice, requiredText } from "@/lib/forms/rules";
import type { Messages } from "@/lib/messages/en";

/** The limits are the backend's own, so a slip is caught before anything is sent. */
export const TITLE_MAX = 200;
export const DESCRIPTION_MAX = 4000;
export const EQUIPMENT_MAX = 300;
export const IDENTIFIER_MAX = 100;
export const RESOLUTION_MAX = 2000;
export const NOTE_MAX = 2000;
export const APPROVAL_NOTE_MAX = 1900;
export const NEXT_ACTION_MAX = 300;
export const COMMENT_MAX = 4000;

/** One form serves reporting a case and correcting one. */
export function caseSchema(t: Messages) {
  const f = t.cases.form;
  return z.object({
    type: requiredChoice(CASE_TYPES, f.typeRequired),
    category: requiredChoice(CASE_CATEGORIES, f.categoryRequired),
    priority: requiredChoice(CASE_PRIORITIES, f.categoryRequired),
    title: requiredText(t, TITLE_MAX, f.titleRequired),
    description: requiredText(t, DESCRIPTION_MAX, f.descriptionRequired),
    equipmentDescription: optionalText(t, EQUIPMENT_MAX),
    equipmentIdentifier: optionalText(t, IDENTIFIER_MAX),
    /** Empty means "my own" on a new case, and "none" on one being corrected. */
    departmentId: z.string(),
    locationId: z.string(),
    /** The asset from the register, or empty when the equipment is only described. */
    assetId: z.string(),
  });
}

export type CaseValues = z.infer<ReturnType<typeof caseSchema>>;

export const CASE_FIELDS = [
  "type",
  "category",
  "priority",
  "title",
  "description",
  "equipmentDescription",
  "equipmentIdentifier",
  "departmentId",
  "locationId",
  "assetId",
] as const;

/** A new case starts with nothing chosen but a normal priority, which most cases have. */
export function caseFormValues(existing?: Case | null): CaseValues {
  return {
    type: existing?.type ?? "",
    category: existing?.category ?? "",
    priority: existing?.priority ?? "NORMAL",
    title: existing?.title ?? "",
    description: existing?.description ?? "",
    equipmentDescription: existing?.equipmentDescription ?? "",
    equipmentIdentifier: existing?.equipmentIdentifier ?? "",
    departmentId: existing?.department?.id ?? "",
    locationId: existing?.location?.id ?? "",
    assetId: existing?.asset?.id ?? "",
  };
}

const orNull = (text: string) => (text.trim() === "" ? null : text.trim());

/**
 * What is sent. Once an asset from the register is named, what was typed about the
 * equipment is left out: the register describes it.
 */
export function caseDetails(values: CaseValues): CaseDetails & { type: CaseType } {
  const assetId = orNull(values.assetId);
  return {
    type: values.type as CaseType,
    category: values.category as CaseCategory,
    priority: values.priority as CasePriority,
    title: values.title.trim(),
    description: values.description.trim(),
    equipmentDescription: assetId ? null : orNull(values.equipmentDescription),
    equipmentIdentifier: assetId ? null : orNull(values.equipmentIdentifier),
    departmentId: orNull(values.departmentId),
    locationId: orNull(values.locationId),
    assetId,
  };
}
