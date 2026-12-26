import { z } from "zod";

import type {
  Asset,
  AssetCategory,
  AssetCondition,
  AssetStatus,
  DisposalMethod,
  MaintenanceKind,
} from "@/lib/api/types";
import { ASSET_CATEGORIES, ASSET_CONDITIONS, DISPOSAL_METHODS, MAINTENANCE_KINDS, OPEN_STATUSES } from "@/lib/assets/rules";
import { optionalText, requiredChoice, requiredText } from "@/lib/forms/rules";
import { formatDay, isDay } from "@/lib/format";
import type { Messages } from "@/lib/messages/en";
import { fill } from "@/lib/messages/fill";

/** The limits are the backend's own, so a slip is caught before anything is sent. */
export const DESCRIPTION_MAX = 300;
export const NUMBER_MAX = 100;
export const SUPPLIER_MAX = 200;
export const REFERENCE_MAX = 100;
export const NOTES_MAX = 2000;
export const NAME_MAX = 200;
export const NOTE_MAX = 500;
export const REASON_MAX = 500;
export const WORK_MAX = 2000;

const orNull = (text: string) => (text.trim() === "" ? null : text.trim());

/** A sum of money as people type it: digits, perhaps with commas, and at most two decimals. */
const MONEY_SHAPE = /^\d{1,12}(\.\d{1,2})?$/;

/** "185,000.50" as 185000.5; nothing typed as null; anything else as NaN. */
export function readMoney(text: string): number | null {
  const typed = text.trim().replace(/,/g, "").replace(/^rs\.?\s*/i, "");
  if (typed === "") {
    return null;
  }
  return MONEY_SHAPE.test(typed) ? Number(typed) : Number.NaN;
}

const money = (message: string) => z.string().refine((value) => !Number.isNaN(readMoney(value)), message);

/** A day that may be left empty, but not be nonsense and not lie in the future. */
const pastDay = (invalid: string, future: string, today: string) =>
  z
    .string()
    .refine((value) => value === "" || isDay(value), invalid)
    .refine((value) => !isDay(value) || value <= today, future);

/** A day that must be given, and not lie in the future. */
const requiredPastDay = (required: string, future: string, today: string) =>
  z
    .string()
    .refine((value) => isDay(value), required)
    .refine((value) => !isDay(value) || value <= today, future);

// --- entering and correcting -------------------------------------------------------------

/**
 * One form serves entering an asset and correcting its entry. Where it is kept and the state
 * it is in are asked only when entering: afterwards they change with their own steps, which
 * are written to the asset's history.
 */
export function assetSchema(t: Messages, today: string, entering: boolean) {
  const f = t.assets.form;
  return z
    .object({
      category: requiredChoice(ASSET_CATEGORIES, f.categoryRequired),
      description: requiredText(t, DESCRIPTION_MAX, f.descriptionRequired),
      locationId: z.string().refine((value) => !entering || value !== "", f.locationRequired),
      condition: z.string(),
      inventoryNumber: optionalText(t, NUMBER_MAX),
      serialNumber: optionalText(t, NUMBER_MAX),
      purchasedOn: pastDay(f.dayInvalid, f.purchasedInFuture, today),
      supplier: optionalText(t, SUPPLIER_MAX),
      purchaseCost: money(f.costInvalid),
      purchaseReference: optionalText(t, REFERENCE_MAX),
      warrantyUntil: z.string().refine((value) => value === "" || isDay(value), f.dayInvalid),
      notes: optionalText(t, NOTES_MAX),
    })
    .superRefine((values, context) => {
      if (isDay(values.purchasedOn) && isDay(values.warrantyUntil) && values.warrantyUntil < values.purchasedOn) {
        context.addIssue({ code: "custom", path: ["warrantyUntil"], message: f.warrantyBeforePurchase });
      }
    });
}

export type AssetValues = z.infer<ReturnType<typeof assetSchema>>;

export const ASSET_FIELDS = [
  "category",
  "description",
  "locationId",
  "condition",
  "inventoryNumber",
  "serialNumber",
  "purchasedOn",
  "supplier",
  "purchaseCost",
  "purchaseReference",
  "warrantyUntil",
  "notes",
] as const;

/** What stays filled in when the next piece of the same delivery is entered. */
export const KEPT_FOR_NEXT = [
  "category",
  "locationId",
  "condition",
  "purchasedOn",
  "supplier",
  "purchaseCost",
  "purchaseReference",
  "warrantyUntil",
] as const satisfies readonly (keyof AssetValues)[];

