import { describe, expect, it } from "vitest";

import type { ProcurementItem, ProcurementRequest, ProcurementStatus } from "@/lib/api/types";
import { en } from "@/lib/messages/en";

import {
  approvalBlocker,
  awaitsDecision,
  decisionStep,
  handInBlocker,
  isApproved,
  isFinal,
  isLate,
  itemsTotal,
  lineLeft,
  lineTotal,
  mayWorkOn,
  pieces,
  PROCUREMENT_STATUSES,
  PROCUREMENT_STEPS,
  procurementProgress,
  procurementReader,
  procurementStatusTone,
  quotationsOpen,
  requestActions,
  seesProcurement,
  standing,
  viewQuery,
  viewsFor,
  viewTakesStage,
  type ProcurementReader,
  type RequestActions,
} from "./rules";

const TODAY = "2026-12-20";

/** What the backend says each stage can move to through the status endpoint. */
const NEXT: Record<ProcurementStatus, ProcurementStatus[]> = {
  DRAFT: ["SUBMITTED", "CANCELLED"],
  SUBMITTED: ["DRAFT", "CANCELLED"],
  DEPARTMENT_APPROVED: ["DRAFT", "CANCELLED"],
  APPROVED: ["CANCELLED"],
  ORDERED: ["CANCELLED"],
  RECEIVED: ["CLOSED"],
  CLOSED: [],
  REJECTED: [],
  CANCELLED: [],
};

const line = (over: Partial<ProcurementItem> = {}): ProcurementItem => ({
  lineNumber: 1,
  description: "Power supply for the core switch",
  quantity: 3,
  estimatedUnitPrice: 18500,
  estimatedTotal: 55500,
  registeredCount: 0,
  ...over,
});

const WRITER = "m-writer";

function request(status: ProcurementStatus, over: Partial<ProcurementRequest> = {}): ProcurementRequest {
  return {
    id: "r1",
    requestNumber: "PR-2026-0003",
    status,
    kind: "EQUIPMENT",
    title: "Power supplies for the core switch",
    justification: "The old ones overheat.",
    department: { id: "d1", code: "ICT", name: "ICT Division" },
    neededBy: null,
    linkedCase: null,
    asset: null,
    requestedBy: { membershipId: WRITER, displayName: "Nimal Perera" },
    items: [line()],
    estimatedTotal: 55500,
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
    nextStatuses: NEXT[status],
    canDecide: false,
    version: 1,
    createdAt: "2026-12-01T08:00:00Z",
    updatedAt: "2026-12-10T08:00:00Z",
    ...over,
  };
}

const reader = (over: Partial<ProcurementReader> = {}): ProcurementReader => ({
  membershipId: "m-other",
  canRequest: false,
  canManage: false,
  decides: false,
  canRegister: false,
  ...over,
});

/** The names of what is offered, so a test reads as a list. */
function offered(actions: RequestActions): string[] {
  return Object.entries(actions)
    .filter(([, allowed]) => allowed)
    .map(([name]) => name)
    .sort();
}

describe("the views of the list", () => {
  it("ask the backend for the right requests", () => {
    expect(viewQuery("open")).toEqual({ open: true });
    expect(viewQuery("deciding")).toEqual({ awaitingDecision: true });
    expect(viewQuery("toOrder")).toEqual({ status: "APPROVED" });
    expect(viewQuery("onOrder")).toEqual({ status: "ORDERED" });
    expect(viewQuery("mine")).toEqual({ mine: true });
    expect(viewQuery("all")).toEqual({});
  });

  it("offer 'My requests' only to someone who writes requests", () => {
    expect(viewsFor(true)).toEqual(["open", "deciding", "toOrder", "onOrder", "mine", "all"]);
    expect(viewsFor(false)).toEqual(["open", "deciding", "toOrder", "onOrder", "all"]);
  });

  it("can be narrowed by stage only where the view leaves the stage open", () => {
    expect(viewTakesStage("all")).toBe(true);
    expect(viewTakesStage("mine")).toBe(true);
    expect(viewTakesStage("open")).toBe(false);
    expect(viewTakesStage("deciding")).toBe(false);
    expect(viewTakesStage("toOrder")).toBe(false);
    expect(viewTakesStage("onOrder")).toBe(false);
  });
});

