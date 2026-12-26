import { describe, expect, it } from "vitest";

import type { Asset, AssetStoryEntry, HeldAsset } from "@/lib/api/types";
import { formatDay } from "@/lib/format";
import { en } from "@/lib/messages/en";

import {
  ASSET_SORTS,
  ASSET_VIEWS,
  assetActions,
  assetSortParam,
  assetStatusTone,
  assetViewQuery,
  awayTransfer,
  casesOf,
  conditionTone,
  holderSentence,
  inRegister,
  placeSentence,
  plainWords,
  statusBlocked,
  storyHref,
  storyStatus,
  warrantyStanding,
  whereaboutsOf,
  whereaboutsOfHeld,
  whereSentence,
} from "./rules";

const words = en.assets.where;
const TODAY = "2026-12-20";

function asset(over: Partial<Asset> = {}): Asset {
  return {
    id: "a1",
    assetNumber: "AST-2026-000001",
    status: "IN_STORE",
    category: "LAPTOP",
    description: "Dell Latitude 5440",
    inventoryNumber: null,
    serialNumber: null,
    condition: "GOOD",
    location: { id: "loc-1", code: "HO", name: "Head Office" },
    away: null,
    assignment: null,
    purchasedOn: null,
    supplier: null,
    purchaseCost: null,
    purchaseReference: null,
    warrantyUntil: null,
    warrantyState: "NOT_RECORDED",
    notes: null,
    registeredBy: null,
    withdrawnReason: null,
    disposal: null,
    version: 0,
    createdAt: "2026-12-01T08:00:00Z",
    updatedAt: "2026-12-01T08:00:00Z",
    ...over,
  };
}

const heldBy = (name: string | null, department: string | null): Asset["assignment"] => ({
  id: "as-1",
  holder: name ? { membershipId: "m1", name } : null,
  department: department ? { id: "d1", code: "ACC", name: department } : null,
  assignedOn: "2026-12-05",
  assignedBy: null,
  note: null,
  endedOn: null,
  endedBy: null,
});

const entry = (over: Partial<AssetStoryEntry>): AssetStoryEntry => ({
  kind: "CASE",
  date: "2026-12-10",
  id: "c1",
  reference: "CASE-2026-000001",
  summary: "Screen flickers",
  status: "NEW",
  ...over,
});

describe("what the institution still has", () => {
  it("counts everything but what was disposed of or withdrawn", () => {
    expect(inRegister("IN_USE")).toBe(true);
    expect(inRegister("IN_STORE")).toBe(true);
    expect(inRegister("UNDER_REPAIR")).toBe(true);
    expect(inRegister("DISPOSED")).toBe(false);
    expect(inRegister("WITHDRAWN")).toBe(false);
  });

  it("colours what needs attention", () => {
    expect(assetStatusTone("IN_USE")).toBe("success");
    expect(assetStatusTone("UNDER_REPAIR")).toBe("warning");
    expect(assetStatusTone("DISPOSED")).toBe("neutral");
    expect(conditionTone("GOOD")).toBe("success");
    expect(conditionTone("POOR")).toBe("warning");
    expect(conditionTone("NOT_WORKING")).toBe("danger");
  });
});

describe("the quick views of the register", () => {
  it("opens on what the institution has now", () => {
    expect(ASSET_VIEWS[0]).toBe("register");
    expect(assetViewQuery("register")).toEqual({ inRegister: true });
  });

  it("asks for one status, or for what nobody holds", () => {
    expect(assetViewQuery("inUse")).toEqual({ status: "IN_USE" });
    expect(assetViewQuery("inStore")).toEqual({ status: "IN_STORE" });
    expect(assetViewQuery("underRepair")).toEqual({ status: "UNDER_REPAIR" });
    expect(assetViewQuery("unassigned")).toEqual({ inRegister: true, assigned: false });
  });

  it("leaves nothing out under All", () => {
    expect(assetViewQuery("all")).toEqual({});
  });

  it("has words for every view and every order", () => {
    for (const view of ASSET_VIEWS) {
      expect(en.assets.view[view]).toBeTruthy();
      expect(en.assets.empty[view]).toBeTruthy();
    }
    for (const sort of ASSET_SORTS) {
      expect(en.assets.sorts[sort]).toBeTruthy();
    }
  });

  it("orders by what the backend can sort", () => {
    expect(assetSortParam("newest")).toBe("createdAt,desc");
    expect(assetSortParam("number")).toBe("assetNumber,asc");
    expect(assetSortParam("name")).toBe("description,asc");
    expect(assetSortParam("warranty")).toBe("warrantyUntil,asc");
  });
});

