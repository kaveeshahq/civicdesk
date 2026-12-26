import { describe, expect, it } from "vitest";

import type { Asset } from "@/lib/api/types";
import { en } from "@/lib/messages/en";

import {
  assetChange,
  assetDetails,
  assetFormValues,
  assetSchema,
  changeSchema,
  disposeSchema,
  disposing,
  giveSchema,
  giving,
  newAsset,
  nextAssetValues,
  readMoney,
  takeBackSchema,
  workDone,
  workSchema,
} from "./asset-schema";

const TODAY = "2026-12-20";
const f = en.assets.form;

type Parser = { safeParse: (values: unknown) => { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } } };

function problems(using: Parser, values: Record<string, string>): Record<string, string> {
  const result = using.safeParse(values);
  if (result.success || !result.error) {
    return {};
  }
  return Object.fromEntries(result.error.issues.map((issue) => [String(issue.path[0]), issue.message]));
}

const entry = {
  category: "LAPTOP",
  description: "Dell Latitude 5440",
  locationId: "loc-1",
  condition: "GOOD",
  inventoryNumber: "",
  serialNumber: "",
  purchasedOn: "",
  supplier: "",
  purchaseCost: "",
  purchaseReference: "",
  warrantyUntil: "",
  notes: "",
};

describe("money as people type it", () => {
  it("reads plain numbers, commas and a leading Rs.", () => {
    expect(readMoney("185000")).toBe(185000);
    expect(readMoney("185,000.50")).toBe(185000.5);
    expect(readMoney(" Rs. 1,250 ")).toBe(1250);
    expect(readMoney("0")).toBe(0);
  });

  it("reads nothing typed as no amount", () => {
    expect(readMoney("")).toBeNull();
    expect(readMoney("   ")).toBeNull();
  });

  it("refuses what is not an amount", () => {
    expect(readMoney("abc")).toBeNaN();
    expect(readMoney("-5")).toBeNaN();
    expect(readMoney("12.345")).toBeNaN();
    expect(readMoney("1e5")).toBeNaN();
  });
});

describe("entering an asset", () => {
  const entering = assetSchema(en, TODAY, true);

  it("needs only what it is and where it is kept", () => {
    expect(problems(entering, entry)).toEqual({});
  });

  it("says what is missing, next to its field", () => {
    expect(problems(entering, { ...entry, category: "", description: "  ", locationId: "" })).toEqual({
      category: f.categoryRequired,
      description: f.descriptionRequired,
      locationId: f.locationRequired,
    });
  });

  it("does not ask where it is kept when an entry is corrected", () => {
    expect(problems(assetSchema(en, TODAY, false), { ...entry, locationId: "" })).toEqual({});
  });

  it("refuses a purchase in the future, but not one today", () => {
    expect(problems(entering, { ...entry, purchasedOn: "2026-12-21" })).toEqual({ purchasedOn: f.purchasedInFuture });
    expect(problems(entering, { ...entry, purchasedOn: TODAY })).toEqual({});
  });

  it("refuses a day that does not exist", () => {
    expect(problems(entering, { ...entry, purchasedOn: "2026-02-30" })).toEqual({ purchasedOn: f.dayInvalid });
    expect(problems(entering, { ...entry, warrantyUntil: "soon" })).toEqual({ warrantyUntil: f.dayInvalid });
  });

  it("refuses a warranty that ends before the purchase", () => {
    expect(problems(entering, { ...entry, purchasedOn: "2026-06-01", warrantyUntil: "2026-05-31" })).toEqual({
      warrantyUntil: f.warrantyBeforePurchase,
    });
    expect(problems(entering, { ...entry, purchasedOn: "2026-06-01", warrantyUntil: "2029-06-01" })).toEqual({});
  });

  it("lets a warranty end in the future", () => {
    expect(problems(entering, { ...entry, warrantyUntil: "2029-01-01" })).toEqual({});
  });

  it("refuses a cost that is not an amount", () => {
    expect(problems(entering, { ...entry, purchaseCost: "about 2 lakhs" })).toEqual({ purchaseCost: f.costInvalid });
    expect(problems(entering, { ...entry, purchaseCost: "185,000.00" })).toEqual({});
  });

  it("sends empty details as none, and the cost as a number", () => {
    const sent = newAsset({ ...entry, description: "  Dell Latitude 5440 ", serialNumber: " SN-1 ", purchaseCost: "185,000" });
    expect(sent).toEqual({
      category: "LAPTOP",
      description: "Dell Latitude 5440",
      inventoryNumber: null,
      serialNumber: "SN-1",
      purchasedOn: null,
      supplier: null,
      purchaseCost: 185000,
      purchaseReference: null,
      warrantyUntil: null,
      notes: null,
      locationId: "loc-1",
      condition: "GOOD",
    });
  });

  it("does not send the place or the condition with a correction", () => {
    const sent = assetDetails(entry);
    expect(sent).not.toHaveProperty("locationId");
    expect(sent).not.toHaveProperty("condition");
  });

  it("starts empty, in good condition", () => {
    expect(assetFormValues()).toEqual({ ...entry, category: "", description: "", locationId: "" });
  });

  it("starts from the entry when one is corrected", () => {
    const existing = {
      category: "PRINTER",
      description: "HP LaserJet",
      location: { id: "loc-2", code: "K", name: "Kandy" },
      condition: "FAIR",
      inventoryNumber: "INV-9",
      serialNumber: null,
      purchasedOn: "2024-03-01",
      supplier: "Metropolitan",
      purchaseCost: 95000.5,
      purchaseReference: null,
      warrantyUntil: "2027-03-01",
      notes: null,
    } as Asset;
    expect(assetFormValues(existing)).toEqual({
      category: "PRINTER",
      description: "HP LaserJet",
      locationId: "loc-2",
      condition: "FAIR",
      inventoryNumber: "INV-9",
      serialNumber: "",
      purchasedOn: "2024-03-01",
      supplier: "Metropolitan",
      purchaseCost: "95000.5",
      purchaseReference: "",
      warrantyUntil: "2027-03-01",
      notes: "",
    });
  });

  it("keeps what a delivery shares for the next piece, and empties the rest", () => {
    const next = nextAssetValues({
      ...entry,
      inventoryNumber: "INV-1",
      serialNumber: "SN-1",
      purchasedOn: "2026-11-01",
      supplier: "Metropolitan",
      purchaseCost: "185000",
      purchaseReference: "PO-77",
      warrantyUntil: "2029-11-01",
      notes: "First of ten",
    });
    expect(next).toEqual({
      ...entry,
      description: "",
      purchasedOn: "2026-11-01",
      supplier: "Metropolitan",
      purchaseCost: "185000",
      purchaseReference: "PO-77",
      warrantyUntil: "2029-11-01",
    });
  });
});