describe("the stages of a request", () => {
  it("end with closed, rejected and cancelled", () => {
    expect(PROCUREMENT_STATUSES.filter(isFinal)).toEqual(["CLOSED", "REJECTED", "CANCELLED"]);
  });

  it("wait for a decision once handed in, until the final approval", () => {
    expect(PROCUREMENT_STATUSES.filter(awaitsDecision)).toEqual(["SUBMITTED", "DEPARTMENT_APPROVED"]);
  });

  it("stay approved whatever came after", () => {
    expect(PROCUREMENT_STATUSES.filter(isApproved)).toEqual(["APPROVED", "ORDERED", "RECEIVED", "CLOSED"]);
  });

  it("take quotations until the final approval is given", () => {
    expect(PROCUREMENT_STATUSES.filter(quotationsOpen)).toEqual(["DRAFT", "SUBMITTED", "DEPARTMENT_APPROVED"]);
  });

  it("each have a colour and a name", () => {
    expect(procurementStatusTone("DRAFT")).toBe("neutral");
    expect(procurementStatusTone("SUBMITTED")).toBe("warning");
    expect(procurementStatusTone("DEPARTMENT_APPROVED")).toBe("warning");
    expect(procurementStatusTone("APPROVED")).toBe("info");
    expect(procurementStatusTone("ORDERED")).toBe("info");
    expect(procurementStatusTone("RECEIVED")).toBe("success");
    expect(procurementStatusTone("REJECTED")).toBe("danger");
    expect(procurementStatusTone("CANCELLED")).toBe("neutral");
    for (const status of PROCUREMENT_STATUSES) {
      expect(en.procurementStatus[status]).toBeTruthy();
    }
  });

  it("say which step a decision is", () => {
    expect(decisionStep("SUBMITTED")).toBe("department");
    expect(decisionStep("DEPARTMENT_APPROVED")).toBe("final");
    expect(decisionStep("DRAFT")).toBeNull();
    expect(decisionStep("APPROVED")).toBeNull();
  });
});

describe("how far a request is", () => {
  it("shows what is behind, where it is, and what is ahead", () => {
    const progress = procurementProgress("APPROVED");
    expect(progress?.map((step) => step.key)).toEqual([...PROCUREMENT_STEPS]);
    expect(progress?.map((step) => step.state)).toEqual([
      "done",
      "done",
      "done",
      "current",
      "upcoming",
      "upcoming",
      "upcoming",
    ]);
  });

  it("starts at the draft", () => {
    expect(procurementProgress("DRAFT")?.map((step) => step.state)).toEqual([
      "current",
      "upcoming",
      "upcoming",
      "upcoming",
      "upcoming",
      "upcoming",
      "upcoming",
    ]);
  });

  it("has everything behind it once closed", () => {
    expect(procurementProgress("CLOSED")?.every((step) => step.state === "done")).toBe(true);
  });

  it("shows nothing for a request that was rejected or cancelled", () => {
    expect(procurementProgress("REJECTED")).toBeNull();
    expect(procurementProgress("CANCELLED")).toBeNull();
  });
});

describe("who the reader is", () => {
  it("is read off their permissions", () => {
    const admin = procurementReader("m1", () => true);
    expect(admin).toEqual({ membershipId: "m1", canRequest: true, canManage: true, decides: true, canRegister: true });

    const manager = procurementReader("m2", (permission) =>
      ["institution.procurement.request", "institution.procurement.view-department", "institution.procurement.approve-department"].includes(permission),
    );
    expect(manager).toEqual({ membershipId: "m2", canRequest: true, canManage: false, decides: true, canRegister: false });

    expect(procurementReader("m3", () => false)).toEqual({
      membershipId: "m3",
      canRequest: false,
      canManage: false,
      decides: false,
      canRegister: false,
    });
  });

  it("sees procurement with any one of the three ways in, and not otherwise", () => {
    expect(seesProcurement((p) => p === "institution.procurement.request")).toBe(true);
    expect(seesProcurement((p) => p === "institution.procurement.manage")).toBe(true);
    expect(seesProcurement((p) => p === "institution.procurement.view-department")).toBe(true);
    expect(seesProcurement((p) => p === "institution.asset.manage")).toBe(false);
    expect(seesProcurement(() => false)).toBe(false);
  });

  it("may work on a request they wrote, or any when they look after procurement", () => {
    const item = request("DRAFT");
    expect(mayWorkOn(reader({ membershipId: WRITER, canRequest: true }), item)).toBe(true);
    expect(mayWorkOn(reader({ canRequest: true }), item)).toBe(false);
    expect(mayWorkOn(reader({ canManage: true }), item)).toBe(true);
    // Seeing a department's requests is not changing them.
    expect(mayWorkOn(reader({ decides: true }), item)).toBe(false);
    expect(mayWorkOn(reader({ membershipId: WRITER, canRequest: true }), { requestedBy: null })).toBe(false);
  });
});

