import { z } from "zod";

import type { AssetCategory, ProcurementKind, ProcurementRequest, Quotation } from "@/lib/api/types";
import { readMoney } from "@/lib/assets/asset-schema";
import { ASSET_CATEGORIES } from "@/lib/assets/rules";
import { optionalText, requiredChoice, requiredText } from "@/lib/forms/rules";
import { formatDay, isDay } from "@/lib/format";
import type { Messages } from "@/lib/messages/en";
import { fill } from "@/lib/messages/fill";
import { ITEMS_MAX, PROCUREMENT_KINDS } from "@/lib/procurement/rules";

/** The limits are the backend's own, so a slip is caught before anything is sent. */
export const TITLE_MAX = 200;
export const JUSTIFICATION_MAX = 4000;
export const ITEM_MAX = 500;
export const QUANTITY_MAX = 1_000_000;
export const NOTE_MAX = 500;
export const SUPPLIER_MAX = 200;
export const REFERENCE_MAX = 100;
export const QUOTATION_NOTE_MAX = 1000;
export const RECOMMEND_MAX = 1000;
export const ASSET_DESCRIPTION_MAX = 300;
export const ASSET_NUMBER_MAX = 100;
export const ASSET_NOTES_MAX = 2000;

const orNull = (text: string) => (text.trim() === "" ? null : text.trim());

/** How many, as people type it: a whole number from 1 up. Anything else is NaN. */
export function readQuantity(text: string): number {
  const typed = text.trim().replace(/,/g, "");
  if (!/^\d{1,7}$/.test(typed)) {
    return Number.NaN;
  }
  const quantity = Number(typed);
  return quantity >= 1 && quantity <= QUANTITY_MAX ? quantity : Number.NaN;
}

// --- writing a request -------------------------------------------------------------------

const itemRow = z.object({ description: z.string(), quantity: z.string(), price: z.string() });
export type ItemRow = z.infer<typeof itemRow>;

/** A row nobody has written anything in. It is not an item, and is left out. */
export function isBlankRow(row: ItemRow): boolean {
  return row.description.trim() === "" && row.price.trim() === "";
}

export const EMPTY_ROW: ItemRow = { description: "", quantity: "1", price: "" };

/**
 * @param today the day as `2026-12-19`
 * @param choosesDepartment whether this person says which department it is for; everyone
 *     else asks for their own
 * @param keptNeededBy the day a draft already says: a day that stays as it was is not
 *     checked again, as the backend does not either
 */
export function requestSchema(t: Messages, today: string, choosesDepartment: boolean, keptNeededBy: string | null) {
  const f = t.procurement.form;
  return z
    .object({
      kind: requiredChoice(PROCUREMENT_KINDS, f.kindRequired),
      title: requiredText(t, TITLE_MAX, f.titleRequired),
      justification: requiredText(t, JUSTIFICATION_MAX, f.justificationRequired),
      departmentId: z.string().refine((value) => !choosesDepartment || value !== "", f.departmentRequired),
      neededBy: z
        .string()
        .refine((value) => value === "" || isDay(value), f.dayInvalid)
        .refine((value) => !isDay(value) || value >= today || value === keptNeededBy, f.neededByPast),
      items: z.array(itemRow).max(ITEMS_MAX, fill(f.tooManyItems, { max: ITEMS_MAX })),
      /** The case it came from and the asset it is about; empty when there is none. */
      caseId: z.string(),
      assetId: z.string(),
    })
    .superRefine((values, context) => {
      values.items.forEach((row, index) => {
        if (isBlankRow(row)) {
          return;
        }
        const problem = (field: keyof ItemRow, message: string) =>
          context.addIssue({ code: "custom", path: ["items", index, field], message });
        const description = row.description.trim();
        if (description === "") {
          problem("description", f.itemRequired);
        } else if (description.length > ITEM_MAX) {
          problem("description", fill(t.errors.field.tooLong, { max: ITEM_MAX }));
        }
        if (Number.isNaN(readQuantity(row.quantity))) {
          problem("quantity", f.quantityInvalid);
        }
        const price = readMoney(row.price);
        if (price === null) {
          problem("price", f.priceRequired);
        } else if (Number.isNaN(price)) {
          problem("price", f.priceInvalid);
        }
      });
    });
}

export type RequestValues = z.infer<ReturnType<typeof requestSchema>>;

export const REQUEST_FIELDS = ["kind", "title", "justification", "departmentId", "neededBy"] as const;

/** What a request starts with when it is written from a case or an asset. */
export interface RequestStart {
  departmentId?: string | null;
  caseId?: string | null;
  assetId?: string | null;
}

