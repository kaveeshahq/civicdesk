import { describe, expect, it } from "vitest";

import {
  AUDIT_AREAS,
  auditQuery,
  daysOutOfOrder,
  narrowedBy,
  PLATFORM_ACTIONS,
  platformActionTone,
  platformAuditQuery,
  platformSentence,
  platformSubjectHref,
  subjectHref,
  type AuditFilters,
} from "@/lib/audit/rules";
import { en } from "@/lib/messages/en";

const none: AuditFilters = { from: null, to: null, actor: null, area: null, subjectId: null, page: 1 };

describe("auditQuery", () => {
  it("asks for the whole log when nothing narrows it", () => {
    expect(auditQuery(none)).toEqual({});
  });

  it("sends each filter under the name the backend has for it", () => {
    expect(
      auditQuery({ from: "2026-12-01", to: "2026-12-24", actor: "m1", area: "CASE", subjectId: "c1", page: 3 }),
    ).toEqual({ from: "2026-12-01", to: "2026-12-24", actor: "m1", area: "CASE", subjectId: "c1" });
  });

  it("leaves the page out: the file takes the same search, and has no pages", () => {
    expect(auditQuery({ ...none, area: "ASSET", page: 7 })).toEqual({ area: "ASSET" });
  });
});

describe("daysOutOfOrder", () => {
  it("is only true when both days are given and the last comes first", () => {
    expect(daysOutOfOrder("2026-12-02", "2026-12-01")).toBe(true);
    expect(daysOutOfOrder("2026-12-01", "2026-12-01")).toBe(false);
    expect(daysOutOfOrder("2026-12-01", "2026-12-02")).toBe(false);
    expect(daysOutOfOrder("2026-12-01", null)).toBe(false);
    expect(daysOutOfOrder(null, "2026-12-01")).toBe(false);
    expect(daysOutOfOrder(null, null)).toBe(false);
  });
});

describe("narrowedBy", () => {
  it("counts the two days as one filter", () => {
    expect(narrowedBy(none)).toBe(0);
    expect(narrowedBy({ ...none, from: "2026-12-01", to: "2026-12-02" })).toBe(1);
    expect(narrowedBy({ ...none, to: "2026-12-02", actor: "m1", area: "CASE", subjectId: "c1" })).toBe(4);
  });
});

describe("subjectHref", () => {
  const line = (area: AuditFilters["area"], action: string, subject: { id: string | null; reference: string | null } | null) =>
    ({ area: area!, action, subject });

  it("leads to the page of the record a line is about", () => {
    expect(subjectHref("abc", line("CASE", "STATUS_CHANGED", { id: "c1", reference: "IT-2026-0042" }))).toBe("/i/abc/cases/c1");
    expect(subjectHref("abc", line("LETTER", "FILE_DOWNLOADED", { id: "l1", reference: "OUT-2026-0012" }))).toBe("/i/abc/letters/l1");
    expect(subjectHref("abc", line("TRANSFER", "DISPATCHED", { id: "t1", reference: "TR-2026-0015" }))).toBe("/i/abc/transfers/t1");
    expect(subjectHref("abc", line("ASSET", "REGISTERED", { id: "a1", reference: "AST-0007" }))).toBe("/i/abc/assets/a1");
    expect(subjectHref("abc", line("INCIDENT", "REPORTED", { id: "i1", reference: "INC-2026-0003" }))).toBe("/i/abc/incidents/i1");
    expect(subjectHref("abc", line("PROBLEM", "CREATED", { id: "p1", reference: "PRB-2026-0002" }))).toBe("/i/abc/problems/p1");
    expect(subjectHref("abc", line("PROCUREMENT", "APPROVED", { id: "r1", reference: "PR-2026-0003" }))).toBe(
      "/i/abc/procurement/r1",
    );
  });

  it("leads a department or a location to its list, searched for its code", () => {
    expect(subjectHref("abc", line("STRUCTURE", "DEPARTMENT_CHANGED", { id: "d1", reference: "FIN" }))).toBe(
      "/i/abc/departments?q=FIN",
    );
    expect(subjectHref("abc", line("STRUCTURE", "LOCATION_DEACTIVATED", { id: "l1", reference: "KDY" }))).toBe(
      "/i/abc/locations?q=KDY",
    );
    expect(subjectHref("abc", line("STRUCTURE", "LOCATION_CREATED", { id: "l1", reference: null }))).toBe("/i/abc/locations");
  });

  it("has no page for a person, a downloaded report or the log itself", () => {
    expect(subjectHref("abc", line("MEMBER", "INVITED", { id: "m1", reference: "nimal@bor.lk" }))).toBeNull();
    expect(subjectHref("abc", line("REPORT", "REPORT_DOWNLOADED", { id: null, reference: "cases" }))).toBeNull();
    expect(subjectHref("abc", line("AUDIT", "LOG_DOWNLOADED", null))).toBeNull();
  });
});

