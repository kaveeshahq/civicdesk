import { describe, expect, it } from "vitest";

import type { ProcurementRequest, Quotation } from "@/lib/api/types";
import { formatDay } from "@/lib/format";
import { en } from "@/lib/messages/en";

import {
  EMPTY_ROW,
  isBlankRow,
  nextPieceValues,
  orderDetails,
  orderSchema,
  quotationDetails,
  quotationFormValues,
  quotationSchema,
  readQuantity,
  receiptDetails,
  receiptSchema,
  registerDetails,
  registerFormValues,
  registerSchema,
  requestDetails,
  requestFormValues,
  requestSchema,
  type QuotationValues,
  type RegisterValues,
  type RequestValues,
} from "./schema";

const TODAY = "2026-12-20";

type Parser = { safeParse: (values: unknown) => { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } } };

/** What is wrong, by field; a row's field is written `items.0.price`. */
function problems(values: unknown, using: Parser): Record<string, string> {
  const result = using.safeParse(values);
  if (result.success || !result.error) {
    return {};
  }
  return Object.fromEntries(result.error.issues.map((issue) => [issue.path.map(String).join("."), issue.message]));
}

const filled: RequestValues = {
  kind: "EQUIPMENT",
  title: "Power supplies for the core switch",
  justification: "The old ones overheat and the network goes down.",
  departmentId: "d1",
  neededBy: "",
  items: [{ description: "Power supply", quantity: "3", price: "18,500" }],
  caseId: "",
  assetId: "",
};

const existing: ProcurementRequest = {
  id: "r1",
  requestNumber: "PR-2026-0003",
  status: "DRAFT",
  kind: "REPAIR_SERVICE",
  title: "Repair of the server room air conditioner",
  justification: "It drips on the rack.",
  department: { id: "d1", code: "ICT", name: "ICT Division" },
  neededBy: "2026-12-10",
  linkedCase: { id: "c1", caseNumber: "IT-2026-0042", title: "Server room is hot", status: "IN_PROGRESS" },
  asset: { id: "a1", assetNumber: "AST-0042", description: "Air conditioner" },
  requestedBy: { membershipId: "m1", displayName: "Nimal Perera" },
  items: [
    { lineNumber: 1, description: "Compressor", quantity: 1, estimatedUnitPrice: 42000.5, estimatedTotal: 42000.5, registeredCount: 0 },
    { lineNumber: 2, description: "Labour", quantity: 2, estimatedUnitPrice: 0, estimatedTotal: 0, registeredCount: 0 },
  ],
  estimatedTotal: 42000.5,
  quotationCount: 0,
  recommendation: null,
  submittedAt: null,
  departmentApproval: null,
  approval: null,
  rejection: null,
  order: null,
  receipt: null,
  registeredAssets: [],
  cancelledReason: null,
  closingNote: null,
  nextStatuses: ["SUBMITTED", "CANCELLED"],
  canDecide: false,
  version: 3,
  createdAt: "2026-12-01T08:00:00Z",
  updatedAt: "2026-12-02T08:00:00Z",
};

describe("how many, as people type it", () => {
  it("is a whole number from 1 up", () => {
    expect(readQuantity("3")).toBe(3);
    expect(readQuantity(" 12 ")).toBe(12);
    expect(readQuantity("1,000")).toBe(1000);
    expect(readQuantity("1000000")).toBe(1_000_000);
  });

  it("is nothing else", () => {
    for (const typed of ["", "0", "-1", "1.5", "three", "1000001", "12345678", "1e3"]) {
      expect(readQuantity(typed)).toBeNaN();
    }
  });
});

