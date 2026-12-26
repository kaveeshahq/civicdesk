import { describe, expect, it } from "vitest";

import type { ActivityEntry } from "@/lib/api/types";
import { en } from "@/lib/messages/en";

import { describeActivity, numberIn, type TimelineWords } from "./timeline";

const incidentWords: TimelineWords = {
  ...en.incidents.history,
  someone: en.timeline.someone,
  unknown: en.timeline.unknown,
};
const problemWords: TimelineWords = {
  ...en.problems.history,
  someone: en.timeline.someone,
  unknown: en.timeline.unknown,
};

function entry(over: Partial<ActivityEntry>): ActivityEntry {
  return {
    id: "e1",
    type: "RECORDED",
    actor: { membershipId: "m1", displayName: "Nimal Jayasuriya" },
    occurredAt: "2026-12-20T03:15:00Z",
    fromStatus: null,
    toStatus: null,
    note: null,
    ...over,
  };
}

describe("the timeline of an incident", () => {
  it("says who wrote it down", () => {
    expect(describeActivity(entry({ toStatus: "OPEN" }), incidentWords)).toEqual({
      kind: "event",
      sentence: "Nimal Jayasuriya wrote the incident down",
      note: null,
    });
  });

  it("names a move for what it means, not for the stage reached", () => {
    const move = (fromStatus: string, toStatus: string) =>
      describeActivity(entry({ type: "STATUS_CHANGED", fromStatus, toStatus }), incidentWords).sentence;
    expect(move("OPEN", "INVESTIGATING")).toBe("Nimal Jayasuriya started looking into it");
    expect(move("MITIGATED", "INVESTIGATING")).toBe("Nimal Jayasuriya recorded that it broke again");
    expect(move("RESOLVED", "INVESTIGATING")).toBe("Nimal Jayasuriya recorded that it broke again");
    expect(move("INVESTIGATING", "MITIGATED")).toBe("Nimal Jayasuriya recorded that it works again with a workaround");
    expect(move("MITIGATED", "RESOLVED")).toBe("Nimal Jayasuriya recorded that it is put right");
    expect(move("RESOLVED", "CLOSED")).toBe("Nimal Jayasuriya closed the incident");
  });

  it("keeps what was written along with a move", () => {
    const line = describeActivity(
      entry({ type: "STATUS_CHANGED", fromStatus: "OPEN", toStatus: "MITIGATED", note: "  Use the second line.  " }),
      incidentWords,
    );
    expect(line.note).toBe("Use the second line.");
  });

  it("shows an update as something a person wrote", () => {
    expect(describeActivity(entry({ type: "UPDATE", note: "The supplier is on the way." }), incidentWords)).toEqual({
      kind: "update",
      sentence: "Nimal Jayasuriya",
      note: "The supplier is on the way.",
    });
  });

  it("still says something for a kind it does not know, and for someone who has left", () => {
    expect(describeActivity(entry({ type: "SOMETHING_NEW", actor: null }), incidentWords).sentence).toBe(
      "Someone changed something",
    );
    expect(
      describeActivity(entry({ type: "STATUS_CHANGED", fromStatus: "OPEN", toStatus: "PAUSED" }), incidentWords).sentence,
    ).toBe("Nimal Jayasuriya changed something");
  });
});

describe("the timeline of a problem", () => {
  it("tells going back apart from going on", () => {
    const move = (fromStatus: string, toStatus: string) =>
      describeActivity(entry({ type: "STATUS_CHANGED", fromStatus, toStatus }), problemWords).sentence;
    expect(move("OPEN", "INVESTIGATING")).toBe("Nimal Jayasuriya started looking for the cause");
    expect(move("IDENTIFIED", "INVESTIGATING")).toBe("Nimal Jayasuriya recorded that this was not the cause");
    expect(move("INVESTIGATING", "IDENTIFIED")).toBe("Nimal Jayasuriya recorded the cause");
    expect(move("OPEN", "IDENTIFIED")).toBe("Nimal Jayasuriya recorded the cause");
    expect(move("RESOLVED", "IDENTIFIED")).toBe("Nimal Jayasuriya recorded that the trouble came back");
    expect(move("IDENTIFIED", "RESOLVED")).toBe("Nimal Jayasuriya recorded that it is resolved");
  });

  it("has a sentence for everything that happens to an action", () => {
    for (const type of ["ACTION_ADDED", "ACTION_CHANGED", "ACTION_DONE", "ACTION_DROPPED"]) {
      expect(describeActivity(entry({ type }), problemWords).sentence).not.toBe("Nimal Jayasuriya changed something");
    }
  });
});

describe("the number an entry names", () => {
  it("is found at the start of an entry about a case or an incident", () => {
    expect(numberIn("CASE_LINKED", "IT-2026-0042: No internet")).toEqual({ number: "IT-2026-0042", rest: ": No internet" });
    expect(numberIn("INCIDENT_UNLINKED", "INC-2026-0003: Network down")?.number).toBe("INC-2026-0003");
  });

  it("is found for a piece entered in the asset register", () => {
    expect(numberIn("ASSET_REGISTERED", "AST-0107: Power supply for the core switch (line 1)")).toEqual({
      number: "AST-0107",
      rest: ": Power supply for the core switch (line 1)",
    });
    expect(numberIn("ASSET_REGISTERED", "AST-12345: Laptop")?.number).toBe("AST-12345");
    // Only that kind of entry names an asset first.
    expect(numberIn("QUOTATION_ADDED", "AST-0107: Power supply")).toBeNull();
    expect(numberIn("ASSET_REGISTERED", "Entered AST-0107")).toBeNull();
  });

  it("is not looked for anywhere else", () => {
    // An update that quotes a number stays as it was written.
    expect(numberIn("UPDATE", "IT-2026-0042 is the same trouble")).toBeNull();
    expect(numberIn("ACTION_ADDED", "Fit a fan (Sunil, by 2027-01-15)")).toBeNull();
    expect(numberIn("CASE_LINKED", "See IT-2026-0042")).toBeNull();
    expect(numberIn("CASE_LINKED", null)).toBeNull();
  });
});
