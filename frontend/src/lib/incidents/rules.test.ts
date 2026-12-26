import { describe, expect, it } from "vitest";

import type { Incident, IncidentStatus } from "@/lib/api/types";
import { en } from "@/lib/messages/en";

import {
  canChange,
  canWithdraw,
  incidentMoves,
  incidentStatusTone,
  incidentViewOpen,
  isFinal,
  isGoingOn,
  moreAbout,
  placesOf,
  severityTone,
  standing,
  workaroundOf,
} from "./rules";

const words = { ...en.incidents.standing, duration: en.duration };
const STARTED = "2026-12-20T03:10:00Z";

/** What the backend says each stage can move to. */
const NEXT: Record<IncidentStatus, IncidentStatus[]> = {
  OPEN: ["INVESTIGATING", "MITIGATED", "RESOLVED"],
  INVESTIGATING: ["MITIGATED", "RESOLVED"],
  MITIGATED: ["INVESTIGATING", "RESOLVED"],
  RESOLVED: ["INVESTIGATING", "CLOSED"],
  CLOSED: [],
  WITHDRAWN: [],
};

function steps(status: IncidentStatus) {
  const moves = incidentMoves({ status, nextStatuses: NEXT[status] });
  return { main: moves.main.map((move) => move.step), more: moves.more.map((move) => move.step) };
}

describe("the views of the list", () => {
  it("ask for what is going on, what is over, or everything", () => {
    expect(incidentViewOpen("current")).toBe(true);
    expect(incidentViewOpen("over")).toBe(false);
    expect(incidentViewOpen("all")).toBeNull();
  });
});

describe("where an incident stands", () => {
  it("is going on until it is put right", () => {
    expect(isGoingOn("OPEN")).toBe(true);
    expect(isGoingOn("INVESTIGATING")).toBe(true);
    expect(isGoingOn("MITIGATED")).toBe(true);
    expect(isGoingOn("RESOLVED")).toBe(false);
    expect(isGoingOn("WITHDRAWN")).toBe(false);
  });

  it("can be worked on until it is closed or withdrawn", () => {
    expect(isFinal("RESOLVED")).toBe(false);
    expect(isFinal("CLOSED")).toBe(true);
    expect(isFinal("WITHDRAWN")).toBe(true);
    expect(canChange({ status: "RESOLVED" })).toBe(true);
    expect(canChange({ status: "CLOSED" })).toBe(false);
    expect(canWithdraw({ status: "OPEN" })).toBe(true);
    expect(canWithdraw({ status: "CLOSED" })).toBe(false);
    expect(canWithdraw({ status: "WITHDRAWN" })).toBe(false);
  });

  it("gets a colour that says how urgent it is", () => {
    expect(incidentStatusTone("OPEN")).toBe("danger");
    expect(incidentStatusTone("INVESTIGATING")).toBe("warning");
    expect(incidentStatusTone("MITIGATED")).toBe("info");
    expect(incidentStatusTone("RESOLVED")).toBe("success");
    expect(incidentStatusTone("CLOSED")).toBe("neutral");
    expect(severityTone("CRITICAL")).toBe("danger");
    expect(severityTone("HIGH")).toBe("warning");
    expect(severityTone("MEDIUM")).toBe("info");
    expect(severityTone("LOW")).toBe("neutral");
  });
});

