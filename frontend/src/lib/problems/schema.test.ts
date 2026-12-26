import { describe, expect, it } from "vitest";

import type { Problem, ProblemAction } from "@/lib/api/types";
import { en } from "@/lib/messages/en";

import {
  actionFormValues,
  actionSchema,
  problemDetails,
  problemFormValues,
  problemSchema,
  type ProblemValues,
} from "./schema";

const TODAY = "2026-12-20";

const filled: ProblemValues = {
  title: "Core switch at Polonnaruwa keeps failing",
  description: "",
  category: "HARDWARE",
  assetId: "",
  rootCause: "",
  workaround: "",
  knownIssue: false,
};

type Parser = { safeParse: (values: unknown) => { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } } };

function problems(values: unknown, using: Parser): Record<string, string> {
  const result = using.safeParse(values);
  if (result.success || !result.error) {
    return {};
  }
  return Object.fromEntries(result.error.issues.map((issue) => [String(issue.path[0]), issue.message]));
}

const existing: Problem = {
  id: "p1",
  problemNumber: "PRB-2026-0002",
  status: "IDENTIFIED",
  category: "HARDWARE",
  title: "Core switch at Polonnaruwa keeps failing",
  description: "The network at the centre has gone down three times since October.",
  rootCause: "The power supply overheats.",
  workaround: "Switch the rack off for ten minutes.",
  knownIssue: true,
  asset: { id: "a1", assetNumber: "AST-0042", description: "Cisco Catalyst 2960 switch" },
  assignedTo: null,
  recordedBy: null,
  resolution: null,
  withdrawnReason: null,
  incidentCount: 3,
  caseCount: 1,
  openActionCount: 2,
  nextStatuses: ["INVESTIGATING", "RESOLVED"],
  version: 4,
  createdAt: "2026-12-01T08:00:00Z",
  updatedAt: "2026-12-10T08:00:00Z",
};

describe("writing a problem down", () => {
  const schema = problemSchema(en, false);

  it("accepts what keeps happening and what kind it is", () => {
    expect(problems(filled, schema)).toEqual({});
  });

  it("asks for what is missing in plain words", () => {
    const found = problems({ ...filled, title: "", category: "" }, schema);
    expect(found.title).toBe(en.problems.form.titleRequired);
    expect(found.category).toBe(en.problems.form.categoryRequired);
  });

  it("wants a known issue to say what to do meanwhile", () => {
    expect(problems({ ...filled, knownIssue: true }, schema).workaround).toBe(en.problems.form.workaroundRequired);
    expect(problems({ ...filled, knownIssue: true, workaround: "Restart it." }, schema)).toEqual({});
  });

  it("does not ask for a cause before it is known, and insists on one afterwards", () => {
    expect(problems(filled, schema)).toEqual({});
    const withCause = problemSchema(en, true);
    expect(problems(filled, withCause).rootCause).toBe(en.problems.form.rootCauseRequired);
    expect(problems({ ...filled, rootCause: "It overheats." }, withCause)).toEqual({});
  });

  it("keeps to the backend's limits", () => {
    expect(problems({ ...filled, title: "x".repeat(201) }, schema).title).toContain("200");
    expect(problems({ ...filled, workaround: "x".repeat(4001) }, schema).workaround).toContain("4000");
  });

  it("starts empty, or from where trouble repeats", () => {
    expect(problemFormValues(null)).toEqual({ ...filled, title: "", category: "" });
    const start = {
      title: "HP LaserJet keeps having trouble",
      category: "HARDWARE" as const,
      asset: { id: "a9", assetNumber: "AST-0017", description: "HP LaserJet" },
      incidentIds: [],
      caseIds: ["c1"],
    };
    const values = problemFormValues(null, start);
    expect(values.title).toBe("HP LaserJet keeps having trouble");
    expect(values.category).toBe("HARDWARE");
    expect(values.assetId).toBe("a9");
  });

  it("starts a correction from what the problem says", () => {
    expect(problemFormValues(existing)).toEqual({
      title: existing.title,
      description: existing.description,
      category: "HARDWARE",
      assetId: "a1",
      rootCause: "The power supply overheats.",
      workaround: "Switch the rack off for ten minutes.",
      knownIssue: true,
    });
  });
});

describe("what is sent for a problem", () => {
  it("uses the few words as the description when nothing more was written", () => {
    const sent = problemDetails({ ...filled, title: "  Padded  " }, null);
    expect(sent.title).toBe("Padded");
    expect(sent.description).toBe("Padded");
    expect(sent.assetId).toBeNull();
    expect(sent.workaround).toBeNull();
  });

  it("claims no cause for a new problem, or one whose cause is not known yet", () => {
    expect(problemDetails({ ...filled, rootCause: "A guess" }, null)).not.toHaveProperty("rootCause");
    expect(problemDetails({ ...filled, rootCause: "A guess" }, { status: "INVESTIGATING" })).not.toHaveProperty("rootCause");
  });

  it("always says the cause once it is known", () => {
    expect(problemDetails({ ...filled, rootCause: " It overheats. " }, { status: "IDENTIFIED" }).rootCause).toBe(
      "It overheats.",
    );
    expect(problemDetails({ ...filled, rootCause: "It overheats." }, { status: "RESOLVED" }).rootCause).toBe(
      "It overheats.",
    );
  });
});

describe("a corrective action", () => {
  const schema = actionSchema(en, TODAY, null);
  const ok = { description: "Fit a fan in the rack.", assignedTo: "m1", dueOn: "2027-01-15" };

  it("says what, who and by when", () => {
    expect(problems(ok, schema)).toEqual({});
    const found = problems({ description: "", assignedTo: "", dueOn: "" }, schema);
    expect(found.description).toBe(en.problems.actions.form.descriptionRequired);
    expect(found.assignedTo).toBe(en.problems.actions.form.assignedToRequired);
    expect(found.dueOn).toBe(en.problems.actions.form.dueOnRequired);
  });

  it("cannot be due on a day that has passed, but today is fine", () => {
    expect(problems({ ...ok, dueOn: "2026-12-19" }, schema).dueOn).toBe(en.problems.actions.form.dueOnPast);
    expect(problems({ ...ok, dueOn: TODAY }, schema)).toEqual({});
  });

  it("lets a late action keep its day while it is reworded", () => {
    const late = actionSchema(en, TODAY, "2026-12-01");
    expect(problems({ ...ok, dueOn: "2026-12-01" }, late)).toEqual({});
    // Moving it to another day that has passed is still a slip.
    expect(problems({ ...ok, dueOn: "2026-12-05" }, late).dueOn).toBe(en.problems.actions.form.dueOnPast);
  });

  it("starts empty, or from the action being changed", () => {
    expect(actionFormValues(null)).toEqual({ description: "", assignedTo: "", dueOn: "" });
    const action = {
      description: "Fit a fan in the rack.",
      assignedTo: { membershipId: "m7", displayName: "Sunil Fernando" },
      dueOn: "2027-01-15",
    } as ProblemAction;
    expect(actionFormValues(action)).toEqual({
      description: "Fit a fan in the rack.",
      assignedTo: "m7",
      dueOn: "2027-01-15",
    });
  });
});