describe("giving an asset to someone", () => {
  const g = en.assets.give;
  const schema = giveSchema(en, TODAY, null);
  const base = { kind: "MEMBER", departmentId: "", membershipId: "m1", holderName: "", assignedOn: TODAY, note: "" };

  it("accepts a member, a name, or a department", () => {
    expect(problems(schema, base)).toEqual({});
    expect(problems(schema, { ...base, kind: "NAME", membershipId: "", holderName: "K. Silva" })).toEqual({});
    expect(problems(schema, { ...base, kind: "DEPARTMENT", membershipId: "", departmentId: "d1" })).toEqual({});
  });

  it("asks who gets it", () => {
    expect(problems(schema, { ...base, kind: "" })).toEqual({ kind: g.kindRequired });
    expect(problems(schema, { ...base, membershipId: "" })).toEqual({ membershipId: g.memberRequired });
    expect(problems(schema, { ...base, kind: "NAME" })).toEqual({ holderName: g.nameRequired });
    expect(problems(schema, { ...base, kind: "DEPARTMENT" })).toEqual({ departmentId: g.departmentRequired });
  });

  it("needs a day that is not in the future", () => {
    expect(problems(schema, { ...base, assignedOn: "" })).toEqual({ assignedOn: g.dayRequired });
    expect(problems(schema, { ...base, assignedOn: "2026-12-21" })).toEqual({ assignedOn: g.dayInFuture });
  });

  it("does not pass it on before the present holder got it", () => {
    const passingOn = giveSchema(en, TODAY, "2026-12-10");
    expect(problems(passingOn, { ...base, assignedOn: "2026-12-09" }).assignedOn).toContain("10 December 2026");
    expect(problems(passingOn, { ...base, assignedOn: "2026-12-10" })).toEqual({});
  });

  it("gives a member the asset together with their own department", () => {
    expect(giving({ ...base, departmentId: "d-narrowed", note: " for field work " }, "d-own")).toEqual({
      holderMembershipId: "m1",
      holderName: null,
      departmentId: "d-own",
      assignedOn: TODAY,
      note: "for field work",
    });
    expect(giving(base, null).departmentId).toBeNull();
  });

  it("sends a name in words, with a department if one was chosen", () => {
    expect(giving({ ...base, kind: "NAME", membershipId: "m-left-over", holderName: " K. Silva ", departmentId: "d1" }, "d-own")).toEqual({
      holderMembershipId: null,
      holderName: "K. Silva",
      departmentId: "d1",
      assignedOn: TODAY,
      note: null,
    });
  });

  it("sends a department alone", () => {
    expect(giving({ ...base, kind: "DEPARTMENT", membershipId: "m-left-over", holderName: "left over", departmentId: "d1" }, null)).toEqual({
      holderMembershipId: null,
      holderName: null,
      departmentId: "d1",
      assignedOn: TODAY,
      note: null,
    });
  });
});