export function assetFormValues(existing?: Asset | null): AssetValues {
  return {
    category: existing?.category ?? "",
    description: existing?.description ?? "",
    locationId: existing?.location?.id ?? "",
    condition: existing?.condition ?? "GOOD",
    inventoryNumber: existing?.inventoryNumber ?? "",
    serialNumber: existing?.serialNumber ?? "",
    purchasedOn: existing?.purchasedOn ?? "",
    supplier: existing?.supplier ?? "",
    purchaseCost: existing?.purchaseCost === null || existing?.purchaseCost === undefined ? "" : String(existing.purchaseCost),
    purchaseReference: existing?.purchaseReference ?? "",
    warrantyUntil: existing?.warrantyUntil ?? "",
    notes: existing?.notes ?? "",
  };
}

/** The form for the next piece of a delivery: what the pieces share stays, the rest starts empty. */
export function nextAssetValues(saved: AssetValues): AssetValues {
  const next = assetFormValues();
  for (const field of KEPT_FOR_NEXT) {
    next[field] = saved[field];
  }
  return next;
}

/** What the entry says about the piece of equipment and its purchase. A detail left empty is cleared. */
export interface AssetDetails {
  category: AssetCategory;
  description: string;
  inventoryNumber: string | null;
  serialNumber: string | null;
  purchasedOn: string | null;
  supplier: string | null;
  purchaseCost: number | null;
  purchaseReference: string | null;
  warrantyUntil: string | null;
  notes: string | null;
}

export function assetDetails(values: AssetValues): AssetDetails {
  return {
    category: values.category as AssetCategory,
    description: values.description.trim(),
    inventoryNumber: orNull(values.inventoryNumber),
    serialNumber: orNull(values.serialNumber),
    purchasedOn: orNull(values.purchasedOn),
    supplier: orNull(values.supplier),
    purchaseCost: readMoney(values.purchaseCost),
    purchaseReference: orNull(values.purchaseReference),
    warrantyUntil: orNull(values.warrantyUntil),
    notes: orNull(values.notes),
  };
}

/** A new entry also says where the asset is kept and what state it is in. */
export function newAsset(values: AssetValues): AssetDetails & { locationId: string; condition: AssetCondition } {
  return {
    ...assetDetails(values),
    locationId: values.locationId,
    condition: (ASSET_CONDITIONS as readonly string[]).includes(values.condition)
      ? (values.condition as AssetCondition)
      : "GOOD",
  };
}

// --- giving and taking back --------------------------------------------------------------

/** Who an asset is given to: a member, someone without an account, or a department as a whole. */
export const HOLDER_KINDS = ["MEMBER", "NAME", "DEPARTMENT"] as const;
export type HolderKind = (typeof HOLDER_KINDS)[number];

/**
 * @param since the day the present holder was given it: it cannot be passed on before that
 */
export function giveSchema(t: Messages, today: string, since: string | null) {
  const g = t.assets.give;
  return z
    .object({
      kind: requiredChoice(HOLDER_KINDS, g.kindRequired),
      departmentId: z.string(),
      membershipId: z.string(),
      holderName: optionalText(t, NAME_MAX),
      assignedOn: requiredPastDay(g.dayRequired, g.dayInFuture, today).refine(
        (value) => !isDay(value) || since === null || value >= since,
        fill(g.dayBeforeHolder, { date: since ? formatDay(since) : "" }),
      ),
      note: optionalText(t, NOTE_MAX),
    })
    .superRefine((values, context) => {
      const problem = (path: string, message: string) => context.addIssue({ code: "custom", path: [path], message });
      if (values.kind === "MEMBER" && values.membershipId === "") {
        problem("membershipId", g.memberRequired);
      }
      if (values.kind === "NAME" && values.holderName === "") {
        problem("holderName", g.nameRequired);
      }
      if (values.kind === "DEPARTMENT" && values.departmentId === "") {
        problem("departmentId", g.departmentRequired);
      }
    });
}

export type GiveValues = z.infer<ReturnType<typeof giveSchema>>;
export const GIVE_FIELDS = ["departmentId", "holderName", "assignedOn", "note"] as const;

export interface Giving {
  holderMembershipId: string | null;
  holderName: string | null;
  departmentId: string | null;
  assignedOn: string;
  note: string | null;
}

/**
 * What is sent. A member is given the asset together with the department they are placed
 * in, so that the department's manager sees it among the department's equipment.
 *
 * @param memberDepartmentId the department of the chosen member, if they have one
 */
export function giving(values: GiveValues, memberDepartmentId: string | null): Giving {
  const kind = values.kind as HolderKind;
  return {
    holderMembershipId: kind === "MEMBER" ? values.membershipId : null,
    holderName: kind === "NAME" ? values.holderName.trim() : null,
    departmentId: kind === "MEMBER" ? memberDepartmentId : orNull(values.departmentId),
    assignedOn: values.assignedOn,
    note: orNull(values.note),
  };
}