describe("what can be done with an asset", () => {
  it("offers nothing to someone who only reads the register", () => {
    expect(Object.values(assetActions(asset(), false)).some(Boolean)).toBe(false);
  });

  it("offers everything but taking back while nobody holds it", () => {
    const may = assetActions(asset(), true);
    expect(may.give).toBe(true);
    expect(may.takeBack).toBe(false);
    expect(may.move && may.status && may.condition && may.correct && may.work && may.dispose && may.withdraw).toBe(true);
  });

  it("offers taking back, and passing on, while somebody holds it", () => {
    const may = assetActions(asset({ status: "IN_USE", assignment: heldBy("Nimal Perera", null) }), true);
    expect(may.takeBack).toBe(true);
    expect(may.give).toBe(true);
  });

  it("offers nothing once the asset is gone", () => {
    expect(Object.values(assetActions(asset({ status: "DISPOSED" }), true)).some(Boolean)).toBe(false);
    expect(Object.values(assetActions(asset({ status: "WITHDRAWN" }), true)).some(Boolean)).toBe(false);
  });

  it("does not put an asset in store while somebody holds it", () => {
    const held = asset({ status: "IN_USE", assignment: heldBy("Nimal Perera", null) });
    expect(statusBlocked(held, "IN_STORE")).toBe(true);
    expect(statusBlocked(held, "UNDER_REPAIR")).toBe(false);
    expect(statusBlocked(asset(), "IN_STORE")).toBe(false);
  });
});

describe("where a warranty stands", () => {
  it("says nothing when none was recorded", () => {
    expect(warrantyStanding(null, TODAY)).toEqual({ standing: "none", daysLeft: null });
    expect(warrantyStanding("not a day", TODAY)).toEqual({ standing: "none", daysLeft: null });
  });

  it("holds while its end is more than thirty days away", () => {
    expect(warrantyStanding("2027-01-20", TODAY)).toEqual({ standing: "valid", daysLeft: 31 });
  });

  it("ends soon within thirty days, its last day included", () => {
    expect(warrantyStanding("2027-01-19", TODAY)).toEqual({ standing: "soon", daysLeft: 30 });
    expect(warrantyStanding(TODAY, TODAY)).toEqual({ standing: "soon", daysLeft: 0 });
  });

  it("has ended from the day after", () => {
    expect(warrantyStanding("2026-12-19", TODAY)).toEqual({ standing: "ended", daysLeft: -1 });
  });
});