describe("the areas", () => {
  it("each have a word of this app's own", () => {
    for (const area of AUDIT_AREAS) {
      expect(en.audit.area[area], area).toBeTruthy();
    }
  });
});

describe("the platform's log", () => {
  it("has a plain word for every action", () => {
    for (const action of PLATFORM_ACTIONS) {
      expect(en.platformAudit.action[action], action).toBeTruthy();
    }
  });

  it("asks with the email or code trimmed, and not at all when it is empty", () => {
    expect(platformAuditQuery({ from: null, to: null, action: null, reference: "  ", page: 1 })).toEqual({});
    expect(
      platformAuditQuery({ from: "2026-12-01", to: null, action: "SIGN_IN_FAILED", reference: " kamala@bor.lk ", page: 2 }),
    ).toEqual({ from: "2026-12-01", action: "SIGN_IN_FAILED", reference: "kamala@bor.lk" });
  });

  it("makes trouble at the door stand out", () => {
    expect(platformActionTone("SIGN_IN_BLOCKED")).toBe("danger");
    expect(platformActionTone("SIGN_IN_FAILED")).toBe("warning");
    expect(platformActionTone("INSTITUTION_SUSPENDED")).toBe("warning");
    expect(platformActionTone("SIGNED_IN")).toBe("neutral");
    expect(platformActionTone("INSTITUTION_CREATED")).toBe("info");
    expect(platformActionTone("SOMETHING_NEW")).toBe("neutral");
  });

  it("leaves out a sentence that only repeats the line", () => {
    const account = { type: "ACCOUNT" as const, id: "u1", reference: "kamala@bor.lk" };
    expect(platformSentence({ action: "SIGNED_IN", summary: "Signed in", subject: account }, "Signed in")).toBeNull();
    expect(
      platformSentence({ action: "SIGN_IN_FAILED", summary: "Sign-in failed for kamala@bor.lk", subject: account }, "Sign-in failed"),
    ).toBeNull();
    expect(
      platformSentence(
        { action: "SIGN_IN_FAILED", summary: "Sign-in failed for an address that has no account", subject: null },
        "Sign-in failed",
      ),
    ).toBeNull();
  });

  it("keeps a sentence that adds a reason, a name or a length of time", () => {
    const account = { type: "ACCOUNT" as const, id: "u1", reference: "kamala@bor.lk" };
    const blocked = "Sign-in blocked for 15 minutes after too many failed attempts for kamala@bor.lk";
    expect(platformSentence({ action: "SIGN_IN_BLOCKED", summary: blocked, subject: account }, "Sign-in blocked")).toBe(blocked);
    const institution = { type: "INSTITUTION" as const, id: "i1", reference: "BOR" };
    expect(
      platformSentence(
        { action: "INSTITUTION_SUSPENDED", summary: "Suspended Bureau of Rehabilitation (BOR). Fees unpaid", subject: institution },
        "Institution suspended",
      ),
    ).toBe("Suspended Bureau of Rehabilitation (BOR). Fees unpaid");
  });

  it("links an institution to its page in the console, and an account to nothing", () => {
    expect(platformSubjectHref({ subject: { type: "INSTITUTION", id: "i1", reference: "BOR" } })).toBe("/platform/institutions/i1");
    expect(platformSubjectHref({ subject: { type: "ACCOUNT", id: "u1", reference: "kamala@bor.lk" } })).toBeNull();
    expect(platformSubjectHref({ subject: null })).toBeNull();
  });
});
