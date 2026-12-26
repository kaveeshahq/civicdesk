import { describe, expect, it } from "vitest";

import type { Incident } from "@/lib/api/types";
import { toMoment } from "@/lib/format";
import { en } from "@/lib/messages/en";

import {
  incidentDetails,
  incidentFormValues,
  incidentSchema,
  restoredAtToSend,
  restoreSchema,
  type IncidentValues,
} from "./schema";

const schema = incidentSchema(en);
const HOUR = 3_600_000;

const filled: IncidentValues = {
  title: "No network at the Kandy office",
  description: "",
  category: "NETWORK",
  severity: "HIGH",
  major: false,
  startedAt: toMoment(new Date(Date.now() - HOUR)),
  locationIds: ["loc-1"],
  assetId: "",
};

type Parser = { safeParse: (values: unknown) => { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } } };

function problems(values: unknown, using: Parser = schema): Record<string, string> {
  const result = using.safeParse(values);
  if (result.success || !result.error) {
    return {};
  }
  return Object.fromEntries(result.error.issues.map((issue) => [String(issue.path[0]), issue.message]));
}

const existing: Incident = {
  id: "i1",
  incidentNumber: "INC-2026-0003",
  status: "INVESTIGATING",
  category: "NETWORK",
  severity: "CRITICAL",
  major: true,
  title: "Network down at Polonnaruwa",
  description: "Network down at Polonnaruwa",
  startedAt: "2026-12-20T03:10:42Z",
  restoredAt: null,
  downtimeMinutes: null,
  locations: [{ id: "loc-9", code: "POL", name: "Polonnaruwa Rehabilitation Centre" }],
  asset: { id: "a1", assetNumber: "AST-0042", description: "Cisco Catalyst 2960 switch" },
  assignedTo: null,
  recordedBy: null,
  resolution: null,
  withdrawnReason: null,
  caseCount: 0,
  nextStatuses: ["MITIGATED", "RESOLVED"],
  version: 3,
  createdAt: "2026-12-20T03:12:00Z",
  updatedAt: "2026-12-20T03:12:00Z",
};

describe("writing an incident down", () => {
  it("accepts a few words, a kind, how bad and since when", () => {
    expect(problems(filled)).toEqual({});
    expect(problems({ ...filled, locationIds: [] })).toEqual({});
  });

  it("asks for what is missing in plain words", () => {
    const found = problems({ ...filled, title: "  ", category: "", severity: "", startedAt: "" });
    expect(found.title).toBe(en.incidents.form.titleRequired);
    expect(found.category).toBe(en.incidents.form.categoryRequired);
    expect(found.severity).toBe(en.incidents.form.severityRequired);
    expect(found.startedAt).toBe(en.incidents.form.startedAtRequired);
  });

  it("treats no severity picked at all like none chosen", () => {
    expect(problems({ ...filled, severity: null }).severity).toBe(en.incidents.form.severityRequired);
  });

  it("does not let a disruption begin in the future", () => {
    const later = toMoment(new Date(Date.now() + HOUR));
    expect(problems({ ...filled, startedAt: later }).startedAt).toBe(en.incidents.form.startedAtFuture);
    // "Now" is not the future, even on a clock that runs a little ahead.
    expect(problems({ ...filled, startedAt: toMoment(new Date()) })).toEqual({});
  });

  it("keeps to the backend's limits", () => {
    expect(problems({ ...filled, title: "x".repeat(201) }).title).toContain("200");
    expect(problems({ ...filled, description: "x".repeat(4001) }).description).toContain("4000");
    const many = Array.from({ length: 51 }, (_, index) => `loc-${index}`);
    expect(problems({ ...filled, locationIds: many }).locationIds).toContain("50");
  });

  it("starts a new one now, with nothing guessed", () => {
    const values = incidentFormValues(null, new Date(2026, 11, 20, 9, 30));
    expect(values).toEqual({
      title: "",
      description: "",
      category: "",
      severity: "",
      major: false,
      startedAt: "2026-12-20T09:30",
      locationIds: [],
      assetId: "",
    });
  });

  it("starts a correction from what the incident says", () => {
    const values = incidentFormValues(existing);
    expect(values.title).toBe("Network down at Polonnaruwa");
    // The few words were the description too: they are not shown twice.
    expect(values.description).toBe("");
    expect(values.severity).toBe("CRITICAL");
    expect(values.major).toBe(true);
    expect(values.locationIds).toEqual(["loc-9"]);
    expect(values.assetId).toBe("a1");
    expect(values.startedAt).toBe(toMoment("2026-12-20T03:10:42Z"));
  });
});

