import { describe, expect, it } from "vitest";

import type { ProblemStatus } from "@/lib/api/types";
import { en } from "@/lib/messages/en";

import {
  actionTone,
  canAskAction,
  causeKnown,
  isFinal,
  problemMoves,
  problemProgress,
  problemStatusTone,
  problemViewQuery,
  resolveBlocked,
  sortActions,
  startFromAsset,
  startFromPlace,
} from "./rules";

/** What the backend says each stage can move to. */
const NEXT: Record<ProblemStatus, ProblemStatus[]> = {
  OPEN: ["INVESTIGATING", "IDENTIFIED"],
  INVESTIGATING: ["IDENTIFIED"],
  IDENTIFIED: ["INVESTIGATING", "RESOLVED"],
  RESOLVED: ["IDENTIFIED", "CLOSED"],
  CLOSED: [],
  WITHDRAWN: [],
};

function steps(status: ProblemStatus) {
  const moves = problemMoves({ status, nextStatuses: NEXT[status] });
  return { main: moves.main.map((move) => move.step), more: moves.more.map((move) => move.step) };
}

describe("the views of the list", () => {
  it("ask the backend for the right problems", () => {
    expect(problemViewQuery("current")).toEqual({ open: true });
    // A known issue is only worth recognising while it is being worked on.
    expect(problemViewQuery("known")).toEqual({ open: true, knownIssue: true });
    expect(problemViewQuery("over")).toEqual({ open: false });
    expect(problemViewQuery("all")).toEqual({});
  });
});

describe("where a problem stands", () => {
  it("knows its cause from “cause known” on", () => {
    expect(causeKnown("OPEN")).toBe(false);
    expect(causeKnown("INVESTIGATING")).toBe(false);
    expect(causeKnown("IDENTIFIED")).toBe(true);
    expect(causeKnown("RESOLVED")).toBe(true);
    expect(causeKnown("WITHDRAWN")).toBe(false);
  });

  it("can be worked on until it is closed or withdrawn", () => {
    expect(isFinal("RESOLVED")).toBe(false);
    expect(isFinal("CLOSED")).toBe(true);
    expect(isFinal("WITHDRAWN")).toBe(true);
  });

  it("takes new actions only while it is being worked on", () => {
    expect(canAskAction({ status: "OPEN" })).toBe(true);
    expect(canAskAction({ status: "IDENTIFIED" })).toBe(true);
    expect(canAskAction({ status: "RESOLVED" })).toBe(false);
    expect(canAskAction({ status: "CLOSED" })).toBe(false);
  });

  it("gets a colour that says how far it is", () => {
    expect(problemStatusTone("OPEN")).toBe("warning");
    expect(problemStatusTone("IDENTIFIED")).toBe("info");
    expect(problemStatusTone("RESOLVED")).toBe("success");
    expect(problemStatusTone("WITHDRAWN")).toBe("neutral");
  });
});

describe("how far a problem is", () => {
  it("marks what is behind it, where it is, and what is to come", () => {
    expect(problemProgress("IDENTIFIED")?.map((step) => step.state)).toEqual([
      "done",
      "done",
      "current",
      "upcoming",
      "upcoming",
    ]);
    expect(problemProgress("OPEN")?.[0]).toEqual({ key: "OPEN", state: "current" });
    expect(problemProgress("CLOSED")?.at(-1)).toEqual({ key: "CLOSED", state: "current" });
  });

  it("is on no way at all once withdrawn", () => {
    expect(problemProgress("WITHDRAWN")).toBeNull();
  });
});

