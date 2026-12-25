import { describe, expect, it } from "vitest";

import { keyDay, letterActions, letterSortParam, letterStatusTone, letterViewQuery, statusesIn } from "./rules";

describe("the quick views of the register", () => {
  it("ask the backend for exactly what they are called", () => {
    expect(letterViewQuery("all")).toEqual({});
    expect(letterViewQuery("incoming")).toEqual({ direction: "INCOMING" });
    expect(letterViewQuery("outgoing")).toEqual({ direction: "OUTGOING" });
    expect(letterViewQuery("toSend")).toEqual({ status: "PREPARED" });
  });

  it("offer only the statuses that can occur in them", () => {
    expect(statusesIn("incoming")).toEqual(["RECEIVED", "WITHDRAWN"]);
    expect(statusesIn("outgoing")).toEqual(["PREPARED", "SENT", "WITHDRAWN"]);
    expect(statusesIn("toSend")).toEqual([]);
    expect(statusesIn("all")).toHaveLength(4);
  });

  it("order by the day of entry unless asked for the date on the letter", () => {
    expect(letterSortParam("newest")).toBe("createdAt,desc");
    expect(letterSortParam("dated")).toBe("letterDate,desc");
    expect(letterSortParam("datedOldest")).toBe("letterDate,asc");
  });
});

describe("what can be done to an entry", () => {
  it("offers sending only for an outgoing letter that has not left", () => {
    expect(letterActions({ direction: "OUTGOING", status: "PREPARED" }, true)).toMatchObject({
      send: true,
      correctSending: false,
      correct: true,
      withdraw: true,
      link: true,
      files: true,
    });
    expect(letterActions({ direction: "OUTGOING", status: "SENT" }, true)).toMatchObject({
      send: false,
      correctSending: true,
    });
    expect(letterActions({ direction: "INCOMING", status: "RECEIVED" }, true)).toMatchObject({
      send: false,
      correctSending: false,
      correct: true,
    });
  });

  it("offers nothing on a withdrawn entry, and nothing to someone who only reads", () => {
    const nothing = { correct: false, send: false, correctSending: false, withdraw: false, link: false, files: false };
    expect(letterActions({ direction: "OUTGOING", status: "WITHDRAWN" }, true)).toEqual(nothing);
    expect(letterActions({ direction: "OUTGOING", status: "PREPARED" }, false)).toEqual(nothing);
  });
});

describe("how an entry is shown", () => {
  it("marks a letter still to be sent as needing attention", () => {
    expect(letterStatusTone("PREPARED")).toBe("warning");
    expect(letterStatusTone("SENT")).toBe("success");
    expect(letterStatusTone("RECEIVED")).toBe("info");
    expect(letterStatusTone("WITHDRAWN")).toBe("neutral");
  });

  it("names the day that matters: when it came in, or when it went out", () => {
    expect(keyDay({ direction: "INCOMING", receivedOn: "2026-12-18", sentOn: null })).toEqual({
      kind: "received",
      day: "2026-12-18",
    });
    expect(keyDay({ direction: "OUTGOING", receivedOn: null, sentOn: "2026-12-20" })).toEqual({
      kind: "sent",
      day: "2026-12-20",
    });
    expect(keyDay({ direction: "OUTGOING", receivedOn: null, sentOn: null })).toBeNull();
  });
});