describe("writing a request", () => {
  const schema = requestSchema(en, TODAY, true, null);
  const f = en.procurement.form;

  it("accepts a filled-in request", () => {
    expect(problems(filled, schema)).toEqual({});
  });

  it("asks for what is missing in plain words", () => {
    const found = problems({ ...filled, kind: "", title: " ", justification: "", departmentId: "" }, schema);
    expect(found).toEqual({
      kind: f.kindRequired,
      title: f.titleRequired,
      justification: f.justificationRequired,
      departmentId: f.departmentRequired,
    });
  });

  it("does not ask someone who writes for their own department to choose one", () => {
    expect(problems({ ...filled, departmentId: "" }, requestSchema(en, TODAY, false, null))).toEqual({});
  });

  it("keeps the title and the reason within what the backend holds", () => {
    expect(problems({ ...filled, title: "x".repeat(200) }, schema)).toEqual({});
    expect(problems({ ...filled, title: "x".repeat(201) }, schema).title).toBeTruthy();
    expect(problems({ ...filled, justification: "x".repeat(4001) }, schema).justification).toBeTruthy();
  });

  it("wants a real day that has not passed for when it is needed", () => {
    expect(problems({ ...filled, neededBy: TODAY }, schema)).toEqual({});
    expect(problems({ ...filled, neededBy: "2027-01-15" }, schema)).toEqual({});
    expect(problems({ ...filled, neededBy: "2026-12-19" }, schema).neededBy).toBe(f.neededByPast);
    expect(problems({ ...filled, neededBy: "2026-02-30" }, schema).neededBy).toBe(f.dayInvalid);
  });

  it("leaves a day alone that a draft already said, even when it has passed", () => {
    const kept = requestSchema(en, TODAY, true, "2026-12-10");
    expect(problems({ ...filled, neededBy: "2026-12-10" }, kept)).toEqual({});
    expect(problems({ ...filled, neededBy: "2026-12-11" }, kept).neededBy).toBe(f.neededByPast);
  });

  it("may be saved with no items at all: a draft is not handed in yet", () => {
    expect(problems({ ...filled, items: [] }, schema)).toEqual({});
    expect(problems({ ...filled, items: [{ ...EMPTY_ROW }] }, schema)).toEqual({});
  });

  it("checks each row that has something written in it, next to the field", () => {
    const items = [
      { description: "Power supply", quantity: "3", price: "18500" },
      { description: "", quantity: "1", price: "500" },
      { description: "Rack fan", quantity: "0", price: "" },
      { description: "Cable", quantity: "2", price: "cheap" },
      { ...EMPTY_ROW },
    ];
    expect(problems({ ...filled, items }, schema)).toEqual({
      "items.1.description": f.itemRequired,
      "items.2.quantity": f.quantityInvalid,
      "items.2.price": f.priceRequired,
      "items.3.price": f.priceInvalid,
    });
  });

  it("takes a price of nothing, and a long description only as far as the backend does", () => {
    expect(problems({ ...filled, items: [{ description: "Donated monitor", quantity: "1", price: "0" }] }, schema)).toEqual({});
    const long = [{ description: "x".repeat(501), quantity: "1", price: "1" }];
    expect(problems({ ...filled, items: long }, schema)["items.0.description"]).toContain("500");
  });

  it("holds fifty rows at most", () => {
    const row = { description: "Mouse", quantity: "1", price: "900" };
    expect(problems({ ...filled, items: Array.from({ length: 50 }, () => row) }, schema)).toEqual({});
    expect(problems({ ...filled, items: Array.from({ length: 51 }, () => row) }, schema).items).toBe(
      "A request holds 50 rows at most.",
    );
  });
});

describe("a row nobody wrote in", () => {
  it("is one with no description and no price, whatever the quantity says", () => {
    expect(isBlankRow(EMPTY_ROW)).toBe(true);
    expect(isBlankRow({ description: "  ", quantity: "7", price: " " })).toBe(true);
    expect(isBlankRow({ description: "Mouse", quantity: "1", price: "" })).toBe(false);
    expect(isBlankRow({ description: "", quantity: "1", price: "900" })).toBe(false);
  });
});

