import { describe, expect, it } from "vitest";

import type { Case, CaseStatus, CaseTimelineEntry } from "@/lib/api/types";
import { en } from "@/lib/messages/en";

import {
  canAssign,
  canCorrect,
  canDecideApproval,
  caseReader,
  CASE_STATUSES,
  describeEntry,
  isFinished,
  movesFor,
  moveText,
  priorityTone,
  progressOf,
  sortParam,
  stagesReached,
  statusTone,
  viewQuery,
  viewsFor,
  type CaseReader,
} from "./rules";

const ME = "member-me";
const staff: CaseReader = { membershipId: ME, canManage: false, canApprove: false, seesOthers: false };
const manager: CaseReader = { membershipId: ME, canManage: false, canApprove: true, seesOthers: true };
const officer: CaseReader = { membershipId: ME, canManage: true, canApprove: false, seesOthers: true };
const administrator: CaseReader = { membershipId: ME, canManage: true, canApprove: true, seesOthers: true };

function aCase(changes: Partial<Case> = {}): Case {
  return {
    id: "case-1",
    caseNumber: "IT-2026-0001",
    type: "SERVICE_REQUEST",
    category: "SOFTWARE",
    priority: "NORMAL",
    status: "REPORTED",
    nextStatuses: ["IN_PROGRESS", "CANCELLED"],
    title: "Cannot open the payroll program",
    description: "It closes straight after the splash screen.",
    equipmentDescription: null,
    equipmentIdentifier: null,
    asset: null,
    reportedBy: { membershipId: "member-other", displayName: "Nimal Silva" },
    assignedTo: null,
    department: null,
    location: null,
    nextAction: null,
    resolution: null,
    closedAt: null,
    version: 0,
    createdAt: "2026-12-01T03:00:00Z",
    updatedAt: "2026-12-01T03:00:00Z",
    ...changes,
  };
}

function entry(changes: Partial<CaseTimelineEntry>): CaseTimelineEntry {
  return {
    id: "entry-1",
    type: "STATUS_CHANGED",
    actor: { membershipId: "member-ishara", displayName: "Ishara Fernando" },
    occurredAt: "2026-12-01T04:00:00Z",
    fromStatus: null,
    toStatus: null,
    fromAssignee: null,
    toAssignee: null,
    note: null,
    ...changes,
  };
}

describe("who is offered which views", () => {
  it("reads what a person may do from their permissions", () => {
    const can = (granted: string[]) => (permission: string) => granted.includes(permission);
    expect(caseReader(ME, can(["institution.case.report"]))).toEqual(staff);
    expect(
      caseReader(ME, can(["institution.case.report", "institution.case.view-department", "institution.case.approve"])),
    ).toEqual(manager);
    expect(caseReader(ME, can(["institution.case.view-all", "institution.case.manage"]))).toEqual(officer);
  });

  it("keeps it short for someone who only ever sees their own cases", () => {
    expect(viewsFor(staff)).toEqual(["open", "all"]);
  });

  it("offers a department manager what waits for their decision", () => {
    expect(viewsFor(manager)).toEqual(["open", "approval", "mine", "all"]);
    expect(viewsFor({ ...manager, canApprove: false })).toEqual(["open", "mine", "all"]);
  });

  it("offers IT staff the views about who has a case", () => {
    expect(viewsFor(officer)).toEqual(["open", "assigned", "unassigned", "approval", "mine", "all"]);
  });

  it("asks the backend for unfinished work in every view but All", () => {
    expect(viewQuery("open", ME)).toEqual({ open: true });
    expect(viewQuery("assigned", ME)).toEqual({ open: true, assignedTo: ME });
    expect(viewQuery("unassigned", ME)).toEqual({ open: true, unassigned: true });
    expect(viewQuery("mine", ME)).toEqual({ open: true, mine: true });
    expect(viewQuery("approval", ME)).toEqual({ status: "AWAITING_APPROVAL" });
    expect(viewQuery("all", ME)).toEqual({});
  });

  it("sorts by what the backend can sort by", () => {
    expect(sortParam("newest")).toBe("createdAt,desc");
    expect(sortParam("oldest")).toBe("createdAt,asc");
    expect(sortParam("updated")).toBe("updatedAt,desc");
  });
});

