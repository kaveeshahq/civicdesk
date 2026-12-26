import { describe, expect, it } from "vitest";

import {
  badgeCount,
  daysBetween,
  firstName,
  formatDate,
  formatDateTime,
  formatDay,
  formatDuration,
  formatRupees,
  initials,
  isDay,
  isMoment,
  minutesBetween,
  momentToIso,
  toMoment,
  partOfDay,
  timeAgo,
  todayAsDay,
  withFriendlyAmounts,
  withFriendlyDays,
} from "./format";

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

describe("days without a time", () => {
  it("knows a real day from something that only looks like one", () => {
    expect(isDay("2026-12-19")).toBe(true);
    expect(isDay("2028-02-29")).toBe(true);
    expect(isDay("2026-02-30")).toBe(false);
    expect(isDay("2026-13-01")).toBe(false);
    expect(isDay("19/12/2026")).toBe(false);
    expect(isDay("")).toBe(false);
  });

  it("writes a day in full, exactly as it was entered", () => {
    expect(formatDay("2026-12-19")).toBe("19 December 2026");
    expect(formatDay("2026-01-01")).toBe("1 January 2026");
  });

  it("writes nothing for no day or a broken one", () => {
    expect(formatDay(null)).toBe("");
    expect(formatDay("2026-02-30")).toBe("");
  });

  it("takes today from the clock of the person, not from another time zone", () => {
    expect(todayAsDay(new Date(2026, 11, 5, 0, 30))).toBe("2026-12-05");
    expect(todayAsDay(new Date(2027, 0, 1, 23, 59))).toBe("2027-01-01");
  });
});

describe("money", () => {
  it("writes rupees with two decimals and commas", () => {
    expect(formatRupees(185000)).toBe("Rs. 185,000.00");
    expect(formatRupees(1250.5)).toBe("Rs. 1,250.50");
    expect(formatRupees(0)).toBe("Rs. 0.00");
  });

  it("writes nothing for no amount", () => {
    expect(formatRupees(null)).toBe("");
    expect(formatRupees(undefined)).toBe("");
    expect(formatRupees(Number.NaN)).toBe("");
  });
});

describe("days inside a sentence", () => {
  it("writes every day the way the rest of the app does", () => {
    expect(withFriendlyDays("Held by Nimal Perera from 2026-12-05 to 2026-12-19")).toBe(
      "Held by Nimal Perera from 5 December 2026 to 19 December 2026",
    );
  });

  it("leaves alone what is not a real day, and sentences without one", () => {
    expect(withFriendlyDays("Order 2026-02-30 arrived")).toBe("Order 2026-02-30 arrived");
    expect(withFriendlyDays("Replaced the power supply")).toBe("Replaced the power supply");
  });

  it("writes the amounts in a sentence from the backend the way the app writes rupees", () => {
    expect(withFriendlyAmounts("Lanka Computers, Rs 12,500.00 (ref Q-118)")).toBe(
      "Lanka Computers, Rs. 12,500.00 (ref Q-118)",
    );
    expect(withFriendlyAmounts("From Rs 548,000.00 to Rs 549,500.00")).toBe("From Rs. 548,000.00 to Rs. 549,500.00");
    // Already written that way, or not an amount at all: left as it is.
    expect(withFriendlyAmounts("It cost Rs. 900.00")).toBe("It cost Rs. 900.00");
    expect(withFriendlyAmounts("The PCs Rs Perera asked for")).toBe("The PCs Rs Perera asked for");
    expect(withFriendlyAmounts("Replaced the power supply")).toBe("Replaced the power supply");
  });

  it("counts the days from one day to another", () => {
    expect(daysBetween("2026-12-20", "2026-12-20")).toBe(0);
    expect(daysBetween("2026-12-20", "2027-01-19")).toBe(30);
    expect(daysBetween("2026-12-20", "2026-12-19")).toBe(-1);
    expect(daysBetween("2028-02-28", "2028-03-01")).toBe(2);
  });

  it("does not count from or to something that is not a day", () => {
    expect(daysBetween("2026-12-20", "soon")).toBeNull();
    expect(daysBetween("", "2026-12-20")).toBeNull();
  });
});