describe("the form of a request", () => {
  it("starts empty with one row to write in", () => {
    expect(requestFormValues(null)).toEqual({
      kind: "",
      title: "",
      justification: "",
      departmentId: "",
      neededBy: "",
      items: [EMPTY_ROW],
      caseId: "",
      assetId: "",
    });
  });

  it("starts with what it was written from", () => {
    const values = requestFormValues(null, { departmentId: "d2", caseId: "c9", assetId: null });
    expect(values.departmentId).toBe("d2");
    expect(values.caseId).toBe("c9");
    expect(values.assetId).toBe("");
  });

  it("shows a draft as it is", () => {
    expect(requestFormValues(existing)).toEqual({
      kind: "REPAIR_SERVICE",
      title: "Repair of the server room air conditioner",
      justification: "It drips on the rack.",
      departmentId: "d1",
      neededBy: "2026-12-10",
      items: [
        { description: "Compressor", quantity: "1", price: "42000.5" },
        { description: "Labour", quantity: "2", price: "0" },
      ],
      caseId: "c1",
      assetId: "a1",
    });
  });

  it("gives a draft without items a row to write in", () => {
    expect(requestFormValues({ ...existing, items: [], department: null, neededBy: null }).items).toEqual([EMPTY_ROW]);
  });

  it("does not share its empty row between forms", () => {
    const first = requestFormValues(null);
    first.items[0].description = "Mouse";
    expect(requestFormValues(null).items[0].description).toBe("");
  });
});

describe("what is sent for a request", () => {
  it("is tidied, with blank rows left out and numbers as numbers", () => {
    const details = requestDetails({
      ...filled,
      title: "  Power supplies  ",
      neededBy: "2027-01-15",
      items: [
        { description: " Power supply ", quantity: "3", price: "Rs. 18,500.50" },
        { ...EMPTY_ROW },
        { description: "Donated cable", quantity: "1,000", price: "0" },
      ],
    });
    expect(details).toEqual({
      kind: "EQUIPMENT",
      title: "Power supplies",
      justification: "The old ones overheat and the network goes down.",
      departmentId: "d1",
      neededBy: "2027-01-15",
      caseId: null,
      assetId: null,
      items: [
        { description: "Power supply", quantity: 3, estimatedUnitPrice: 18500.5 },
        { description: "Donated cable", quantity: 1000, estimatedUnitPrice: 0 },
      ],
    });
  });

  it("leaves the department out for someone who writes for their own", () => {
    expect("departmentId" in requestDetails({ ...filled, departmentId: "" })).toBe(false);
  });

  it("always says the case and the asset, because a change replaces everything", () => {
    const details = requestDetails({ ...filled, caseId: "c1", assetId: "a1" });
    expect(details.caseId).toBe("c1");
    expect(details.assetId).toBe("a1");
    expect(requestDetails(filled)).toMatchObject({ caseId: null, assetId: null, neededBy: null });
  });

  it("sends a draft back as it came", () => {
    expect(requestDetails(requestFormValues(existing))).toEqual({
      kind: "REPAIR_SERVICE",
      title: existing.title,
      justification: existing.justification,
      departmentId: "d1",
      neededBy: "2026-12-10",
      caseId: "c1",
      assetId: "a1",
      items: [
        { description: "Compressor", quantity: 1, estimatedUnitPrice: 42000.5 },
        { description: "Labour", quantity: 2, estimatedUnitPrice: 0 },
      ],
    });
  });
});