describe("what may be done to a request", () => {
  const writer = reader({ membershipId: WRITER, canRequest: true });
  const officer = reader({ canRequest: true, canManage: true, canRegister: true });
  const decider = reader({ canRequest: true, decides: true });

  it("lets the writer change, hand in and cancel a draft, and gather quotations", () => {
    expect(offered(requestActions(writer, request("DRAFT")))).toEqual(["cancel", "change", "handIn", "quotations"]);
  });

  it("lets those who look after procurement do the same to anyone's draft", () => {
    expect(offered(requestActions(officer, request("DRAFT")))).toEqual(["cancel", "change", "handIn", "quotations"]);
  });

  it("offers nothing to someone who only sees it", () => {
    for (const status of PROCUREMENT_STATUSES) {
      expect(offered(requestActions(decider, request(status)))).toEqual([]);
    }
  });

  it("lets the writer take a handed-in request back or cancel it, but not decide it", () => {
    expect(offered(requestActions(writer, request("SUBMITTED")))).toEqual(["cancel", "quotations", "sendBack"]);
    expect(offered(requestActions(writer, request("DEPARTMENT_APPROVED")))).toEqual(["cancel", "quotations", "sendBack"]);
  });

  it("lets whoever's turn it is decide and send back, and nothing else", () => {
    expect(offered(requestActions(decider, request("SUBMITTED", { canDecide: true })))).toEqual(["decide", "sendBack"]);
    expect(offered(requestActions(decider, request("DEPARTMENT_APPROVED", { canDecide: true })))).toEqual([
      "decide",
      "sendBack",
    ]);
  });

  it("never offers a decision outside the two waiting stages, whatever the request says", () => {
    for (const status of ["DRAFT", "APPROVED", "ORDERED", "RECEIVED", "CLOSED", "REJECTED", "CANCELLED"] as const) {
      expect(requestActions(officer, request(status, { canDecide: true })).decide).toBe(false);
    }
  });

  it("leaves an approved request to those who look after procurement: order it, or call it off", () => {
    expect(offered(requestActions(officer, request("APPROVED")))).toEqual(["cancel", "order"]);
    expect(offered(requestActions(writer, request("APPROVED")))).toEqual([]);
  });

  it("records the delivery of what is on order", () => {
    expect(offered(requestActions(officer, request("ORDERED")))).toEqual(["cancel", "receive"]);
    expect(offered(requestActions(writer, request("ORDERED")))).toEqual([]);
  });

  it("enters what arrived in the register and closes", () => {
    expect(offered(requestActions(officer, request("RECEIVED")))).toEqual(["close", "register"]);
    // Without the asset register, the delivery can still be closed.
    expect(offered(requestActions(reader({ canManage: true }), request("RECEIVED")))).toEqual(["close"]);
    expect(offered(requestActions(writer, request("RECEIVED")))).toEqual([]);
  });

  it("offers nothing once it is over", () => {
    for (const status of ["CLOSED", "REJECTED", "CANCELLED"] as const) {
      expect(offered(requestActions(officer, request(status)))).toEqual([]);
      expect(offered(requestActions(writer, request(status)))).toEqual([]);
    }
  });

  it("goes by what the backend says can follow", () => {
    // A draft that the backend would not let be handed in or cancelled is not offered either.
    expect(offered(requestActions(writer, request("DRAFT", { nextStatuses: [] })))).toEqual(["change", "quotations"]);
    expect(requestActions(officer, request("RECEIVED", { nextStatuses: [] })).close).toBe(false);
  });
});

describe("what stands in the way of handing in", () => {
  it("is nothing when there are items and no recommendation to explain", () => {
    expect(handInBlocker(request("DRAFT"))).toBeNull();
  });

  it("is a request that asks for nothing", () => {
    expect(handInBlocker(request("DRAFT", { items: [] }))).toBe("no-items");
  });

  it("is a recommended quotation that is not the cheapest and does not say why", () => {
    const recommendation = { quotationId: "q1", supplier: "Abans", amount: 60000, reason: null, cheapest: false };
    expect(handInBlocker(request("DRAFT", { recommendation }))).toBe("unexplained");
    expect(handInBlocker(request("DRAFT", { recommendation: { ...recommendation, reason: "   " } }))).toBe("unexplained");
    expect(handInBlocker(request("DRAFT", { recommendation: { ...recommendation, reason: "Three-year warranty" } }))).toBeNull();
    expect(handInBlocker(request("DRAFT", { recommendation: { ...recommendation, cheapest: true } }))).toBeNull();
  });
});