export function requestFormValues(existing: ProcurementRequest | null | undefined, start: RequestStart = {}): RequestValues {
  if (existing) {
    return {
      kind: existing.kind,
      title: existing.title,
      justification: existing.justification,
      departmentId: existing.department?.id ?? "",
      neededBy: existing.neededBy ?? "",
      items:
        existing.items.length > 0
          ? existing.items.map((item) => ({
              description: item.description,
              quantity: String(item.quantity),
              price: String(item.estimatedUnitPrice),
            }))
          : [{ ...EMPTY_ROW }],
      caseId: existing.linkedCase?.id ?? "",
      assetId: existing.asset?.id ?? "",
    };
  }
  return {
    kind: "",
    title: "",
    justification: "",
    departmentId: start.departmentId ?? "",
    neededBy: "",
    items: [{ ...EMPTY_ROW }],
    caseId: start.caseId ?? "",
    assetId: start.assetId ?? "",
  };
}

export interface RequestDetails {
  kind: ProcurementKind;
  title: string;
  justification: string;
  /** Left out, the backend takes the department the writer is placed in. */
  departmentId?: string;
  neededBy: string | null;
  caseId: string | null;
  assetId: string | null;
  items: { description: string; quantity: number; estimatedUnitPrice: number }[];
}

/** What is sent. A change replaces everything the draft says, so everything is always said. */
export function requestDetails(values: RequestValues): RequestDetails {
  return {
    kind: values.kind as ProcurementKind,
    title: values.title.trim(),
    justification: values.justification.trim(),
    ...(values.departmentId ? { departmentId: values.departmentId } : {}),
    neededBy: orNull(values.neededBy),
    caseId: orNull(values.caseId),
    assetId: orNull(values.assetId),
    items: values.items
      .filter((row) => !isBlankRow(row))
      .map((row) => ({
        description: row.description.trim(),
        quantity: readQuantity(row.quantity),
        estimatedUnitPrice: readMoney(row.price) ?? 0,
      })),
  };
}

// --- quotations --------------------------------------------------------------------------

export function quotationSchema(t: Messages, today: string) {
  const q = t.procurement.quotations.form;
  return z
    .object({
      supplier: requiredText(t, SUPPLIER_MAX, q.supplierRequired),
      supplierReference: optionalText(t, REFERENCE_MAX),
      quotedOn: z
        .string()
        .refine((value) => isDay(value), q.quotedOnRequired)
        .refine((value) => !isDay(value) || value <= today, q.quotedOnFuture),
      amount: z
        .string()
        .refine((value) => readMoney(value) !== null, q.amountRequired)
        .refine((value) => {
          const amount = readMoney(value);
          return amount === null || (!Number.isNaN(amount) && amount > 0);
        }, q.amountInvalid),
      validUntil: z.string().refine((value) => value === "" || isDay(value), q.dayInvalid),
      note: optionalText(t, QUOTATION_NOTE_MAX),
    })
    .superRefine((values, context) => {
      if (isDay(values.quotedOn) && isDay(values.validUntil) && values.validUntil < values.quotedOn) {
        context.addIssue({ code: "custom", path: ["validUntil"], message: q.validBeforeQuoted });
      }
    });
}

export type QuotationValues = z.infer<ReturnType<typeof quotationSchema>>;

export const QUOTATION_FIELDS = ["supplier", "supplierReference", "quotedOn", "amount", "validUntil", "note"] as const;

export function quotationFormValues(existing: Quotation | null | undefined, today: string): QuotationValues {
  return {
    supplier: existing?.supplier ?? "",
    supplierReference: existing?.supplierReference ?? "",
    // Most quotations are entered the day they come in.
    quotedOn: existing?.quotedOn ?? today,
    amount: existing ? String(existing.amount) : "",
    validUntil: existing?.validUntil ?? "",
    note: existing?.note ?? "",
  };
}

export interface QuotationDetails {
  supplier: string;
  supplierReference: string | null;
  quotedOn: string;
  amount: number;
  validUntil: string | null;
  note: string | null;
}

export function quotationDetails(values: QuotationValues): QuotationDetails {
  return {
    supplier: values.supplier.trim(),
    supplierReference: orNull(values.supplierReference),
    quotedOn: values.quotedOn,
    amount: readMoney(values.amount) ?? 0,
    validUntil: orNull(values.validUntil),
    note: orNull(values.note),
  };
}

// --- the order and the delivery ----------------------------------------------------------

export function orderSchema(t: Messages, today: string) {
  const o = t.procurement.order;
  return z
    .object({
      orderReference: requiredText(t, REFERENCE_MAX, o.referenceRequired),
      orderedOn: z
        .string()
        .refine((value) => isDay(value), o.orderedOnRequired)
        .refine((value) => !isDay(value) || value <= today, o.orderedOnFuture),
      expectedOn: z.string().refine((value) => value === "" || isDay(value), o.dayInvalid),
    })
    .superRefine((values, context) => {
      if (isDay(values.orderedOn) && isDay(values.expectedOn) && values.expectedOn < values.orderedOn) {
        context.addIssue({ code: "custom", path: ["expectedOn"], message: o.expectedBeforeOrder });
      }
    });
}