describe("entering a quotation", () => {
  const schema = quotationSchema(en, TODAY);
  const q = en.procurement.quotations.form;
  const offer: QuotationValues = {
    supplier: "Abans",
    supplierReference: "",
    quotedOn: "2026-12-18",
    amount: "55,000",
    validUntil: "",
    note: "",
  };

  it("accepts a supplier, a day and an amount", () => {
    expect(problems(offer, schema)).toEqual({});
    expect(problems({ ...offer, quotedOn: TODAY, validUntil: "2027-01-31" }, schema)).toEqual({});
  });

  it("asks for what is missing", () => {
    expect(problems({ ...offer, supplier: "", quotedOn: "", amount: "" }, schema)).toEqual({
      supplier: q.supplierRequired,
      quotedOn: q.quotedOnRequired,
      amount: q.amountRequired,
    });
  });

  it("wants an amount above nothing", () => {
    expect(problems({ ...offer, amount: "0" }, schema).amount).toBe(q.amountInvalid);
    expect(problems({ ...offer, amount: "about 5000" }, schema).amount).toBe(q.amountInvalid);
    expect(problems({ ...offer, amount: "0.01" }, schema)).toEqual({});
  });

  it("does not take a quotation dated in the future", () => {
    expect(problems({ ...offer, quotedOn: "2026-12-21" }, schema).quotedOn).toBe(q.quotedOnFuture);
  });

  it("does not let it run out before it was written, but lets it have run out by now", () => {
    expect(problems({ ...offer, validUntil: "2026-12-17" }, schema).validUntil).toBe(q.validBeforeQuoted);
    expect(problems({ ...offer, validUntil: "2026-12-18" }, schema)).toEqual({});
    expect(problems({ ...offer, validUntil: "2026-12-19" }, schema)).toEqual({});
    expect(problems({ ...offer, validUntil: "2026-13-01" }, schema).validUntil).toBe(q.dayInvalid);
  });

  it("starts on today, the day most quotations are entered", () => {
    expect(quotationFormValues(null, TODAY)).toEqual({
      supplier: "",
      supplierReference: "",
      quotedOn: TODAY,
      amount: "",
      validUntil: "",
      note: "",
    });
  });

  it("shows one that is being corrected as it is", () => {
    const stored = {
      supplier: "Abans",
      supplierReference: "Q/118",
      quotedOn: "2026-12-10",
      amount: 55000.75,
      validUntil: "2027-01-10",
      note: null,
    } as Quotation;
    expect(quotationFormValues(stored, TODAY)).toEqual({
      supplier: "Abans",
      supplierReference: "Q/118",
      quotedOn: "2026-12-10",
      amount: "55000.75",
      validUntil: "2027-01-10",
      note: "",
    });
  });

  it("is sent tidied, with what was left empty as nothing", () => {
    expect(quotationDetails({ ...offer, supplier: " Abans ", supplierReference: " Q/118 " })).toEqual({
      supplier: "Abans",
      supplierReference: "Q/118",
      quotedOn: "2026-12-18",
      amount: 55000,
      validUntil: null,
      note: null,
    });
  });
});

describe("recording the order", () => {
  const schema = orderSchema(en, TODAY);
  const o = en.procurement.order;
  const order = { orderReference: "PO-118", orderedOn: "2026-12-19", expectedOn: "" };

  it("accepts a number and a day, with or without the day it is expected", () => {
    expect(problems(order, schema)).toEqual({});
    expect(problems({ ...order, expectedOn: "2026-12-19" }, schema)).toEqual({});
    expect(problems({ ...order, expectedOn: "2027-01-05" }, schema)).toEqual({});
  });

  it("asks for the order number and the day", () => {
    expect(problems({ ...order, orderReference: " ", orderedOn: "" }, schema)).toEqual({
      orderReference: o.referenceRequired,
      orderedOn: o.orderedOnRequired,
    });
  });

  it("does not record an order before it is placed, nor expect it before then", () => {
    expect(problems({ ...order, orderedOn: "2026-12-21" }, schema).orderedOn).toBe(o.orderedOnFuture);
    expect(problems({ ...order, expectedOn: "2026-12-18" }, schema).expectedOn).toBe(o.expectedBeforeOrder);
    expect(problems({ ...order, expectedOn: "soon" }, schema).expectedOn).toBe(o.dayInvalid);
  });

  it("is sent tidied", () => {
    expect(orderDetails({ ...order, orderReference: " PO-118 " })).toEqual({
      orderReference: "PO-118",
      orderedOn: "2026-12-19",
      expectedOn: null,
    });
    expect(orderDetails({ ...order, expectedOn: "2027-01-05" }).expectedOn).toBe("2027-01-05");
  });
});

