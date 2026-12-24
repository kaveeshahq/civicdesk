import { describe, expect, it } from "vitest";

import { ACTIVE_WINDOW_MS, isRecentlyActive, sessionIdleMinutes, sessionSurelyOver } from "./activity";

const MINUTE = 60_000;

describe("isRecentlyActive", () => {
  it("counts someone as present for five minutes after their last sign of life", () => {
    const last = 1_000_000;
    expect(isRecentlyActive(last, last + 1)).toBe(true);
    expect(isRecentlyActive(last, last + ACTIVE_WINDOW_MS - 1)).toBe(true);
    expect(isRecentlyActive(last, last + ACTIVE_WINDOW_MS)).toBe(false);
  });
});

describe("sessionSurelyOver", () => {
  const idle = 30 * MINUTE;

  it("is only true once the backend's own limit has certainly passed", () => {
    const lastRequest = 1_000_000;
    expect(sessionSurelyOver(lastRequest, lastRequest + 29 * MINUTE, idle)).toBe(false);
    expect(sessionSurelyOver(lastRequest, lastRequest + idle, idle)).toBe(false);
    expect(sessionSurelyOver(lastRequest, lastRequest + idle + 10_000, idle)).toBe(false);
    expect(sessionSurelyOver(lastRequest, lastRequest + idle + 16_000, idle)).toBe(true);
  });

  it("is never true before the backend has been asked anything", () => {
    expect(sessionSurelyOver(0, 99 * idle, idle)).toBe(false);
  });
});

describe("sessionIdleMinutes", () => {
  it("uses the configured value, or 30 when it is missing or makes no sense", () => {
    expect(sessionIdleMinutes("45")).toBe(45);
    expect(sessionIdleMinutes(undefined)).toBe(30);
    expect(sessionIdleMinutes("")).toBe(30);
    expect(sessionIdleMinutes("abc")).toBe(30);
    expect(sessionIdleMinutes("0")).toBe(30);
    expect(sessionIdleMinutes("-5")).toBe(30);
  });
});
