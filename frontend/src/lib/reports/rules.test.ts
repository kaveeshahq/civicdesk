import { describe, expect, it } from "vitest";

import {
  addDays,
  chartRows,
  formatAmountShort,
  formatCount,
  formatDays,
  lineName,
  nameLines,
  nothingToDraw,
  periodDays,
  periodProblem,
  REPORT_TAKES,
  reportsFor,
  seesWholeInstitution,
  share,
  splitField,
  splitsFor,
} from "@/lib/reports/rules";

const can = (...permissions: string[]) => (permission: string) => permissions.includes(permission);

describe("reportsFor", () => {
  it("gives every report to someone who sees every case and the whole register", () => {
    expect(reportsFor(can("institution.report.view", "institution.case.view-all", "institution.asset.view"))).toEqual([
      "cases",
      "repair-turnaround",
      "breakdowns",
      "workload",
      "assets",
      "maintenance",
    ]);
  });

  it("gives an asset manager the two reports about the register", () => {
    expect(reportsFor(can("institution.report.view", "institution.asset.view"))).toEqual(["assets", "maintenance"]);
  });

  it("gives a department manager what is about their department, without workload and maintenance", () => {
    expect(
      reportsFor(can("institution.report.view", "institution.case.view-department", "institution.asset.view-department")),
    ).toEqual(["cases", "repair-turnaround", "breakdowns", "assets"]);
  });

  it("gives nothing without the permission to see reports, whatever else someone may see", () => {
    expect(reportsFor(can("institution.case.view-all", "institution.asset.view"))).toEqual([]);
    expect(reportsFor(can())).toEqual([]);
  });

  it("gives nothing to someone who may see reports but no records", () => {
    expect(reportsFor(can("institution.report.view"))).toEqual([]);
  });
});

describe("seesWholeInstitution", () => {
  it("goes by cases for the reports about cases", () => {
    const officer = can("institution.case.view-all");
    const manager = can("institution.case.view-department", "institution.asset.view-department");
    expect(seesWholeInstitution("cases", officer)).toBe(true);
    expect(seesWholeInstitution("breakdowns", officer)).toBe(true);
    expect(seesWholeInstitution("cases", manager)).toBe(false);
    expect(seesWholeInstitution("repair-turnaround", manager)).toBe(false);
  });

  it("goes by the register for the reports about assets", () => {
    expect(seesWholeInstitution("assets", can("institution.asset.view"))).toBe(true);
    expect(seesWholeInstitution("maintenance", can("institution.asset.view"))).toBe(true);
    expect(seesWholeInstitution("assets", can("institution.asset.view-department"))).toBe(false);
    // Seeing every case says nothing about the register.
    expect(seesWholeInstitution("assets", can("institution.case.view-all"))).toBe(false);
  });
});

describe("what a report takes", () => {
  it("has no period for the register and no narrowing for the workload", () => {
    expect(REPORT_TAKES.assets).toEqual({ period: false, units: true });
    expect(REPORT_TAKES.workload).toEqual({ period: true, units: false });
    expect(REPORT_TAKES.cases).toEqual({ period: true, units: true });
  });
});

describe("addDays", () => {
  it("moves across months and years", () => {
    expect(addDays("2026-12-27", 5)).toBe("2027-01-01");
    expect(addDays("2026-03-01", -1)).toBe("2026-02-28");
    expect(addDays("2028-03-01", -1)).toBe("2028-02-29");
    expect(addDays("2026-12-27", 0)).toBe("2026-12-27");
  });
});