describe("who has it, and where it is", () => {
  it("names the holder and their department", () => {
    expect(holderSentence({ holder: "Nimal Perera", department: "Accounts" }, words)).toBe(
      "Nimal Perera (Accounts) has it.",
    );
    expect(holderSentence({ holder: "Nimal Perera", department: null }, words)).toBe("Nimal Perera has it.");
  });

  it("names a department that has it as a whole", () => {
    expect(holderSentence({ holder: null, department: "Accounts" }, words)).toBe(
      fill(words.withDepartment, "Accounts"),
    );
  });

  it("says when nobody holds it", () => {
    expect(holderSentence({ holder: null, department: null }, words)).toBe("Nobody holds it.");
  });

  it("says where it is kept, and that it is in the store when it is", () => {
    const place = { id: "loc-1", code: "HO", name: "Head Office" };
    expect(placeSentence({ status: "IN_USE", location: place, away: null }, words)).toBe("It is kept at Head Office.");
    expect(placeSentence({ status: "IN_STORE", location: place, away: null }, words)).toBe(
      "It is in the store at Head Office.",
    );
    expect(placeSentence({ status: "IN_USE", location: null, away: null }, words)).toBe(words.placeUnknown);
  });

  it("says where it is travelling to, with the transfer", () => {
    const sentence = placeSentence(
      {
        status: "UNDER_REPAIR",
        location: { id: "loc-1", code: "HO", name: "Head Office" },
        away: { state: "IN_TRANSIT", place: "Kandy Office", reference: "TRF-2026-000004" },
      },
      words,
    );
    expect(sentence).toBe("It is on its way to Kandy Office with TRF-2026-000004.");
  });

  it("says when it is at an outside place", () => {
    const away = { state: "OUTSIDE" as const, place: "Abans Service Centre", reference: "TRF-2026-000004" };
    const withHome = placeSentence(
      { status: "UNDER_REPAIR", location: { id: "loc-1", code: "HO", name: "Head Office" }, away },
      words,
    );
    expect(withHome).toContain("Abans Service Centre");
    expect(withHome).toContain("Head Office");
    expect(placeSentence({ status: "UNDER_REPAIR", location: null, away }, words)).toContain("Abans Service Centre");
  });

  it("puts both in one answer", () => {
    const given = asset({ status: "IN_USE", assignment: heldBy("Nimal Perera", "Accounts") });
    expect(whereSentence(whereaboutsOf(given, en.disposalMethods), words, formatDay)).toBe(
      "Nimal Perera (Accounts) has it. It is kept at Head Office.",
    );
    expect(whereSentence(whereaboutsOf(asset(), en.disposalMethods), words, formatDay)).toBe(
      "Nobody holds it. It is in the store at Head Office.",
    );
  });

  it("says how and when a disposed asset left", () => {
    const gone = asset({
      status: "DISPOSED",
      disposal: { disposedOn: "2026-12-15", method: "CONDEMNED", reason: "Beyond repair", reference: null },
    });
    const sentence = whereSentence(whereaboutsOf(gone, en.disposalMethods), words, formatDay);
    expect(sentence).toContain("15 December 2026");
    expect(sentence).toContain(en.disposalMethods.CONDEMNED);
  });

  it("says that a withdrawn entry was a mistake", () => {
    expect(whereSentence(whereaboutsOf(asset({ status: "WITHDRAWN" }), en.disposalMethods), words, formatDay)).toBe(
      words.withdrawn,
    );
  });

  it("reads the same from what a holder is shown", () => {
    const held: HeldAsset = {
      id: "a1",
      assetNumber: "AST-2026-000001",
      status: "IN_USE",
      category: "LAPTOP",
      description: "Dell Latitude 5440",
      inventoryNumber: null,
      serialNumber: null,
      condition: "GOOD",
      location: { id: "loc-1", code: "HO", name: "Head Office" },
      away: null,
      holder: { membershipId: "m1", name: "Nimal Perera" },
      department: null,
      assignedOn: "2026-12-05",
    };
    expect(whereSentence(whereaboutsOfHeld(held), words, formatDay)).toBe(
      "Nimal Perera has it. It is kept at Head Office.",
    );
  });
});