export type OrderValues = z.infer<ReturnType<typeof orderSchema>>;
export const ORDER_FIELDS = ["orderReference", "orderedOn", "expectedOn"] as const;

export interface OrderDetails {
  orderReference: string;
  orderedOn: string;
  expectedOn: string | null;
}

export function orderDetails(values: OrderValues): OrderDetails {
  return {
    orderReference: values.orderReference.trim(),
    orderedOn: values.orderedOn,
    expectedOn: orNull(values.expectedOn),
  };
}

/** @param orderedOn the day it was ordered: it cannot have arrived before that */
export function receiptSchema(t: Messages, today: string, orderedOn: string | null) {
  const r = t.procurement.receipt;
  return z.object({
    receivedOn: z
      .string()
      .refine((value) => isDay(value), r.receivedOnRequired)
      .refine((value) => !isDay(value) || value <= today, r.receivedOnFuture)
      .refine(
        (value) => !isDay(value) || orderedOn === null || value >= orderedOn,
        fill(r.receivedBeforeOrder, { day: orderedOn ? formatDay(orderedOn) : "" }),
      ),
    reference: optionalText(t, REFERENCE_MAX),
    note: optionalText(t, NOTE_MAX),
  });
}

export type ReceiptValues = z.infer<ReturnType<typeof receiptSchema>>;
export const RECEIPT_FIELDS = ["receivedOn", "reference", "note"] as const;

export interface ReceiptDetails {
  receivedOn: string;
  reference: string | null;
  note: string | null;
}

export function receiptDetails(values: ReceiptValues): ReceiptDetails {
  return { receivedOn: values.receivedOn, reference: orNull(values.reference), note: orNull(values.note) };
}

// --- entering what arrived in the asset register -----------------------------------------

export function registerSchema(t: Messages) {
  const r = t.procurement.register;
  return z.object({
    category: requiredChoice(ASSET_CATEGORIES, r.categoryRequired),
    description: requiredText(t, ASSET_DESCRIPTION_MAX, r.descriptionRequired),
    locationId: z.string().min(1, r.locationRequired),
    serialNumber: optionalText(t, ASSET_NUMBER_MAX),
    inventoryNumber: optionalText(t, ASSET_NUMBER_MAX),
    warrantyUntil: z.string().refine((value) => value === "" || isDay(value), r.dayInvalid),
    unitCost: z.string().refine((value) => !Number.isNaN(readMoney(value)), r.costInvalid),
    notes: optionalText(t, ASSET_NOTES_MAX),
  });
}

export type RegisterValues = z.infer<ReturnType<typeof registerSchema>>;

export const REGISTER_FIELDS = [
  "category",
  "description",
  "locationId",
  "serialNumber",
  "inventoryNumber",
  "warrantyUntil",
  "unitCost",
  "notes",
] as const;

/** A line's description fits an asset's as far as the register has room for it. */
export function registerFormValues(line: { description: string; estimatedUnitPrice: number }): RegisterValues {
  return {
    category: "",
    description: line.description.slice(0, ASSET_DESCRIPTION_MAX),
    locationId: "",
    serialNumber: "",
    inventoryNumber: "",
    warrantyUntil: "",
    unitCost: String(line.estimatedUnitPrice),
    notes: "",
  };
}

/** What the pieces of one line share stays for the next piece; what tells them apart starts empty. */
export function nextPieceValues(saved: RegisterValues): RegisterValues {
  return { ...saved, serialNumber: "", inventoryNumber: "" };
}

export interface RegisterDetails {
  lineNumber: number;
  category: AssetCategory;
  description: string;
  locationId: string;
  serialNumber: string | null;
  inventoryNumber: string | null;
  warrantyUntil: string | null;
  /** Left out, the backend takes what the line thought one would cost. */
  unitCost?: number;
  notes: string | null;
}

export function registerDetails(lineNumber: number, values: RegisterValues): RegisterDetails {
  const cost = readMoney(values.unitCost);
  return {
    lineNumber,
    category: values.category as AssetCategory,
    description: values.description.trim(),
    locationId: values.locationId,
    serialNumber: orNull(values.serialNumber),
    inventoryNumber: orNull(values.inventoryNumber),
    warrantyUntil: orNull(values.warrantyUntil),
    ...(cost !== null && !Number.isNaN(cost) ? { unitCost: cost } : {}),
    notes: orNull(values.notes),
  };
}