describe("periodDays", () => {
  const today = "2026-12-27";
  const none = { from: null, to: null };

  it("sends nothing for the last 30 days: that is what the backend counts by itself", () => {
    expect(periodDays("30d", none, today)).toEqual({});
  });

  it("counts both ends of the last 90 days", () => {
    expect(periodDays("90d", none, today)).toEqual({ from: "2026-09-29", to: today });
  });

  it("starts this year on 1 January", () => {
    expect(periodDays("year", none, today)).toEqual({ from: "2026-01-01", to: today });
  });

  it("makes the last 12 months 365 days, which the backend still takes", () => {
    const days = periodDays("12m", none, today);
    expect(days).toEqual({ from: "2025-12-28", to: today });
    expect(periodProblem(days.from ?? null, days.to ?? null, today)).toBeNull();
  });

  it("passes on the days chosen by hand, and only those that were chosen", () => {
    expect(periodDays("own", { from: "2026-11-01", to: "2026-11-30" }, today)).toEqual({
      from: "2026-11-01",
      to: "2026-11-30",
    });
    expect(periodDays("own", { from: "2026-11-01", to: null }, today)).toEqual({ from: "2026-11-01" });
    expect(periodDays("own", none, today)).toEqual({});
  });

  it("ignores days in the address when a quick choice is made", () => {
    expect(periodDays("90d", { from: "2020-01-01", to: "2020-01-02" }, today).from).toBe("2026-09-29");
  });
});

describe("periodProblem", () => {
  const today = "2026-12-27";

  it("finds nothing wrong with a period of one day or of a whole leap year", () => {
    expect(periodProblem("2026-12-01", "2026-12-01", today)).toBeNull();
    expect(periodProblem("2025-12-27", "2026-12-27", today)).toBeNull();
  });

  it("says when the last day is before the first", () => {
    expect(periodProblem("2026-12-02", "2026-12-01", today)).toBe("order");
  });

  it("says when the period is longer than 366 days", () => {
    expect(periodProblem("2025-12-26", "2026-12-27", today)).toBe("too-long");
  });

  it("ends an open period today", () => {
    expect(periodProblem("2026-12-01", null, today)).toBeNull();
    expect(periodProblem("2027-01-05", null, today)).toBe("order");
    expect(periodProblem("2025-01-01", null, today)).toBe("too-long");
  });

  it("has nothing to say when only the last day is given, or neither", () => {
    expect(periodProblem(null, "2026-06-30", today)).toBeNull();
    expect(periodProblem(null, null, today)).toBeNull();
  });
});

describe("splits", () => {
  const whole = { department: null, location: null };
  const unit = { id: "u1", code: "REC", name: "Records Branch" };

  it("offers every split of a report that is not narrowed", () => {
    expect(splitsFor("cases", whole)).toEqual(["type", "category", "priority", "department", "location"]);
    expect(splitsFor("maintenance", whole)).toEqual(["kind", "category", "department", "location"]);
  });

  it("drops the split a report is already narrowed to", () => {
    expect(splitsFor("cases", { department: unit, location: null })).toEqual(["type", "category", "priority", "location"]);
    expect(splitsFor("assets", { department: unit, location: unit })).toEqual(["status", "category", "condition"]);
    expect(splitsFor("breakdowns", { department: null, location: unit })).toEqual(["category", "department"]);
  });

  it("knows which part of the report a split is read from", () => {
    expect(splitField("category")).toBe("byCategory");
    expect(splitField("department")).toBe("byDepartment");
  });
});

describe("chartRows", () => {
  const words = { none: "No department", others: (count: number) => `All others (${count})` };
  const lines = (count: number) =>
    Array.from({ length: count }, (_, index) => ({ key: `k${index}`, name: `Line ${index}`, opened: count - index, closed: 1 }));

  it("keeps the order of the report and names the line that has no name", () => {
    const rows = chartRows(
      [
        { key: "d1", name: "Administration", count: 4 },
        { key: null, name: null, count: 1 },
      ],
      (line) => [line.count],
      words,
    );
    expect(rows).toEqual([
      { id: "d1", name: "Administration", values: [4] },
      { id: "none-1", name: "No department", values: [1] },
    ]);
  });

  it("draws every line when they fit", () => {
    expect(chartRows(lines(10), (line) => [line.opened, line.closed], words)).toHaveLength(10);
  });

  it("adds up what does not fit into one last row, series by series", () => {
    const rows = chartRows(lines(13), (line) => [line.opened, line.closed], words);
    expect(rows).toHaveLength(10);
    // Lines 9 to 12 opened 4, 3, 2 and 1, and closed one each.
    expect(rows[9]).toEqual({ id: "others", name: "All others (4)", values: [10, 4], gathered: 4 });
    expect(rows[8].name).toBe("Line 8");
  });

  it("can be told how many rows fit", () => {
    expect(chartRows(lines(5), (line) => [line.opened], words, 3).map((row) => row.name)).toEqual([
      "Line 0",
      "Line 1",
      "All others (3)",
    ]);
  });

  it("makes no rows from no lines", () => {
    expect(chartRows([], () => [0], words)).toEqual([]);
  });
});