describe("what can be done next", () => {
  it("offers going on as buttons and going back in the menu", () => {
    expect(steps("OPEN")).toEqual({ main: ["investigate", "identify"], more: [] });
    expect(steps("INVESTIGATING")).toEqual({ main: ["identify"], more: [] });
    expect(steps("IDENTIFIED")).toEqual({ main: ["resolve"], more: ["notCause"] });
    expect(steps("RESOLVED")).toEqual({ main: ["close"], more: ["cameBack"] });
    expect(steps("CLOSED")).toEqual({ main: [], more: [] });
  });

  it("names going back for what it means", () => {
    expect(problemMoves({ status: "IDENTIFIED", nextStatuses: NEXT.IDENTIFIED }).more).toEqual([
      { step: "notCause", status: "INVESTIGATING" },
    ]);
    expect(problemMoves({ status: "RESOLVED", nextStatuses: NEXT.RESOLVED }).more).toEqual([
      { step: "cameBack", status: "IDENTIFIED" },
    ]);
  });

  it("offers only what the backend allows", () => {
    expect(problemMoves({ status: "OPEN", nextStatuses: [] })).toEqual({ main: [], more: [] });
  });

  it("holds “it is resolved” back while something is still to do", () => {
    const words = en.problems.resolveBlocked;
    expect(resolveBlocked({ openActionCount: 0 }, words)).toBeNull();
    expect(resolveBlocked({ openActionCount: 1 }, words)).toContain("1 action is still to do");
    expect(resolveBlocked({ openActionCount: 3 }, words)).toContain("3 actions are still to do");
  });
});

describe("corrective actions", () => {
  it("are coloured by how they stand", () => {
    expect(actionTone({ status: "OPEN", overdue: false })).toBe("info");
    expect(actionTone({ status: "OPEN", overdue: true })).toBe("danger");
    expect(actionTone({ status: "DONE", overdue: false })).toBe("success");
    expect(actionTone({ status: "DROPPED", overdue: false })).toBe("neutral");
  });

  it("are listed with what is still to do first, the soonest due leading", () => {
    const sorted = sortActions([
      { id: "done-old", status: "DONE" as const, dueOn: "2026-11-01", closedAt: "2026-11-02T08:00:00Z" },
      { id: "later", status: "OPEN" as const, dueOn: "2027-02-01", closedAt: null },
      { id: "late", status: "OPEN" as const, dueOn: "2026-12-01", closedAt: null },
      { id: "dropped-new", status: "DROPPED" as const, dueOn: "2026-12-10", closedAt: "2026-12-12T08:00:00Z" },
    ]);
    expect(sorted.map((action) => action.id)).toEqual(["late", "later", "dropped-new", "done-old"]);
  });
});

describe("a problem written down from where trouble repeats", () => {
  it("starts from the equipment and its cases", () => {
    const start = startFromAsset(
      {
        asset: { id: "a1", assetNumber: "AST-0017", description: "HP LaserJet Pro M404dn" },
        cases: [{ id: "c1" }, { id: "c2" }, { id: "c3" }],
      },
      en.problems.repeats,
    );
    expect(start).toEqual({
      title: "HP LaserJet Pro M404dn keeps having trouble",
      category: "HARDWARE",
      asset: { id: "a1", assetNumber: "AST-0017", description: "HP LaserJet Pro M404dn" },
      incidentIds: [],
      caseIds: ["c1", "c2", "c3"],
    });
  });

  it("falls back on the asset number when the register has no description", () => {
    const start = startFromAsset(
      { asset: { id: "a1", assetNumber: "AST-0017", description: null }, cases: [] },
      en.problems.repeats,
    );
    expect(start.title).toBe("AST-0017 keeps having trouble");
  });

  it("starts from the place and its incidents", () => {
    const start = startFromPlace(
      {
        category: "NETWORK",
        location: { id: "l1", code: "POL", name: "Polonnaruwa Rehabilitation Centre" },
        incidents: [{ id: "i1" }, { id: "i2" }, { id: "i3" }],
      },
      en.problems.repeats,
      en.incidentCategories,
    );
    expect(start.title).toBe("Network trouble keeps coming back at Polonnaruwa Rehabilitation Centre");
    expect(start.category).toBe("NETWORK");
    expect(start.asset).toBeNull();
    expect(start.incidentIds).toEqual(["i1", "i2", "i3"]);
    expect(start.caseIds).toEqual([]);
  });
});
