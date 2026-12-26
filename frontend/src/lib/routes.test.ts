import { describe, expect, it } from "vitest";

import { isCurrentPath, loginPath, routes, safeNextPath } from "./routes";

describe("safeNextPath", () => {
  it("accepts a path inside the app", () => {
    expect(safeNextPath("/i/abc/cases?status=OPEN")).toBe("/i/abc/cases?status=OPEN");
    expect(safeNextPath("/invitation")).toBe("/invitation");
  });

  it.each([
    ["another site", "https://evil.example/login"],
    ["a protocol-relative address", "//evil.example"],
    ["a backslash trick", "/\\evil.example"],
    ["a script", "javascript:alert(1)"],
    ["a relative path", "i/abc"],
    ["a line break", "/i/abc\n/x"],
    ["nothing", ""],
  ])("refuses %s", (_what, value) => {
    expect(safeNextPath(value)).toBeNull();
  });

  it("refuses null and undefined", () => {
    expect(safeNextPath(null)).toBeNull();
    expect(safeNextPath(undefined)).toBeNull();
  });

  it("does not send someone from the sign-in page back to the sign-in page", () => {
    expect(safeNextPath("/login")).toBeNull();
    expect(safeNextPath("/login?next=/x")).toBeNull();
  });
});

describe("loginPath", () => {
  it("remembers where to come back to", () => {
    expect(loginPath({ next: "/i/abc/cases" })).toBe("/login?next=%2Fi%2Fabc%2Fcases");
  });

  it("is plain when there is nothing to remember", () => {
    expect(loginPath()).toBe("/login");
    expect(loginPath({ next: "/" })).toBe("/login");
    expect(loginPath({ next: "https://evil.example" })).toBe("/login");
  });

  it("can say why the person is there", () => {
    expect(loginPath({ reason: "signed-out" })).toBe("/login?reason=signed-out");
    expect(loginPath({ next: "/platform", reason: "expired" })).toBe("/login?next=%2Fplatform&reason=expired");
  });
});

describe("isCurrentPath", () => {
  it("marks a section for its own page and the pages inside it", () => {
    expect(isCurrentPath("/i/abc/cases", "/i/abc/cases")).toBe(true);
    expect(isCurrentPath("/i/abc/cases/123", "/i/abc/cases")).toBe(true);
    expect(isCurrentPath("/i/abc/cases-archive", "/i/abc/cases")).toBe(false);
  });

  it("marks Home only for the exact address", () => {
    expect(isCurrentPath("/i/abc", "/i/abc", true)).toBe(true);
    expect(isCurrentPath("/i/abc/cases", "/i/abc", true)).toBe(false);
  });
});

describe("routes", () => {
  it("builds the addresses inside an institution", () => {
    expect(routes.workspace("abc")).toBe("/i/abc");
    expect(routes.workspaceSection("abc", "cases")).toBe("/i/abc/cases");
    expect(routes.notifications("abc")).toBe("/i/abc/notifications");
  });

  it("builds the addresses of letters and transfers", () => {
    expect(routes.letters("abc")).toBe("/i/abc/letters");
    expect(routes.letter("abc", "l1")).toBe("/i/abc/letters/l1");
    expect(routes.transfers("abc")).toBe("/i/abc/transfers");
    expect(routes.transfer("abc", "t1")).toBe("/i/abc/transfers/t1");
    expect(routes.transfersWith("abc", { view: "onTheWay" })).toBe("/i/abc/transfers?view=onTheWay");
  });

  it("builds the addresses of the asset register", () => {
    expect(routes.assets("abc")).toBe("/i/abc/assets");
    expect(routes.asset("abc", "a1")).toBe("/i/abc/assets/a1");
    expect(routes.myEquipment("abc")).toBe("/i/abc/assets/mine");
    expect(routes.assetsWith("abc", { view: "underRepair" })).toBe("/i/abc/assets?view=underRepair");
    expect(routes.assetsWith("abc", { warranty: "UNDER_WARRANTY", sort: "warranty" })).toBe(
      "/i/abc/assets?warranty=UNDER_WARRANTY&sort=warranty",
    );
  });

  it("builds the addresses of procurement", () => {
    expect(routes.procurement("abc")).toBe("/i/abc/procurement");
    expect(routes.procurementRequest("abc", "r1")).toBe("/i/abc/procurement/r1");
    expect(routes.procurementWith("abc", { view: "toOrder" })).toBe("/i/abc/procurement?view=toOrder");
  });

  it("builds the addresses of incidents and problems", () => {
    expect(routes.incidents("abc")).toBe("/i/abc/incidents");
    expect(routes.incident("abc", "i1")).toBe("/i/abc/incidents/i1");
    expect(routes.incidentsWith("abc", { major: "yes" })).toBe("/i/abc/incidents?major=yes");
    expect(routes.problems("abc")).toBe("/i/abc/problems");
    expect(routes.problem("abc", "p1")).toBe("/i/abc/problems/p1");
    expect(routes.problemsWith("abc", { view: "known" })).toBe("/i/abc/problems?view=known");
    expect(routes.problemRepeats("abc")).toBe("/i/abc/problems/repeats");
    expect(routes.problemActions("abc")).toBe("/i/abc/problems/actions");
  });
});