describe("colours and words", () => {
  it("has a word for every stage, kind, category and priority", () => {
    for (const status of CASE_STATUSES) {
      expect(en.caseStatus[status], status).toBeTruthy();
    }
    expect(Object.keys(en.caseStatus)).toHaveLength(CASE_STATUSES.length);
  });

  it("marks waiting in amber and finished in grey", () => {
    expect(statusTone("WAITING")).toBe("warning");
    expect(statusTone("AWAITING_APPROVAL")).toBe("warning");
    expect(statusTone("RESOLVED")).toBe("success");
    expect(statusTone("CLOSED")).toBe("neutral");
    expect(statusTone("REPORTED")).toBe("info");
    expect(isFinished("CLOSED")).toBe(true);
    expect(isFinished("CANCELLED")).toBe(true);
    expect(isFinished("RESOLVED")).toBe(false);
  });

  it("does not mark a normal priority at all", () => {
    expect(priorityTone("NORMAL")).toBeNull();
    expect(priorityTone("URGENT")).toBe("danger");
    expect(priorityTone("HIGH")).toBe("warning");
    expect(priorityTone("LOW")).toBe("neutral");
  });
});

describe("how far a case is", () => {
  const states = (steps: ReturnType<typeof progressOf>) => steps?.map((step) => `${step.key}:${step.state}`);

  it("shows a request for help in four steps", () => {
    expect(states(progressOf(aCase(), null))).toEqual([
      "reported:current",
      "inProgress:upcoming",
      "resolved:upcoming",
      "closed:upcoming",
    ]);
    expect(states(progressOf(aCase({ status: "WAITING", nextStatuses: ["IN_PROGRESS"] }), null))).toEqual([
      "reported:done",
      "inProgress:current",
      "resolved:upcoming",
      "closed:upcoming",
    ]);
  });

  it("shows a closed case as done all the way", () => {
    expect(states(progressOf(aCase({ status: "CLOSED", nextStatuses: [] }), null))).toEqual([
      "reported:done",
      "inProgress:done",
      "resolved:done",
      "closed:done",
    ]);
  });

  it("has no line for a cancelled case", () => {
    expect(progressOf(aCase({ status: "CANCELLED", nextStatuses: [] }), null)).toBeNull();
  });

  it("follows equipment that was sent away through every step", () => {
    const repairing = aCase({ type: "EQUIPMENT_REPAIR", status: "REPAIRING", nextStatuses: ["RETURNED"] });
    expect(states(progressOf(repairing, null))).toEqual([
      "reported:done",
      "sending:done",
      "inspection:done",
      "repair:current",
      "returned:upcoming",
      "closed:upcoming",
    ]);
  });

  it("marks the travelling steps as not needed for a repair done on the spot", () => {
    const onSite = aCase({
      type: "EQUIPMENT_REPAIR",
      status: "UNDER_INSPECTION",
      nextStatuses: ["AWAITING_APPROVAL", "REPAIRING", "CLOSED"],
    });
    expect(states(progressOf(onSite, null))).toEqual([
      "reported:done",
      "sending:skipped",
      "inspection:current",
      "repair:upcoming",
      "returned:skipped",
      "closed:upcoming",
    ]);
  });

  it("groups the stages of sending equipment away into one step", () => {
    for (const status of ["LETTER_PREPARED", "AWAITING_TRANSFER", "DISPATCHED", "RECEIVED"] as CaseStatus[]) {
      const steps = progressOf(aCase({ type: "EQUIPMENT_REPAIR", status, nextStatuses: [] }), null);
      expect(steps?.find((step) => step.state === "current")?.key, status).toBe("sending");
    }
  });

  it("uses the history, once it is complete, to say which steps a closed repair skipped", () => {
    const closed = aCase({ type: "EQUIPMENT_REPAIR", status: "CLOSED", nextStatuses: [] });
    // Without the history nothing is known, so nothing is claimed to have been skipped.
    expect(states(progressOf(closed, null))?.filter((state) => state.endsWith("skipped"))).toEqual([]);

    const history = [
      entry({ type: "REPORTED", toStatus: "REPORTED" }),
      entry({ fromStatus: "REPORTED", toStatus: "UNDER_INSPECTION" }),
      entry({ fromStatus: "UNDER_INSPECTION", toStatus: "CLOSED" }),
    ];
    expect(states(progressOf(closed, stagesReached(history, true)))).toEqual([
      "reported:done",
      "sending:skipped",
      "inspection:done",
      "repair:skipped",
      "returned:skipped",
      "closed:done",
    ]);
  });

  it("does not trust a history that is only partly loaded", () => {
    expect(stagesReached([entry({ toStatus: "REPORTED" })], false)).toBeNull();
    expect(stagesReached([entry({ toStatus: "REPORTED" }), entry({ type: "COMMENT" })], true)).toEqual(
      new Set(["REPORTED"]),
    );
  });
});