describe("taking an asset back", () => {
  const b = en.assets.takeBack;

  it("needs a day, not in the future and not before it was given", () => {
    const schema = takeBackSchema(en, TODAY, "2026-12-10");
    expect(problems(schema, { endedOn: "", note: "" })).toEqual({ endedOn: b.dayRequired });
    expect(problems(schema, { endedOn: "2026-12-21", note: "" })).toEqual({ endedOn: b.dayInFuture });
    expect(problems(schema, { endedOn: "2026-12-09", note: "" }).endedOn).toContain("10 December 2026");
    expect(problems(schema, { endedOn: "2026-12-10", note: "" })).toEqual({});
  });
});

describe("the small changes", () => {
  it("needs a place to move to", () => {
    const schema = changeSchema(en, "location");
    expect(problems(schema, { value: "", note: "" })).toEqual({ value: en.assets.change.location.required });
    expect(problems(schema, { value: "loc-2", note: "" })).toEqual({});
  });

  it("accepts only what an asset the institution has can be", () => {
    const schema = changeSchema(en, "status");
    expect(problems(schema, { value: "UNDER_REPAIR", note: "" })).toEqual({});
    expect(problems(schema, { value: "DISPOSED", note: "" })).toHaveProperty("value");
    expect(problems(schema, { value: "", note: "" })).toHaveProperty("value");
  });

  it("accepts only a known condition", () => {
    const schema = changeSchema(en, "condition");
    expect(problems(schema, { value: "NOT_WORKING", note: "" })).toEqual({});
    expect(problems(schema, { value: "BROKEN", note: "" })).toHaveProperty("value");
  });

  it("sends each change under its own name", () => {
    expect(assetChange("location", { value: "loc-2", note: " new office " })).toEqual({
      kind: "location",
      locationId: "loc-2",
      note: "new office",
    });
    expect(assetChange("status", { value: "UNDER_REPAIR", note: "" })).toEqual({
      kind: "status",
      status: "UNDER_REPAIR",
      note: null,
    });
    expect(assetChange("condition", { value: "POOR", note: "" })).toEqual({ kind: "condition", condition: "POOR", note: null });
  });
});

describe("recording a disposal", () => {
  const d = en.assets.dispose;
  const filled = { disposedOn: TODAY, method: "CONDEMNED", reason: "Beyond economical repair", reference: "" };

  it("needs when, how and why", () => {
    const schema = disposeSchema(en, TODAY, null);
    expect(problems(schema, filled)).toEqual({});
    expect(problems(schema, { disposedOn: "", method: "", reason: " ", reference: "" })).toEqual({
      disposedOn: d.dayRequired,
      method: d.methodRequired,
      reason: d.reasonRequired,
    });
  });

  it("refuses a day in the future or before the purchase", () => {
    const schema = disposeSchema(en, TODAY, "2024-03-01");
    expect(problems(schema, { ...filled, disposedOn: "2026-12-21" })).toEqual({ disposedOn: d.dayInFuture });
    expect(problems(schema, { ...filled, disposedOn: "2024-02-29" }).disposedOn).toContain("1 March 2024");
    expect(problems(schema, { ...filled, disposedOn: "2024-03-01" })).toEqual({});
  });

  it("sends the approval reference only when there is one", () => {
    expect(disposing({ ...filled, reason: " Beyond economical repair " })).toEqual({
      disposedOn: TODAY,
      method: "CONDEMNED",
      reason: "Beyond economical repair",
      reference: null,
    });
    expect(disposing({ ...filled, reference: " BOS/2026/14 " }).reference).toBe("BOS/2026/14");
  });
});

describe("writing down work", () => {
  const w = en.assets.work.form;
  const filled = {
    kind: "REPAIR",
    performedOn: TODAY,
    description: "Replaced the power supply",
    performedBy: "Abans Service Centre",
    cost: "",
    caseId: "",
  };

  it("needs what was done, when, and by whom", () => {
    const schema = workSchema(en, TODAY, null);
    expect(problems(schema, filled)).toEqual({});
    expect(problems(schema, { ...filled, kind: "", performedOn: "", description: "", performedBy: " " })).toEqual({
      kind: w.kindRequired,
      performedOn: w.dayRequired,
      description: w.descriptionRequired,
      performedBy: w.performedByRequired,
    });
  });

  it("is written down once the work is done, and not before the purchase", () => {
    const schema = workSchema(en, TODAY, "2024-03-01");
    expect(problems(schema, { ...filled, performedOn: "2026-12-21" })).toEqual({ performedOn: w.dayInFuture });
    expect(problems(schema, { ...filled, performedOn: "2024-02-01" }).performedOn).toContain("1 March 2024");
  });

  it("refuses a cost that is not an amount", () => {
    expect(problems(workSchema(en, TODAY, null), { ...filled, cost: "free" })).toEqual({ cost: w.costInvalid });
  });

  it("sends the cost as a number and the case only when one was chosen", () => {
    expect(workDone({ ...filled, cost: "12,500.50", caseId: "c1" })).toEqual({
      performedOn: TODAY,
      kind: "REPAIR",
      description: "Replaced the power supply",
      performedBy: "Abans Service Centre",
      cost: 12500.5,
      caseId: "c1",
    });
    expect(workDone(filled)).toMatchObject({ cost: null, caseId: null });
  });
});
