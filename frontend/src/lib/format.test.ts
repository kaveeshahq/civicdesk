import { describe, expect, it } from "vitest";

import { badgeCount, firstName, formatDate, formatDateTime, initials, partOfDay, timeAgo } from "./format";

describe("initials", () => {
  it("takes the first letters of the first and last name", () => {
    expect(initials("Nimal Silva")).toBe("NS");
    expect(initials("  kamala   de  silva ")).toBe("KS");
    expect(initials("Sunil")).toBe("S");
  });

  it("copes with names in Sinhala and Tamil, and with no name", () => {
    expect(initials("නිමල් සිල්වා")).toBe("නස");
    expect(initials("குமார் ராஜா")).toBe("கர");
    expect(initials("   ")).toBe("?");
  });
});

describe("timeAgo", () => {
  const now = new Date("2026-12-24T12:00:00Z");
  const ago = (ms: number) => new Date(now.getTime() - ms).toISOString();

  it("says it the way people do", () => {
    expect(timeAgo(ago(20_000), now, "just now")).toBe("just now");
    expect(timeAgo(ago(5 * 60_000), now, "just now")).toBe("5 minutes ago");
    expect(timeAgo(ago(60 * 60_000), now, "just now")).toBe("1 hour ago");
    expect(timeAgo(ago(26 * 60 * 60_000), now, "just now")).toBe("yesterday");
    expect(timeAgo(ago(3 * 24 * 60 * 60_000), now, "just now")).toBe("3 days ago");
  });

  it("gives the date once a week has gone by", () => {
    expect(timeAgo("2026-12-01T08:00:00Z", now, "just now")).toBe("1 Dec");
    expect(timeAgo("2025-11-03T08:00:00Z", now, "just now")).toBe("3 Nov 2025");
  });

  it("treats a moment slightly in the future as now, and nonsense as nothing", () => {
    expect(timeAgo(ago(-5_000), now, "just now")).toBe("just now");
    expect(timeAgo("not a date", now, "just now")).toBe("");
  });
});

describe("dates", () => {
  it("writes a day without the year only when it is this year", () => {
    const now = new Date("2026-12-24T12:00:00Z");
    expect(formatDate("2026-03-09T10:00:00Z", "en", now)).toBe("9 Mar");
    expect(formatDate("2025-03-09T10:00:00Z", "en", now)).toBe("9 Mar 2025");
    expect(formatDate("nope")).toBe("");
  });

  it("writes a day and time in full", () => {
    expect(formatDateTime("2026-12-24T12:00:00Z")).toMatch(/24 December 2026/);
    expect(formatDateTime("nope")).toBe("");
  });
});

describe("partOfDay", () => {
  it("splits the day at noon and at five", () => {
    expect([0, 11].map(partOfDay)).toEqual(["morning", "morning"]);
    expect([12, 16].map(partOfDay)).toEqual(["afternoon", "afternoon"]);
    expect([17, 23].map(partOfDay)).toEqual(["evening", "evening"]);
  });
});

describe("firstName", () => {
  it("is the first word of the name", () => {
    expect(firstName("Nimal Silva")).toBe("Nimal");
    expect(firstName("  Kamala ")).toBe("Kamala");
  });
});

describe("badgeCount", () => {
  it("shows nothing for none, the number up to 99, and 99+ beyond", () => {
    expect(badgeCount(0)).toBeNull();
    expect(badgeCount(-3)).toBeNull();
    expect(badgeCount(Number.NaN)).toBeNull();
    expect(badgeCount(1)).toBe("1");
    expect(badgeCount(99)).toBe("99");
    expect(badgeCount(100)).toBe("99+");
  });
});