describe("what can be done to a case", () => {
  it("offers IT staff the usual next step first and cancelling last", () => {
    const moves = movesFor(aCase({ nextStatuses: ["CANCELLED", "IN_PROGRESS"] }), officer);
    expect(moves.map((move) => move.status)).toEqual(["IN_PROGRESS", "CANCELLED"]);
    expect(moves[0]).toMatchObject({ words: "none", destructive: false, withdraw: false });
    expect(moves[1]).toMatchObject({ words: "reason", destructive: true, withdraw: false });
  });

  it("asks what was done to resolve, and to close unless that was already said", () => {
    const working = aCase({ status: "IN_PROGRESS", nextStatuses: ["CANCELLED", "RESOLVED", "WAITING"] });
    expect(movesFor(working, officer).map((move) => `${move.status}:${move.words}`)).toEqual([
      "RESOLVED:resolution",
      "WAITING:note",
      "CANCELLED:reason",
    ]);
    const resolved = aCase({ status: "RESOLVED", nextStatuses: ["CLOSED", "IN_PROGRESS"], resolution: "Reinstalled it." });
    expect(movesFor(resolved, officer).map((move) => `${move.status}:${move.words}`)).toEqual([
      "CLOSED:note",
      "IN_PROGRESS:note",
    ]);
    const onSite = aCase({ type: "EQUIPMENT_REPAIR", status: "REPAIRING", nextStatuses: ["CLOSED"] });
    expect(movesFor(onSite, officer).map((move) => `${move.status}:${move.words}`)).toEqual(["CLOSED:resolution"]);
  });

  it("asks before every step of a repair, because a repair never moves backwards", () => {
    const repair = aCase({
      type: "EQUIPMENT_REPAIR",
      nextStatuses: ["CANCELLED", "LETTER_PREPARED", "UNDER_INSPECTION"],
    });
    expect(movesFor(repair, officer).map((move) => `${move.status}:${move.words}`)).toEqual([
      "UNDER_INSPECTION:note",
      "LETTER_PREPARED:note",
      "CANCELLED:reason",
    ]);
  });

  it("offers nothing to move while a case waits for approval", () => {
    const waiting = aCase({
      type: "EQUIPMENT_REPAIR",
      status: "AWAITING_APPROVAL",
      nextStatuses: ["REPAIRING", "CLOSED"],
    });
    expect(movesFor(waiting, officer)).toEqual([]);
    expect(movesFor(waiting, administrator)).toEqual([]);
    expect(canDecideApproval(waiting, administrator)).toBe(true);
    expect(canDecideApproval(waiting, manager)).toBe(true);
    expect(canDecideApproval(waiting, officer)).toBe(false);
    expect(canDecideApproval(aCase(), administrator)).toBe(false);
  });

  it("lets the reporter take back their own case only while nobody has started on it", () => {
    const own = aCase({ reportedBy: { membershipId: ME, displayName: "Me" } });
    expect(movesFor(own, staff)).toEqual([{ status: "CANCELLED", words: "reason", withdraw: true, destructive: true }]);
    expect(movesFor(aCase(), staff)).toEqual([]);
    const started = { ...own, status: "IN_PROGRESS" as CaseStatus, nextStatuses: ["RESOLVED", "CANCELLED"] as CaseStatus[] };
    expect(movesFor(started, staff)).toEqual([]);
    expect(movesFor(own, manager)).toHaveLength(1);
  });

  it("puts a stage it does not know after the ones it does", () => {
    const moves = movesFor(aCase({ nextStatuses: ["RETURNED", "CANCELLED", "IN_PROGRESS"] }), officer);
    expect(moves.map((move) => move.status)).toEqual(["IN_PROGRESS", "RETURNED", "CANCELLED"]);
  });

  it("lets IT staff correct a case until it is finished, and its reporter until IT has started", () => {
    const own = aCase({ reportedBy: { membershipId: ME, displayName: "Me" } });
    expect(canCorrect(own, staff)).toBe(true);
    expect(canCorrect({ ...own, status: "IN_PROGRESS" }, staff)).toBe(false);
    expect(canCorrect(aCase(), staff)).toBe(false);
    expect(canCorrect(aCase({ status: "REPAIRING" }), officer)).toBe(true);
    expect(canCorrect(aCase({ status: "CLOSED" }), officer)).toBe(false);
    expect(canCorrect(aCase({ status: "CANCELLED" }), administrator)).toBe(false);
  });

  it("lets only IT staff hand out a case, and only while it is open", () => {
    expect(canAssign(aCase(), officer)).toBe(true);
    expect(canAssign(aCase({ status: "CLOSED" }), officer)).toBe(false);
    expect(canAssign(aCase(), manager)).toBe(false);
  });

  it("words a step for exactly this move when there is such wording", () => {
    const labels = en.cases.move.label;
    expect(moveText(labels, "REPORTED", "IN_PROGRESS")).toBe("Start work");
    expect(moveText(labels, "WAITING", "IN_PROGRESS")).toBe("Resume work");
    expect(moveText(labels, "RESOLVED", "IN_PROGRESS")).toBe("Take up again");
    expect(moveText(labels, "REPORTED", "UNDER_INSPECTION")).toBe("Inspect it here");
    expect(moveText(labels, "RECEIVED", "UNDER_INSPECTION")).toBe("Start inspection");
    expect(moveText({}, "REPORTED", "CLOSED")).toBeUndefined();
  });

  it("has a label for every move, and a question for every move that asks one", () => {
    for (const status of CASE_STATUSES.filter((candidate) => candidate !== "REPORTED")) {
      expect(en.cases.move.label[status], status).toBeTruthy();
    }
    for (const status of CASE_STATUSES.filter((candidate) => !["REPORTED", "IN_PROGRESS"].includes(candidate))) {
      expect(en.cases.move.title[status], status).toBeTruthy();
      expect(en.cases.move.body[status], status).toBeTruthy();
    }
    expect(en.cases.move.title["RESOLVED>IN_PROGRESS"]).toBeTruthy();
  });
});

