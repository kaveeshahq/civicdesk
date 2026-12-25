import { describe, expect, it } from "vitest";

import type { MembershipStatus } from "@/lib/api/types";

import { memberActions, memberStanding, sortRoles } from "./rules";

const NOW = new Date("2026-12-25T10:00:00Z").getTime();

describe("how a member's standing is shown", () => {
  it("is the status itself for everyone but the invited", () => {
    for (const status of ["ACTIVE", "SUSPENDED", "REMOVED"] as const) {
      expect(memberStanding({ status, invitationExpiresAt: "2020-01-01T00:00:00Z" }, NOW)).toBe(status);
    }
  });

  it("tells an invitation that can still be used from one that has run out", () => {
    expect(memberStanding({ status: "INVITED", invitationExpiresAt: "2026-12-26T10:00:00Z" }, NOW)).toBe("INVITED");
    expect(memberStanding({ status: "INVITED", invitationExpiresAt: "2026-12-25T09:59:59Z" }, NOW)).toBe(
      "INVITATION_EXPIRED",
    );
    expect(memberStanding({ status: "INVITED", invitationExpiresAt: "2026-12-25T10:00:00Z" }, NOW)).toBe(
      "INVITATION_EXPIRED",
    );
  });

  it("does not call an invitation expired before the time is known", () => {
    expect(memberStanding({ status: "INVITED", invitationExpiresAt: "2020-01-01T00:00:00Z" }, 0)).toBe("INVITED");
    expect(memberStanding({ status: "INVITED", invitationExpiresAt: null }, NOW)).toBe("INVITED");
  });
});

describe("what an administrator can do with a member", () => {
  const actions = (status: MembershipStatus, id = "other") =>
    memberActions({ id, status }, "me").map((state) => state.action);

  it("follows the member's status", () => {
    expect(actions("ACTIVE")).toEqual(["edit", "suspend", "remove"]);
    expect(actions("INVITED")).toEqual(["edit", "inviteAgain", "remove"]);
    expect(actions("SUSPENDED")).toEqual(["edit", "reinstate", "remove"]);
    expect(actions("REMOVED")).toEqual(["inviteAgain"]);
  });

  it("shows suspending and removing yourself as not possible, and still lets you edit", () => {
    expect(memberActions({ id: "me", status: "ACTIVE" }, "me")).toEqual([
      { action: "edit", blocked: null },
      { action: "suspend", blocked: "self" },
      { action: "remove", blocked: "self" },
    ]);
  });

  it("blocks nothing for somebody else", () => {
    for (const status of ["ACTIVE", "INVITED", "SUSPENDED", "REMOVED"] as const) {
      expect(memberActions({ id: "other", status }, "me").every((state) => state.blocked === null)).toBe(true);
    }
  });
});

describe("the order roles are shown in", () => {
  it("is always the same, whatever order they arrive in", () => {
    expect(sortRoles(["STAFF", "INSTITUTION_ADMIN", "IT_OFFICER"])).toEqual([
      "INSTITUTION_ADMIN",
      "IT_OFFICER",
      "STAFF",
    ]);
    expect(sortRoles([])).toEqual([]);
  });

  it("does not change the list it was given", () => {
    const given = ["STAFF", "IT_OFFICER"] as const;
    sortRoles(given);
    expect(given).toEqual(["STAFF", "IT_OFFICER"]);
  });
});