describe("nameLines", () => {
  it("leaves a name that fits on one line", () => {
    expect(nameLines("Head Office", 14)).toEqual(["Head Office"]);
  });

  it("breaks a long name between words", () => {
    expect(nameLines("Kandy District Office", 14)).toEqual(["Kandy District", "Office"]);
    expect(nameLines("Ends within 30 days", 13)).toEqual(["Ends within", "30 days"]);
  });

  it("cuts the second line short when even two lines are not enough", () => {
    expect(nameLines("Polonnaruwa Rehabilitation Centre for Youth", 14)).toEqual(["Polonnaruwa", "Rehabilitatio\u2026"]);
  });

  it("cuts a single word that is too long for a line", () => {
    expect(nameLines("Telecommunications", 10)).toEqual(["Telecommu\u2026"]);
  });
});

describe("nothingToDraw", () => {
  it("is true without rows and when every number is zero", () => {
    expect(nothingToDraw([])).toBe(true);
    expect(nothingToDraw([{ id: "a", name: "A", values: [0, 0] }])).toBe(true);
  });

  it("is false as soon as one number is not zero", () => {
    expect(nothingToDraw([{ id: "a", name: "A", values: [0, 0] }, { id: "b", name: "B", values: [0, 2] }])).toBe(false);
  });
});

describe("figures", () => {
  const words = { day: "day", days: "days", none: "\u2013" };

  it("names a line, or says what the line without a name is", () => {
    expect(lineName({ key: "PRINTER", name: "Printer" }, "Not recorded")).toBe("Printer");
    expect(lineName({ key: null, name: null }, "Not recorded")).toBe("Not recorded");
  });

  it("prefers this app's own word for a line it has a word for", () => {
    const labels = { SERVICE_REQUEST: "Request for help" };
    expect(lineName({ key: "SERVICE_REQUEST", name: "Service request" }, "Not recorded", labels)).toBe("Request for help");
    expect(lineName({ key: "EQUIPMENT_REPAIR", name: "Equipment repair" }, "Not recorded", labels)).toBe("Equipment repair");
    expect(lineName({ key: null, name: null }, "Not recorded", labels)).toBe("Not recorded");
    const rows = chartRows([{ key: "SERVICE_REQUEST", name: "Service request", count: 2 }], (line) => [line.count], {
      none: "Not recorded",
      others: () => "",
      labels,
    });
    expect(rows[0].name).toBe("Request for help");
  });

  it("writes whole numbers with separators", () => {
    expect(formatCount(12480)).toBe("12,480");
    expect(formatCount(0)).toBe("0");
  });

  it("writes days with one decimal at most", () => {
    expect(formatDays(4.5, words)).toBe("4.5 days");
    expect(formatDays(5, words)).toBe("5 days");
    expect(formatDays(1, words)).toBe("1 day");
    expect(formatDays(0, words)).toBe("0 days");
    expect(formatDays(0.5, words)).toBe("0.5 days");
  });

  it("writes a dash, not a zero, for a time that does not exist", () => {
    expect(formatDays(null, words)).toBe("\u2013");
    expect(formatDays(undefined, words)).toBe("\u2013");
  });

  it("shortens money for the end of a bar", () => {
    expect(formatAmountShort(1_250_000)).toBe("Rs. 1.3M");
    expect(formatAmountShort(125_000)).toBe("Rs. 125K");
    expect(formatAmountShort(950)).toBe("Rs. 950");
    expect(formatAmountShort(0)).toBe("Rs. 0");
  });

  it("gives a share in whole percent, and nothing of nothing", () => {
    expect(share(1, 3)).toBe("33%");
    expect(share(3, 3)).toBe("100%");
    expect(share(0, 0)).toBe("");
  });
});