describe("the history in sentences", () => {
  const line = (changes: Partial<CaseTimelineEntry>) => describeEntry(entry(changes), en);

  it("says who reported and who corrected", () => {
    expect(line({ type: "REPORTED", toStatus: "REPORTED" }).sentence).toBe("Ishara Fernando reported this case");
    expect(line({ type: "DETAILS_CHANGED" }).sentence).toBe("Ishara Fernando corrected the details");
  });

  it("names the stages of a move in plain words, and keeps what was written", () => {
    expect(line({ fromStatus: "IN_PROGRESS", toStatus: "RESOLVED", note: " Replaced the cable. " })).toEqual({
      kind: "event",
      sentence: "Ishara Fernando moved this from \u201cIn progress\u201d to \u201cResolved\u201d",
      note: "Replaced the cable.",
    });
  });

  it("tells taking a case from being given one, passing it on, and losing it", () => {
    const ishara = { membershipId: "member-ishara", displayName: "Ishara Fernando" };
    const anura = { membershipId: "member-anura", displayName: "Anura Perera" };
    expect(line({ type: "ASSIGNED", toAssignee: ishara }).sentence).toBe("Ishara Fernando took this case");
    expect(line({ type: "ASSIGNED", toAssignee: anura }).sentence).toBe("Ishara Fernando gave this case to Anura Perera");
    expect(line({ type: "ASSIGNED", fromAssignee: ishara, toAssignee: anura }).sentence).toBe(
      "Ishara Fernando passed this case from Ishara Fernando to Anura Perera",
    );
    expect(line({ type: "ASSIGNED", fromAssignee: anura }).sentence).toBe(
      "Ishara Fernando took this case away from Anura Perera. Nobody has it now",
    );
  });

  it("tells setting the next step from clearing it", () => {
    expect(line({ type: "NEXT_ACTION_CHANGED", note: "Order a new toner" })).toMatchObject({
      sentence: "Ishara Fernando said what happens next",
      note: "Order a new toner",
    });
    expect(line({ type: "NEXT_ACTION_CHANGED", note: null }).sentence).toBe("Ishara Fernando cleared the next step");
  });

  it("shows a comment as what the person wrote", () => {
    expect(line({ type: "COMMENT", note: "Still broken this morning." })).toEqual({
      kind: "comment",
      sentence: "Ishara Fernando wrote",
      note: "Still broken this morning.",
    });
  });

  it("has words for what other parts of the system write into a case", () => {
    expect(line({ type: "LETTER_LINKED", note: "OUT-2026-0004" })).toMatchObject({
      sentence: "Ishara Fernando linked a letter",
      note: "OUT-2026-0004",
    });
    expect(line({ type: "TRANSFER_DISPATCHED" }).sentence).toBe("Ishara Fernando recorded that the equipment left");
  });

  it("still says something sensible about a kind of entry it has never heard of", () => {
    expect(line({ type: "SOMETHING_NEW" }).sentence).toBe("Ishara Fernando updated this case");
  });

  it("does not leave a gap where a former member did something", () => {
    expect(line({ type: "REPORTED", actor: null }).sentence).toBe("A former member reported this case");
  });
});