describe("how things stand, in one sentence", () => {
  const now = Date.parse("2026-12-20T04:25:30Z");

  it("counts up while things do not work", () => {
    expect(standing({ status: "OPEN", startedAt: STARTED, restoredAt: null }, now, words)).toBe("Down for 1 h 15 min");
    expect(standing({ status: "INVESTIGATING", startedAt: STARTED, restoredAt: null }, Date.parse(STARTED) + 20_000, words)).toBe(
      "Down for less than a minute",
    );
  });

  it("claims no duration before the time is known", () => {
    expect(standing({ status: "OPEN", startedAt: STARTED, restoredAt: null }, 0, words)).toBe("Not working");
  });

  it("says how long it took once things work again", () => {
    const restoredAt = "2026-12-20T04:25:00Z";
    expect(standing({ status: "MITIGATED", startedAt: STARTED, restoredAt }, now, words)).toBe(
      "Working again with a workaround after 1 h 15 min",
    );
    expect(standing({ status: "RESOLVED", startedAt: STARTED, restoredAt }, now, words)).toBe("Worked again after 1 h 15 min");
    // Long after, it still took what it took.
    expect(standing({ status: "CLOSED", startedAt: STARTED, restoredAt }, now + 86_400_000, words)).toBe(
      "Worked again after 1 h 15 min",
    );
  });

  it("says a withdrawn one was a mistake, whatever else it carries", () => {
    expect(standing({ status: "WITHDRAWN", startedAt: STARTED, restoredAt: null }, now, words)).toBe("Entered by mistake");
  });
});

describe("the places an incident affects", () => {
  it("are named in a line", () => {
    expect(
      placesOf({
        locations: [
          { id: "l1", code: "HO", name: "Head Office" },
          { id: "l2", code: "KDY", name: "Kandy District Office" },
        ],
      }),
    ).toBe("Head Office, Kandy District Office");
    expect(placesOf({ locations: [] })).toBe("");
  });
});

describe("what can be done next", () => {
  it("offers the usual step first", () => {
    expect(steps("OPEN")).toEqual({ main: ["start", "resolve"], more: ["workaround"] });
    expect(steps("INVESTIGATING")).toEqual({ main: ["resolve", "workaround"], more: [] });
    expect(steps("MITIGATED")).toEqual({ main: ["resolve"], more: ["again"] });
    expect(steps("RESOLVED")).toEqual({ main: ["close"], more: ["again"] });
  });

  it("keeps “it broke again” out of the way, and leads back to looking into it", () => {
    const { more } = incidentMoves({ status: "RESOLVED", nextStatuses: NEXT.RESOLVED });
    expect(more).toEqual([{ step: "again", status: "INVESTIGATING" }]);
  });

  it("offers nothing once it is finished", () => {
    expect(steps("CLOSED")).toEqual({ main: [], more: [] });
    expect(steps("WITHDRAWN")).toEqual({ main: [], more: [] });
  });

  it("offers only what the backend allows", () => {
    const moves = incidentMoves({ status: "OPEN", nextStatuses: ["RESOLVED"] });
    expect(moves.main.map((move) => move.step)).toEqual(["resolve"]);
    expect(moves.more).toEqual([]);
  });
});

describe("what to do meanwhile", () => {
  const entries = [
    { type: "RECORDED", toStatus: "OPEN", note: null },
    { type: "STATUS_CHANGED", toStatus: "MITIGATED", note: "Use the old line." },
    { type: "UPDATE", toStatus: null, note: "Supplier called." },
    { type: "STATUS_CHANGED", toStatus: "INVESTIGATING", note: "It failed again." },
    { type: "STATUS_CHANGED", toStatus: "MITIGATED", note: " Use the mobile router. " },
  ];

  it("is the latest workaround that was recorded", () => {
    expect(workaroundOf({ status: "MITIGATED" }, entries)).toBe("Use the mobile router.");
  });

  it("is nothing once the incident has moved on, or before the timeline is there", () => {
    expect(workaroundOf({ status: "RESOLVED" }, entries)).toBeNull();
    expect(workaroundOf({ status: "INVESTIGATING" }, entries)).toBeNull();
    expect(workaroundOf({ status: "MITIGATED" }, [])).toBeNull();
  });
});

describe("the longer description", () => {
  const item = (description: string): Pick<Incident, "title" | "description"> => ({ title: "No network at Kandy", description });

  it("is shown only when something more was written", () => {
    expect(moreAbout(item("Nobody can reach the file server."))).toBe("Nobody can reach the file server.");
    expect(moreAbout(item("No network at Kandy"))).toBeNull();
    expect(moreAbout(item("  No network at Kandy "))).toBeNull();
    expect(moreAbout(item(""))).toBeNull();
  });
});
