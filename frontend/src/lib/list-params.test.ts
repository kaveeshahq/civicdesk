import { describe, expect, it } from "vitest";

import { readChoice, readDay, readId, readPage, readText, shownRange, withListParams } from "./list-params";

describe("reading a list's filters from the address", () => {
  it("takes the page as people count it, and falls back to the first", () => {
    expect(readPage("3")).toBe(3);
    expect(readPage(null)).toBe(1);
    expect(readPage("")).toBe(1);
    expect(readPage("0")).toBe(1);
    expect(readPage("-2")).toBe(1);
    expect(readPage("abc")).toBe(1);
    expect(readPage("999999999")).toBe(1);
  });

  it("accepts only a choice that exists, so a mistyped address means no filter", () => {
    const statuses = ["ACTIVE", "SUSPENDED"] as const;
    expect(readChoice("ACTIVE", statuses)).toBe("ACTIVE");
    expect(readChoice("active", statuses)).toBeNull();
    expect(readChoice("DROP TABLE", statuses)).toBeNull();
    expect(readChoice(null, statuses)).toBeNull();
  });

  it("trims search text and keeps it to a sensible length", () => {
    expect(readText("  finance ")).toBe("finance");
    expect(readText(null)).toBe("");
    expect(readText("x".repeat(500))).toHaveLength(100);
  });

  it("accepts an id only in the shape the backend uses", () => {
    expect(readId("0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c")).toBe("0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c");
    expect(readId("not-an-id")).toBeNull();
    expect(readId("")).toBeNull();
    expect(readId(null)).toBeNull();
  });
});

describe("writing a list's filters to the address", () => {
  it("adds a filter and keeps the others", () => {
    expect(withListParams("/list", "q=fin", { status: "ACTIVE" })).toBe("/list?q=fin&status=ACTIVE");
  });

  it("goes back to the first page when a filter changes", () => {
    expect(withListParams("/list", "q=fin&page=3", { q: "it" })).toBe("/list?q=it");
    expect(withListParams("/list", "page=3", { status: "ACTIVE" })).toBe("/list?status=ACTIVE");
  });

  it("keeps the filters when only the page changes", () => {
    expect(withListParams("/list", "q=fin&page=3", { page: 4 })).toBe("/list?q=fin&page=4");
  });

  it("leaves out what is empty, and page one, to keep the address short", () => {
    expect(withListParams("/list", "q=fin&status=ACTIVE", { q: "", status: null })).toBe("/list");
    expect(withListParams("/list", "q=fin&page=2", { page: 1 })).toBe("/list?q=fin");
    expect(withListParams("/list", "", { q: undefined })).toBe("/list");
  });

  it("writes what was typed safely into the address", () => {
    const href = withListParams("/list", "", { q: "a&b=c d" });
    expect(new URL(href, "http://x").searchParams.get("q")).toBe("a&b=c d");
  });

  it("reads the current address from URLSearchParams as well", () => {
    expect(withListParams("/list", new URLSearchParams("q=fin"), { page: 2 })).toBe("/list?q=fin&page=2");
  });
});

describe("saying how much of a list is on screen", () => {
  it("counts from one, across pages", () => {
    expect(shownRange({ number: 0, size: 20, totalElements: 57 }, 20)).toEqual({ from: 1, to: 20, total: 57 });
    expect(shownRange({ number: 2, size: 20, totalElements: 57 }, 17)).toEqual({ from: 41, to: 57, total: 57 });
  });

  it("says nothing when there is nothing", () => {
    expect(shownRange({ number: 0, size: 20, totalElements: 0 }, 0)).toBeNull();
    expect(shownRange({ number: 5, size: 20, totalElements: 40 }, 0)).toBeNull();
  });
});

describe("reading a day from the address", () => {
  it("takes a real day and drops anything else", () => {
    expect(readDay("2026-12-19")).toBe("2026-12-19");
    expect(readDay("2026-02-31")).toBeNull();
    expect(readDay("yesterday")).toBeNull();
    expect(readDay(null)).toBeNull();
  });
});