describe("what stands in the way of the final approval", () => {
  const recommendation = { quotationId: "q1", supplier: "Abans", amount: 60000, reason: null, cheapest: true };
  const quotations = [
    { id: "q1", expired: false, withdrawn: false },
    { id: "q2", expired: true, withdrawn: false },
  ];

  it("is nothing at the department's step, which needs no quotation", () => {
    expect(approvalBlocker(request("SUBMITTED"), [])).toBeNull();
  });

  it("is a missing recommendation", () => {
    expect(approvalBlocker(request("DEPARTMENT_APPROVED"), quotations)).toBe("no-recommendation");
    expect(approvalBlocker(request("DEPARTMENT_APPROVED"), null)).toBe("no-recommendation");
  });

  it("is a recommended quotation whose validity has run out", () => {
    const expired = { ...recommendation, quotationId: "q2" };
    expect(approvalBlocker(request("DEPARTMENT_APPROVED", { recommendation: expired }), quotations)).toBe("expired");
  });

  it("is a recommendation that is not the cheapest and does not say why", () => {
    const dearer = { ...recommendation, cheapest: false };
    expect(approvalBlocker(request("DEPARTMENT_APPROVED", { recommendation: dearer }), quotations)).toBe("unexplained");
    expect(
      approvalBlocker(request("DEPARTMENT_APPROVED", { recommendation: { ...dearer, reason: "Local support" } }), quotations),
    ).toBeNull();
  });

  it("is nothing when the recommended quotation is valid and the cheapest", () => {
    expect(approvalBlocker(request("DEPARTMENT_APPROVED", { recommendation }), quotations)).toBeNull();
    // While the quotations are still loading, nothing is called expired.
    expect(approvalBlocker(request("DEPARTMENT_APPROVED", { recommendation }), null)).toBeNull();
  });
});

describe("the pieces of a request", () => {
  it("are counted over all its lines", () => {
    const items = [line({ quantity: 3, registeredCount: 2 }), line({ lineNumber: 2, quantity: 1, registeredCount: 0 })];
    expect(pieces({ items })).toEqual({ asked: 4, entered: 2 });
    expect(pieces({ items: [] })).toEqual({ asked: 0, entered: 0 });
  });

  it("can be entered until the line is full", () => {
    expect(lineLeft({ quantity: 3, registeredCount: 2 })).toBe(1);
    expect(lineLeft({ quantity: 3, registeredCount: 3 })).toBe(0);
    expect(lineLeft({ quantity: 3, registeredCount: 4 })).toBe(0);
  });
});