describe("a day and a time, as a date-and-time field holds them", () => {
  it("knows a real moment from anything else", () => {
    expect(isMoment("2026-12-19T14:05")).toBe(true);
    expect(isMoment("2026-12-19T00:00")).toBe(true);
    expect(isMoment("2026-12-19T14:05:30")).toBe(true);
    expect(isMoment("2026-12-19")).toBe(false);
    expect(isMoment("2026-02-30T10:00")).toBe(false);
    expect(isMoment("2026-12-19T24:00")).toBe(false);
    expect(isMoment("2026-12-19T14:60")).toBe(false);
    expect(isMoment("")).toBe(false);
  });

  it("writes a moment by the clock of the person's own computer", () => {
    expect(toMoment(new Date(2026, 11, 19, 14, 5, 59))).toBe("2026-12-19T14:05");
    expect(toMoment(new Date(2026, 0, 3, 7, 9))).toBe("2026-01-03T07:09");
    expect(toMoment("not a time")).toBe("");
  });

  it("gives back the same moment it was given, to the minute", () => {
    const at = new Date(2026, 11, 19, 14, 5, 0);
    expect(momentToIso(toMoment(at))).toBe(at.toISOString());
    expect(toMoment(at.toISOString())).toBe("2026-12-19T14:05");
  });

  it("sends nothing for what is not a moment", () => {
    expect(momentToIso("")).toBeNull();
    expect(momentToIso("tomorrow")).toBeNull();
    expect(momentToIso("2026-02-30T10:00")).toBeNull();
  });
});

describe("how long something took", () => {
  const words = {
    underMinute: "less than a minute",
    minutes: "{m} min",
    hours: "{h} h",
    hoursMinutes: "{h} h {m} min",
    oneDay: "1 day",
    days: "{d} days",
    oneDayHours: "1 day {h} h",
    daysHours: "{d} days {h} h",
  };

  it("says minutes, then hours and minutes", () => {
    expect(formatDuration(0, words)).toBe("less than a minute");
    expect(formatDuration(1, words)).toBe("1 min");
    expect(formatDuration(59, words)).toBe("59 min");
    expect(formatDuration(60, words)).toBe("1 h");
    expect(formatDuration(75, words)).toBe("1 h 15 min");
    expect(formatDuration(23 * 60 + 59, words)).toBe("23 h 59 min");
  });

  it("drops the minutes from a day on", () => {
    expect(formatDuration(24 * 60, words)).toBe("1 day");
    expect(formatDuration(24 * 60 + 59, words)).toBe("1 day");
    expect(formatDuration(27 * 60 + 30, words)).toBe("1 day 3 h");
    expect(formatDuration(48 * 60, words)).toBe("2 days");
    expect(formatDuration(51 * 60, words)).toBe("2 days 3 h");
  });

  it("never says a time that runs backwards", () => {
    expect(formatDuration(-5, words)).toBe("less than a minute");
    expect(formatDuration(74.9, words)).toBe("1 h 14 min");
  });

  it("counts whole minutes between two moments", () => {
    expect(minutesBetween("2026-12-20T03:10:00Z", "2026-12-20T04:25:00Z")).toBe(75);
    expect(minutesBetween("2026-12-20T03:10:00Z", "2026-12-20T03:10:59Z")).toBe(0);
    expect(minutesBetween("2026-12-20T03:10:00Z", Date.parse("2026-12-20T03:12:30Z"))).toBe(2);
    // The other way round is no time at all, and so is nonsense.
    expect(minutesBetween("2026-12-20T04:25:00Z", "2026-12-20T03:10:00Z")).toBe(0);
    expect(minutesBetween("soon", "2026-12-20T03:10:00Z")).toBe(0);
  });
});
