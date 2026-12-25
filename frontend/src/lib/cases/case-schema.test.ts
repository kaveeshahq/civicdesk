import { describe, expect, it } from "vitest";

import type { Case } from "@/lib/api/types";
import { en } from "@/lib/messages/en";

import { caseDetails, caseFormValues, caseSchema, TITLE_MAX } from "./case-schema";

const schema = caseSchema(en);

const filled = {
  type: "SERVICE_REQUEST",
  category: "SOFTWARE",
  priority: "NORMAL",
  title: "Cannot open the payroll program",
  description: "It closes straight after the splash screen.",
  equipmentDescription: "",
  equipmentIdentifier: "",
  departmentId: "",
  locationId: "",
  assetId: "",
};

function problems(values: Record<string, string>): Record<string, string> {
  const result = schema.safeParse(values);
  if (result.success) {
    return {};
  }
  return Object.fromEntries(result.error.issues.map((issue) => [String(issue.path[0]), issue.message]));
}

describe("the form for reporting a case", () => {
  it("starts with nothing chosen but a normal priority", () => {
    expect(caseFormValues()).toMatchObject({ type: "", category: "", priority: "NORMAL", title: "", description: "" });
  });

  it("asks for the four things IT cannot do without, each in its own words", () => {
    expect(problems(caseFormValues())).toEqual({
      type: "Choose what it is about.",
      category: "Choose a category.",
      title: "Say in a few words what it is about.",
      description: "Describe what happened, so IT staff know where to start.",
    });
  });

  it("says the same when no kind was picked at all, which is how radio buttons start", () => {
    expect(problems({ ...filled, type: null as unknown as string })).toEqual({ type: "Choose what it is about." });
  });

  it("accepts a report with only those four", () => {
    expect(problems(filled)).toEqual({});
  });

  it("does not take spaces for an answer", () => {
    expect(problems({ ...filled, title: "   " })).toEqual({ title: "Say in a few words what it is about." });
  });

  it("holds the title to the length the backend accepts", () => {
    expect(problems({ ...filled, title: "x".repeat(TITLE_MAX) })).toEqual({});
    expect(problems({ ...filled, title: "x".repeat(TITLE_MAX + 1) })).toEqual({
      title: "This is too long. Use at most 200 characters.",
    });
  });

  it("sends nothing where nothing was said, so the backend files it under the reporter's own", () => {
    expect(caseDetails(schema.parse(filled))).toEqual({
      type: "SERVICE_REQUEST",
      category: "SOFTWARE",
      priority: "NORMAL",
      title: "Cannot open the payroll program",
      description: "It closes straight after the splash screen.",
      equipmentDescription: null,
      equipmentIdentifier: null,
      departmentId: null,
      locationId: null,
      assetId: null,
    });
  });

  it("sends what was typed about the equipment, tidied", () => {
    const details = caseDetails(
      schema.parse({ ...filled, type: "EQUIPMENT_REPAIR", equipmentDescription: "  HP LaserJet ", equipmentIdentifier: " SN-1 " }),
    );
    expect(details).toMatchObject({ type: "EQUIPMENT_REPAIR", equipmentDescription: "HP LaserJet", equipmentIdentifier: "SN-1" });
  });

  it("leaves the describing to the register once an asset is named", () => {
    const details = caseDetails(
      schema.parse({ ...filled, assetId: "asset-1", equipmentDescription: "typed before choosing", equipmentIdentifier: "SN-1" }),
    );
    expect(details).toMatchObject({ assetId: "asset-1", equipmentDescription: null, equipmentIdentifier: null });
  });
});

describe("the form for correcting a case", () => {
  const existing = {
    type: "EQUIPMENT_REPAIR",
    category: "PRINTER",
    priority: "HIGH",
    title: "Printer will not print",
    description: "Paper jam light is on.",
    equipmentDescription: "HP LaserJet",
    equipmentIdentifier: "AST-0007",
    asset: { id: "asset-7", assetNumber: "AST-0007" },
    department: { id: "dep-1", code: "FIN", name: "Finance", active: true },
    location: null,
  } as Case;

  it("starts from what the case says now", () => {
    expect(caseFormValues(existing)).toEqual({
      type: "EQUIPMENT_REPAIR",
      category: "PRINTER",
      priority: "HIGH",
      title: "Printer will not print",
      description: "Paper jam light is on.",
      equipmentDescription: "HP LaserJet",
      equipmentIdentifier: "AST-0007",
      departmentId: "dep-1",
      locationId: "",
      assetId: "asset-7",
    });
  });

  it("is valid as it stands, so saving without a change is not refused", () => {
    expect(problems(caseFormValues(existing))).toEqual({});
  });
});