describe("how things stand, in one sentence", () => {
  const words = en.procurement.standing;
  const day = (iso: string) => `<${iso}>`;
  const says = (item: ProcurementRequest, today = TODAY) => standing(item, today, words, day);

  it("tells a draft that asks for nothing from one that is ready", () => {
    expect(says(request("DRAFT"))).toBe(words.draft);
    expect(says(request("DRAFT", { items: [] }))).toBe(words.draftEmpty);
  });

  it("says whose turn it is", () => {
    expect(says(request("SUBMITTED", { canDecide: true }))).toBe("Waiting for your decision");
    expect(says(request("SUBMITTED"))).toBe("Waiting for ICT Division to agree");
    expect(says(request("SUBMITTED", { department: null }))).toBe(words.waitingDepartment);
    expect(says(request("DEPARTMENT_APPROVED", { canDecide: true }))).toBe("Waiting for your final approval");
    expect(says(request("DEPARTMENT_APPROVED"))).toBe(words.waitingFinal);
  });

  it("names the supplier of an approved request", () => {
    const approval = { by: null, at: "2026-12-12T08:00:00Z", note: null, quotationId: "q1", supplier: "Abans", amount: 55000 };
    expect(says(request("APPROVED", { approval }))).toBe("Approved. To be ordered from Abans.");
    expect(says(request("APPROVED", { approval: { ...approval, supplier: null } }))).toBe(words.approved);
    expect(says(request("APPROVED"))).toBe(words.approved);
  });

  it("says when an order was placed, when it is expected, and when it is late", () => {
    const order = { reference: "PO-118", orderedOn: "2026-12-14", expectedOn: null };
    expect(says(request("ORDERED", { order }))).toBe("Ordered on <2026-12-14>");
    expect(says(request("ORDERED", { order: { ...order, expectedOn: "2026-12-28" } }))).toBe(
      "Ordered on <2026-12-14>, expected on <2026-12-28>",
    );
    // Expected today is not late yet.
    expect(says(request("ORDERED", { order: { ...order, expectedOn: TODAY } }))).toBe(
      "Ordered on <2026-12-14>, expected on <2026-12-20>",
    );
    expect(says(request("ORDERED", { order: { ...order, expectedOn: "2026-12-18" } }))).toBe(
      "Ordered on <2026-12-14>. It was expected on <2026-12-18>.",
    );
    // While the day is not known, nothing is called late.
    expect(says(request("ORDERED", { order: { ...order, expectedOn: "2026-12-18" } }), "")).toBe(
      "Ordered on <2026-12-14>, expected on <2026-12-18>",
    );
    expect(says(request("ORDERED"))).toBe("Ordered on");
  });

  it("says how much of a delivery is in the asset register", () => {
    const receipt = { receivedOn: "2026-12-19", reference: null };
    expect(says(request("RECEIVED", { receipt }))).toBe("Arrived on <2026-12-19>");
    expect(says(request("RECEIVED", { receipt, items: [line({ registeredCount: 2 })] }))).toBe(
      "Arrived on <2026-12-19>. 2 of 3 entered in the asset register.",
    );
  });

  it("says how it ended", () => {
    expect(says(request("CLOSED"))).toBe(words.closed);
    expect(says(request("REJECTED"))).toBe(words.rejected);
    expect(says(request("CANCELLED"))).toBe(words.cancelled);
  });

  it("leaves no blank to fill in any sentence", () => {
    const full = request("RECEIVED", {
      canDecide: true,
      approval: { by: null, at: "2026-12-12T08:00:00Z", note: null, quotationId: "q1", supplier: "Abans", amount: 1 },
      order: { reference: "PO-118", orderedOn: "2026-12-14", expectedOn: "2026-12-18" },
      receipt: { receivedOn: "2026-12-19", reference: null },
      items: [line({ registeredCount: 1 })],
    });
    for (const status of PROCUREMENT_STATUSES) {
      expect(says({ ...full, status })).not.toMatch(/[{}]/);
      expect(says({ ...full, status, canDecide: false })).not.toMatch(/[{}]/);
    }
  });
});

describe("an order that is late", () => {
  const order = { reference: "PO-118", orderedOn: "2026-12-14", expectedOn: "2026-12-18" };

  it("is one on order whose expected day has passed", () => {
    expect(isLate(request("ORDERED", { order }), TODAY)).toBe(true);
    expect(isLate(request("ORDERED", { order: { ...order, expectedOn: TODAY } }), TODAY)).toBe(false);
    expect(isLate(request("ORDERED", { order: { ...order, expectedOn: null } }), TODAY)).toBe(false);
  });

  it("is not one that has arrived, nor anything while the day is not known", () => {
    expect(isLate(request("RECEIVED", { order }), TODAY)).toBe(false);
    expect(isLate(request("ORDERED", { order }), "")).toBe(false);
    expect(isLate(request("ORDERED"), TODAY)).toBe(false);
  });
});

describe("adding up", () => {
  it("works a line out in cents", () => {
    expect(lineTotal(3, 0.1)).toBe(0.3);
    expect(lineTotal(3, 18500)).toBe(55500);
    expect(lineTotal(7, 1299.99)).toBe(9099.93);
  });

  it("has no total for a line that is not numbers yet", () => {
    expect(lineTotal(null, 100)).toBeNull();
    expect(lineTotal(2, null)).toBeNull();
    expect(lineTotal(Number.NaN, 100)).toBeNull();
    expect(lineTotal(2, Number.NaN)).toBeNull();
  });

  it("adds the lines that can be worked out and passes over the rest", () => {
    expect(
      itemsTotal([
        { quantity: 3, unitPrice: 0.1 },
        { quantity: 1, unitPrice: 0.2 },
        { quantity: null, unitPrice: 500 },
        { quantity: 2, unitPrice: Number.NaN },
      ]),
    ).toBe(0.5);
    expect(itemsTotal([])).toBe(0);
  });
});
