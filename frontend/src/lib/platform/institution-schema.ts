import { z } from "zod";

import type { Institution, InstitutionType } from "@/lib/api/types";
import { codeRule, optionalEmail, optionalText, requiredChoice, requiredEmail, requiredText } from "@/lib/forms/rules";
import type { Messages } from "@/lib/messages/en";

export const INSTITUTION_TYPES: readonly InstitutionType[] = [
  "MINISTRY",
  "DEPARTMENT",
  "STATUTORY_BODY",
  "DISTRICT_SECRETARIAT",
  "HOSPITAL",
  "EDUCATION",
  "OTHER",
];

export function institutionSchema(t: Messages) {
  const f = t.platformInstitutions.form;
  return z.object({
    name: requiredText(t, 200, f.nameRequired),
    code: codeRule(t, f.codeRequired),
    type: requiredChoice(INSTITUTION_TYPES, f.typeRequired),
    nameSi: optionalText(t, 200),
    nameTa: optionalText(t, 200),
    contactEmail: optionalEmail(t),
    contactPhone: optionalText(t, 30),
    address: optionalText(t, 500),
  });
}

export type InstitutionValues = z.infer<ReturnType<typeof institutionSchema>>;

export const INSTITUTION_FIELDS = [
  "name",
  "code",
  "type",
  "nameSi",
  "nameTa",
  "contactEmail",
  "contactPhone",
  "address",
] as const;

/** What the form starts with: empty for a new institution, the current details for an edit. */
export function institutionFormValues(institution?: Institution | null): InstitutionValues {
  return {
    name: institution?.name ?? "",
    code: institution?.code ?? "",
    // Nothing chosen yet for a new one: the form asks, it does not guess.
    type: institution?.type ?? "",
    nameSi: institution?.nameSi ?? "",
    nameTa: institution?.nameTa ?? "",
    contactEmail: institution?.contactEmail ?? "",
    contactPhone: institution?.contactPhone ?? "",
    address: institution?.address ?? "",
  };
}

/** What is sent to the backend. The schema has already made sure the kind is one of the list. */
export function institutionDetails(values: InstitutionValues) {
  return { ...values, type: values.type as InstitutionType };
}

export function administratorSchema(t: Messages) {
  const f = t.platformInstitutions.administrator;
  return z.object({
    displayName: requiredText(t, 150, f.displayNameRequired),
    email: requiredEmail(t, f.emailRequired),
  });
}

export type AdministratorValues = z.infer<ReturnType<typeof administratorSchema>>;