describe("what is sent for an incident", () => {
  it("lets the backend's clock say when a new one began, unless the person said so", () => {
    expect(incidentDetails(filled, { touched: false, existing: null })).not.toHaveProperty("startedAt");
    const sent = incidentDetails(filled, { touched: true, existing: null });
    expect(sent.startedAt).toBe(new Date(filled.startedAt).toISOString());
  });

  it("keeps the exact moment of an incident whose start was left alone", () => {
    const values = incidentFormValues(existing);
    expect(incidentDetails(values, { touched: false, existing: existing.startedAt }).startedAt).toBe("2026-12-20T03:10:42Z");
    const moved = { ...values, startedAt: "2026-12-20T02:00" };
    expect(incidentDetails(moved, { touched: true, existing: existing.startedAt }).startedAt).toBe(
      new Date("2026-12-20T02:00").toISOString(),
    );
  });

  it("uses the few words as the description when nothing more was written", () => {
    expect(incidentDetails(filled, { touched: false, existing: null }).description).toBe("No network at the Kandy office");
    expect(
      incidentDetails({ ...filled, description: " Since the storm. " }, { touched: false, existing: null }).description,
    ).toBe("Since the storm.");
  });

  it("sends no asset as none, and the places as they were ticked", () => {
    const sent = incidentDetails({ ...filled, title: "  Padded  " }, { touched: false, existing: null });
    expect(sent.title).toBe("Padded");
    expect(sent.assetId).toBeNull();
    expect(sent.locationIds).toEqual(["loc-1"]);
    expect(incidentDetails({ ...filled, assetId: "a7" }, { touched: false, existing: null }).assetId).toBe("a7");
  });
});

describe("recording that it works again", () => {
  const started = new Date(Date.now() - 2 * HOUR).toISOString();
  const workaround = restoreSchema(en, "workaround", started, true);
  const resolve = restoreSchema(en, "resolve", started, true);
  const ok = { words: "Use the second printer.", restoredAt: toMoment(new Date(Date.now() - HOUR)) };

  it("asks what helped", () => {
    expect(problems(ok, workaround)).toEqual({});
    expect(problems({ ...ok, words: " " }, workaround).words).toBe(en.incidents.restore.workaroundRequired);
    expect(problems({ ...ok, words: "" }, resolve).words).toBe(en.incidents.restore.resolutionRequired);
  });

  it("allows a longer text for what put it right than for a workaround", () => {
    const long = "x".repeat(2001);
    expect(problems({ ...ok, words: long }, workaround).words).toContain("2000");
    expect(problems({ ...ok, words: long }, resolve)).toEqual({});
  });

  it("does not let things work again in the future, or before they stopped", () => {
    expect(problems({ ...ok, restoredAt: toMoment(new Date(Date.now() + HOUR)) }, resolve).restoredAt).toBe(
      en.incidents.restore.whenFuture,
    );
    expect(problems({ ...ok, restoredAt: toMoment(new Date(Date.now() - 3 * HOUR)) }, resolve).restoredAt).toContain(
      "before it stopped working",
    );
    expect(problems({ ...ok, restoredAt: "" }, resolve).restoredAt).toBe(en.incidents.restore.whenRequired);
  });

  it("accepts the very minute it began in", () => {
    expect(problems({ ...ok, restoredAt: toMoment(started) }, resolve)).toEqual({});
  });

  it("does not ask when, once that is known", () => {
    const known = restoreSchema(en, "resolve", started, false);
    expect(problems({ words: "Switch replaced.", restoredAt: "" }, known)).toEqual({});
  });

  it("sends a moment only when the person set one", () => {
    const startedAt = "2026-12-20T03:10:42.000Z";
    expect(restoredAtToSend("2026-12-20T09:00", false, startedAt)).toBeUndefined();
    expect(restoredAtToSend("2026-12-20T09:00", true, startedAt)).toBe(new Date("2026-12-20T09:00").toISOString());
    // A field holds whole minutes: the minute it began in is taken as the beginning itself.
    expect(restoredAtToSend(toMoment(startedAt), true, startedAt)).toBe(startedAt);
    expect(restoredAtToSend("", true, startedAt)).toBeUndefined();
  });
});