describe("recording that it arrived", () => {
  const schema = receiptSchema(en, TODAY, "2026-12-14");
  const r = en.procurement.receipt;
  const receipt = { receivedOn: "2026-12-19", reference: "", note: "" };

  it("accepts a day between the order and today", () => {
    expect(problems(receipt, schema)).toEqual({});
    expect(problems({ ...receipt, receivedOn: "2026-12-14" }, schema)).toEqual({});
    expect(problems({ ...receipt, receivedOn: TODAY }, schema)).toEqual({});
  });

  it("asks for the day", () => {
    expect(problems({ ...receipt, receivedOn: "" }, schema).receivedOn).toBe(r.receivedOnRequired);
  });

  it("does not take a day in the future, nor one before it was ordered, and says which day that was", () => {
    expect(problems({ ...receipt, receivedOn: "2026-12-21" }, schema).receivedOn).toBe(r.receivedOnFuture);
    const early = problems({ ...receipt, receivedOn: "2026-12-13" }, schema).receivedOn;
    expect(early).toContain(formatDay("2026-12-14"));
    expect(early).not.toMatch(/[{}]/);
  });

  it("checks nothing against the order when the order's day is not known", () => {
    expect(problems({ ...receipt, receivedOn: "2026-01-01" }, receiptSchema(en, TODAY, null))).toEqual({});
  });

  it("is sent tidied", () => {
    expect(receiptDetails({ receivedOn: "2026-12-19", reference: " GRN-7 ", note: "  " })).toEqual({
      receivedOn: "2026-12-19",
      reference: "GRN-7",
      note: null,
    });
  });
});

describe("entering a piece in the asset register", () => {
  const schema = registerSchema(en);
  const r = en.procurement.register;
  const piece: RegisterValues = {
    category: "NETWORK_DEVICE",
    description: "Power supply for the core switch",
    locationId: "l1",
    serialNumber: "",
    inventoryNumber: "",
    warrantyUntil: "",
    unitCost: "18500",
    notes: "",
  };

  it("accepts what kind it is, what it is and where it is kept", () => {
    expect(problems(piece, schema)).toEqual({});
    expect(problems({ ...piece, unitCost: "", warrantyUntil: "2029-12-31" }, schema)).toEqual({});
  });

  it("asks for what is missing", () => {
    expect(problems({ ...piece, category: "", description: "", locationId: "" }, schema)).toEqual({
      category: r.categoryRequired,
      description: r.descriptionRequired,
      locationId: r.locationRequired,
    });
  });

  it("wants a real day and a real amount where they are given", () => {
    expect(problems({ ...piece, warrantyUntil: "2029-02-30" }, schema).warrantyUntil).toBe(r.dayInvalid);
    expect(problems({ ...piece, unitCost: "a lot" }, schema).unitCost).toBe(r.costInvalid);
  });

  it("starts from the line: what it is and what one was thought to cost", () => {
    expect(registerFormValues({ description: "Power supply", estimatedUnitPrice: 18500.5 })).toEqual({
      category: "",
      description: "Power supply",
      locationId: "",
      serialNumber: "",
      inventoryNumber: "",
      warrantyUntil: "",
      unitCost: "18500.5",
      notes: "",
    });
  });

  it("cuts a line's long description to what the register holds", () => {
    expect(registerFormValues({ description: "x".repeat(500), estimatedUnitPrice: 1 }).description).toHaveLength(300);
  });

  it("keeps for the next piece what the pieces share, and empties what tells them apart", () => {
    const saved = { ...piece, serialNumber: "SN-1", inventoryNumber: "BOR/ICT/118", warrantyUntil: "2029-12-31", notes: "Spare" };
    expect(nextPieceValues(saved)).toEqual({ ...saved, serialNumber: "", inventoryNumber: "" });
  });

  it("is sent with the line it belongs to", () => {
    expect(registerDetails(2, { ...piece, description: " Power supply ", serialNumber: " SN-1 ", unitCost: "18,500.50" })).toEqual({
      lineNumber: 2,
      category: "NETWORK_DEVICE",
      description: "Power supply",
      locationId: "l1",
      serialNumber: "SN-1",
      inventoryNumber: null,
      warrantyUntil: null,
      unitCost: 18500.5,
      notes: null,
    });
  });

  it("leaves the cost out when none is given, so the backend takes the line's estimate", () => {
    expect("unitCost" in registerDetails(1, { ...piece, unitCost: "" })).toBe(false);
    expect(registerDetails(1, { ...piece, unitCost: "0" }).unitCost).toBe(0);
  });
});