describe("the story of an asset", () => {
  const labels = { caseStatus: en.caseStatus, transferStatus: en.transferStatus, holdsNow: en.assets.story.holdsNow };

  it("turns a stage it has no words for into plain words", () => {
    expect(plainWords("AWAITING_APPROVAL")).toBe("Awaiting approval");
    expect(plainWords("OPEN")).toBe("Open");
  });

  it("marks only the present holder", () => {
    expect(storyStatus({ kind: "ASSIGNMENT", status: "CURRENT" }, labels)).toBe(en.assets.story.holdsNow);
    expect(storyStatus({ kind: "ASSIGNMENT", status: "ENDED" }, labels)).toBeNull();
  });

  it("says the stage of a case or a transfer in the app's own words", () => {
    expect(storyStatus({ kind: "CASE", status: "IN_PROGRESS" }, labels)).toBe(en.caseStatus.IN_PROGRESS);
    expect(storyStatus({ kind: "TRANSFER", status: "DISPATCHED" }, labels)).toBe(en.transferStatus.DISPATCHED);
    expect(storyStatus({ kind: "TRANSFER", status: "SOMETHING_NEW" }, labels)).toBe("Something new");
    expect(storyStatus({ kind: "INCIDENT", status: "MONITORING" }, labels)).toBe("Monitoring");
  });

  it("says nothing for work, which has no stage", () => {
    expect(storyStatus({ kind: "MAINTENANCE", status: null }, labels)).toBeNull();
  });

  it("leads to a case or a transfer only for those who may open it", () => {
    const all = () => true;
    const none = () => false;
    expect(storyHref({ kind: "CASE", id: "c1" }, "abc", all)).toBe("/i/abc/cases/c1");
    expect(storyHref({ kind: "TRANSFER", id: "t1" }, "abc", all)).toBe("/i/abc/transfers/t1");
    expect(storyHref({ kind: "CASE", id: "c1" }, "abc", none)).toBeNull();
    expect(storyHref({ kind: "TRANSFER", id: "t1" }, "abc", none)).toBeNull();
    expect(storyHref({ kind: "CASE", id: "c1" }, "abc", (p) => p === "institution.transfer.view")).toBeNull();
  });

  it("leads nowhere for what has no page: holders, work, and what comes later", () => {
    const all = () => true;
    expect(storyHref({ kind: "ASSIGNMENT", id: "x" }, "abc", all)).toBeNull();
    expect(storyHref({ kind: "MAINTENANCE", id: "x" }, "abc", all)).toBeNull();
  });

  it("leads to the request something was bought on, for those who look after procurement", () => {
    const manages = (permission: string) => permission === "institution.procurement.manage";
    expect(storyHref({ kind: "PROCUREMENT", id: "r1" }, "abc", manages)).toBe("/i/abc/procurement/r1");
    // Someone who only writes requests sees their own and their department's: this one may be neither.
    expect(
      storyHref({ kind: "PROCUREMENT", id: "r1" }, "abc", (p) => p === "institution.procurement.request"),
    ).toBeNull();
    expect(storyHref({ kind: "PROCUREMENT", id: "r1" }, "abc", () => false)).toBeNull();
  });

  it("leads to incidents and problems for IT staff only", () => {
    const all = () => true;
    expect(storyHref({ kind: "INCIDENT", id: "i1" }, "abc", all)).toBe("/i/abc/incidents/i1");
    expect(storyHref({ kind: "PROBLEM", id: "p1" }, "abc", all)).toBe("/i/abc/problems/p1");
    // Whoever keeps the register sees the line, but has no page to open.
    const keeper = (permission: string) => permission === "institution.asset.view";
    expect(storyHref({ kind: "INCIDENT", id: "i1" }, "abc", keeper)).toBeNull();
    expect(storyHref({ kind: "PROBLEM", id: "p1" }, "abc", keeper)).toBeNull();
  });

  it("finds the transfer an asset is away with", () => {
    const story = [
      entry({ kind: "TRANSFER", id: "t1", reference: "TRF-2026-000001", status: "RECEIVED" }),
      entry({ kind: "TRANSFER", id: "t2", reference: "TRF-2026-000002", status: "DISPATCHED" }),
      entry({}),
    ];
    const away = { state: "IN_TRANSIT" as const, place: "Kandy Office", reference: "TRF-2026-000002" };
    expect(awayTransfer(away, story)?.id).toBe("t2");
    expect(awayTransfer(null, story)).toBeNull();
    expect(awayTransfer({ ...away, reference: "TRF-2026-000009" }, story)).toBeNull();
  });

  it("picks out the cases that name the asset", () => {
    const story = [entry({ id: "c1" }), entry({ kind: "TRANSFER", id: "t1" }), entry({ id: "c2" })];
    expect(casesOf(story).map((found) => found.id)).toEqual(["c1", "c2"]);
  });
});

function fill(template: string, department: string): string {
  return template.replace("{department}", department);
}
