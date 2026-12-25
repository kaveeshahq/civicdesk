import { z } from "zod";

import type { Department, Location, LocationType } from "@/lib/api/types";
import { codeRule, optionalText, requiredChoice, requiredText } from "@/lib/forms/rules";
import type { Messages } from "@/lib/messages/en";

export const LOCATION_TYPES: readonly LocationType[] = ["HEAD_OFFICE", "DISTRICT_OFFICE", "CENTRE", "OTHER"];

/**
 * One form serves departments and locations. A department simply leaves the location's
 * extra fields empty, and they are not sent.
 */
export function unitSchema(t: Messages, kind: "departments" | "locations") {
  const f = t.structure.form;
  return z.object({
    name: requiredText(t, 200, f.nameRequired),
    code: codeRule(t, f.codeRequired),
    nameSi: optionalText(t, 200),
    nameTa: optionalText(t, 200),
    type: kind === "locations" ? requiredChoice(LOCATION_TYPES, f.typeRequired) : z.string(),
    district: optionalText(t, 100),
    address: optionalText(t, 500),
    contactPhone: optionalText(t, 30),
  });
}

export type UnitValues = z.infer<ReturnType<typeof unitSchema>>;

export const UNIT_FIELDS = ["name", "code", "nameSi", "nameTa", "type", "district", "address", "contactPhone"] as const;

export function unitFormValues(unit?: Department | Location | null): UnitValues {
  const location = unit && "type" in unit ? unit : null;
  return {
    name: unit?.name ?? "",
    code: unit?.code ?? "",
    nameSi: unit?.nameSi ?? "",
    nameTa: unit?.nameTa ?? "",
    type: location?.type ?? "",
    district: location?.district ?? "",
    address: location?.address ?? "",
    contactPhone: location?.contactPhone ?? "",
  };
}

/** What is sent: a department's four fields, or all of a location's. */
export function unitDetails(values: UnitValues, kind: "departments" | "locations") {
  const shared = { code: values.code, name: values.name, nameSi: values.nameSi, nameTa: values.nameTa };
  if (kind === "departments") {
    return shared;
  }
  return {
    ...shared,
    type: values.type as LocationType,
    district: values.district,
    address: values.address,
    contactPhone: values.contactPhone,
  };
}