/** @param since the day the holder was given it: it cannot be taken back before that */
export function takeBackSchema(t: Messages, today: string, since: string | null) {
  const b = t.assets.takeBack;
  return z.object({
    endedOn: requiredPastDay(b.dayRequired, b.dayInFuture, today).refine(
      (value) => !isDay(value) || since === null || value >= since,
      fill(b.dayBeforeGiven, { date: since ? formatDay(since) : "" }),
    ),
    note: optionalText(t, NOTE_MAX),
  });
}

export type TakeBackValues = z.infer<ReturnType<typeof takeBackSchema>>;
export const TAKE_BACK_FIELDS = ["endedOn", "note"] as const;

// --- the small changes: place, status, condition -----------------------------------------

export const CHANGE_KINDS = ["location", "status", "condition"] as const;
export type ChangeKind = (typeof CHANGE_KINDS)[number];

/** One answer and a remark. What the answer may be depends on what is being changed. */
export function changeSchema(t: Messages, kind: ChangeKind) {
  const c = t.assets.change[kind];
  const allowed: readonly string[] | null =
    kind === "status" ? OPEN_STATUSES : kind === "condition" ? ASSET_CONDITIONS : null;
  return z.object({
    value: z.string().refine((value) => (allowed ? allowed.includes(value) : value !== ""), c.required),
    note: optionalText(t, NOTE_MAX),
  });
}

export type ChangeValues = z.infer<ReturnType<typeof changeSchema>>;
export const CHANGE_FIELDS = ["note"] as const;

export type AssetChange =
  | { kind: "location"; locationId: string; note: string | null }
  | { kind: "status"; status: AssetStatus; note: string | null }
  | { kind: "condition"; condition: AssetCondition; note: string | null };

export function assetChange(kind: ChangeKind, values: ChangeValues): AssetChange {
  const note = orNull(values.note);
  switch (kind) {
    case "location":
      return { kind, locationId: values.value, note };
    case "status":
      return { kind, status: values.value as AssetStatus, note };
    case "condition":
      return { kind, condition: values.value as AssetCondition, note };
  }
}

// --- leaving for good --------------------------------------------------------------------

/** @param purchasedOn the day it was bought, if recorded: it cannot have left before that */
export function disposeSchema(t: Messages, today: string, purchasedOn: string | null) {
  const d = t.assets.dispose;
  return z.object({
    disposedOn: requiredPastDay(d.dayRequired, d.dayInFuture, today).refine(
      (value) => !isDay(value) || purchasedOn === null || value >= purchasedOn,
      fill(d.dayBeforePurchase, { date: purchasedOn ? formatDay(purchasedOn) : "" }),
    ),
    method: requiredChoice(DISPOSAL_METHODS, d.methodRequired),
    reason: requiredText(t, REASON_MAX, d.reasonRequired),
    reference: optionalText(t, REFERENCE_MAX),
  });
}

export type DisposeValues = z.infer<ReturnType<typeof disposeSchema>>;
export const DISPOSE_FIELDS = ["disposedOn", "method", "reason", "reference"] as const;

export interface Disposing {
  disposedOn: string;
  method: DisposalMethod;
  reason: string;
  reference: string | null;
}

export function disposing(values: DisposeValues): Disposing {
  return {
    disposedOn: values.disposedOn,
    method: values.method as DisposalMethod,
    reason: values.reason.trim(),
    reference: orNull(values.reference),
  };
}

// --- work done ---------------------------------------------------------------------------

/** @param purchasedOn the day it was bought, if recorded: no work can have been done before that */
export function workSchema(t: Messages, today: string, purchasedOn: string | null) {
  const w = t.assets.work.form;
  return z.object({
    kind: requiredChoice(MAINTENANCE_KINDS, w.kindRequired),
    performedOn: requiredPastDay(w.dayRequired, w.dayInFuture, today).refine(
      (value) => !isDay(value) || purchasedOn === null || value >= purchasedOn,
      fill(w.dayBeforePurchase, { date: purchasedOn ? formatDay(purchasedOn) : "" }),
    ),
    description: requiredText(t, WORK_MAX, w.descriptionRequired),
    performedBy: requiredText(t, NAME_MAX, w.performedByRequired),
    cost: money(w.costInvalid),
    /** One of the cases that name the asset, or empty. */
    caseId: z.string(),
  });
}

export type WorkValues = z.infer<ReturnType<typeof workSchema>>;
export const WORK_FIELDS = ["kind", "performedOn", "description", "performedBy", "cost", "caseId"] as const;

export interface WorkDone {
  performedOn: string;
  kind: MaintenanceKind;
  description: string;
  performedBy: string;
  cost: number | null;
  caseId: string | null;
}

export function workDone(values: WorkValues): WorkDone {
  return {
    performedOn: values.performedOn,
    kind: values.kind as MaintenanceKind,
    description: values.description.trim(),
    performedBy: values.performedBy.trim(),
    cost: readMoney(values.cost),
    caseId: orNull(values.caseId),
  };
}
