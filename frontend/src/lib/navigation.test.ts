import { describe, expect, it } from "vitest";

import { en } from "@/lib/messages/en";

import { institutionNav, navSections, platformNav } from "./navigation";

/** What each role permits, as the backend documents it (docs/api/conventions.md). */
const STAFF = [
  "institution.structure.view",
  "institution.case.report",
  "institution.asset.view-own",
  "institution.incident.view-current",
];
const DEPARTMENT_MANAGER = [
  "institution.member.view",
  "institution.structure.view",
  "institution.case.report",
  "institution.case.view-department",
  "institution.case.approve",
  "institution.asset.view-own",
  "institution.asset.view-department",
  "institution.incident.view-current",
  "institution.procurement.request",
  "institution.procurement.view-department",
  "institution.procurement.approve-department",
  "institution.report.view",
];
const ASSET_MANAGER = [
  "institution.member.view",
  "institution.structure.view",
  "institution.case.report",
  "institution.asset.view",
  "institution.asset.manage",
  "institution.asset.view-own",
  "institution.incident.view-current",
  "institution.procurement.request",
  "institution.procurement.manage",
  "institution.report.view",
];
const IT_OFFICER = [
  "institution.member.view",
  "institution.structure.view",
  "institution.case.report",
  "institution.case.view-all",
  "institution.case.manage",
  "institution.correspondence.view",
  "institution.correspondence.manage",
  "institution.transfer.view",
  "institution.transfer.manage",
  "institution.asset.view",
  "institution.asset.manage",
  "institution.asset.view-own",
  "institution.incident.view",
  "institution.incident.manage",
  "institution.incident.view-current",
  "institution.problem.view",
  "institution.problem.manage",
  "institution.procurement.request",
  "institution.procurement.manage",
  "institution.report.view",
];
const INSTITUTION_ADMIN = [
  ...IT_OFFICER,
  "institution.member.manage",
  "institution.structure.manage",
  "institution.case.approve",
  "institution.procurement.approve",
  "institution.audit.view",
];

function labels(permissions: string[]): string[] {
  return institutionNav("abc", permissions, en)
    .flatMap((group) => group.items)
    .map((item) => item.label);
}

describe("the menu of an institution", () => {
  it("is short for ordinary staff, and worded as theirs", () => {
    expect(labels(STAFF)).toEqual(["Home", "My cases", "My equipment", "Service status"]);
  });

  it("describes each section the way that person will find it", () => {
    const describe = (permissions: string[], key: string) =>
      institutionNav("abc", permissions, en)
        .flatMap((group) => group.items)
        .find((item) => item.key === key)?.description;

    expect(describe(STAFF, "assets")).toBe(en.home.describe.myEquipment);
    expect(describe(STAFF, "incidents")).toBe(en.home.describe.serviceStatus);
    expect(describe(IT_OFFICER, "assets")).toBe(en.home.describe.assets);
    expect(describe(DEPARTMENT_MANAGER, "assets")).toBe(en.home.describe.departmentEquipment);
    expect(describe(ASSET_MANAGER, "assets")).toBe(en.home.describe.assets);
    expect(describe(IT_OFFICER, "incidents")).toBe(en.home.describe.incidents);
  });

  it("gives a department manager their department's work and approvals", () => {
    expect(labels(DEPARTMENT_MANAGER)).toEqual([
      "Home",
      "Cases",
      "My equipment",
      "Procurement",
      "Service status",
      "Reports",
      "People",
      "Departments",
      "Locations",
    ]);
  });

  it("gives an asset manager the register, but only their own cases", () => {
    expect(labels(ASSET_MANAGER)).toEqual([
      "Home",
      "My cases",
      "Assets",
      "Procurement",
      "Service status",
      "Reports",
      "People",
      "Departments",
      "Locations",
    ]);
  });

  it("gives an IT officer the whole service desk", () => {
    expect(labels(IT_OFFICER)).toEqual([
      "Home",
      "Cases",
      "Letters",
      "Equipment transfers",
      "Assets",
      "Procurement",
      "Incidents",
      "Problems",
      "Reports",
      "People",
      "Departments",
      "Locations",
    ]);
  });

  it("adds the audit log for the administrator, and for nobody else", () => {
    expect(labels(INSTITUTION_ADMIN)).toEqual([...labels(IT_OFFICER), "Audit log"]);
    for (const role of [STAFF, DEPARTMENT_MANAGER, ASSET_MANAGER, IT_OFFICER]) {
      expect(labels(role)).not.toContain("Audit log");
    }
  });

  it("lists departments and locations for whoever sees the people, and keeps them out of the staff menu", () => {
    for (const role of [DEPARTMENT_MANAGER, ASSET_MANAGER, IT_OFFICER, INSTITUTION_ADMIN]) {
      expect(labels(role)).toEqual(expect.arrayContaining(["People", "Departments", "Locations"]));
    }
    expect(labels(STAFF)).not.toContain("Departments");
    expect(labels(STAFF)).not.toContain("Locations");
    expect(labels(["institution.structure.manage"])).toEqual(["Home", "Departments", "Locations"]);
  });

  it("shows only Home to someone with no permissions at all", () => {
    expect(labels([])).toEqual(["Home"]);
  });

  it("adds the permissions of several roles together", () => {
    expect(labels([...STAFF, "institution.audit.view"])).toEqual([...labels(STAFF), "Audit log"]);
  });

  it("puts every entry under the address of its institution", () => {
    const items = institutionNav("abc", INSTITUTION_ADMIN, en).flatMap((group) => group.items);
    expect(items.find((item) => item.key === "home")).toMatchObject({ href: "/i/abc", exact: true });
    for (const item of items.filter((candidate) => candidate.key !== "home")) {
      expect(item.href).toBe(`/i/abc/${item.key}`);
    }
    expect(new Set(items.map((item) => item.key)).size).toBe(items.length);
  });

  it("leaves out a group that would be empty, and gives the first group no heading", () => {
    const groups = institutionNav("abc", STAFF, en);
    expect(groups.map((group) => group.key)).toEqual(["work", "equipment", "reliability"]);
    expect(groups[0].label).toBeUndefined();
    expect(groups.every((group) => group.items.length > 0)).toBe(true);
  });

  it("accepts the permissions as a set as well", () => {
    expect(institutionNav("abc", new Set(STAFF), en)).toEqual(institutionNav("abc", STAFF, en));
  });
});

describe("the menu of the platform console", () => {
  it("leads to the institutions and the platform's audit log", () => {
    const items = platformNav(en).flatMap((group) => group.items);
    expect(items.map((item) => item.href)).toEqual(["/platform", "/platform/institutions", "/platform/audit-log"]);
  });
});

describe("navSections", () => {
  it("lists every section but Home, each with a line of explanation", () => {
    const sections = navSections(institutionNav("abc", INSTITUTION_ADMIN, en));
    expect(sections.map((section) => section.key)).not.toContain("home");
    expect(sections.every((section) => Boolean(section.description))).toBe(true);
  });
});
