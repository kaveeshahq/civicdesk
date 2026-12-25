import { describe, expect, it } from "vitest";

import { en } from "@/lib/messages/en";

import { describeHistoryEntry } from "./record-history";

const entry = (over: object) => ({
  id: "h1",
  type: "SENT",
  actor: { membershipId: "m1", displayName: "Nimal Silva" },
  occurredAt: "2026-12-20T05:00:00Z",
  note: null,
  ...over,
});

describe("one entry of a letter's or a transfer's history", () => {
  it("is a sentence that names who did it", () => {
    expect(describeHistoryEntry(entry({}), en.letters.history)).toEqual({
      sentence: "Nimal Silva recorded that it was sent",
      note: null,
    });
    expect(describeHistoryEntry(entry({ type: "RETURN_REQUESTED" }), en.transfers.history).sentence).toBe(
      "Nimal Silva asked for the item to be sent back",
    );
  });

  it("keeps what was written along with it, without stray spaces", () => {
    expect(describeHistoryEntry(entry({ type: "WITHDRAWN", note: "  Entered twice.  " }), en.letters.history).note).toBe(
      "Entered twice.",
    );
    expect(describeHistoryEntry(entry({ note: "   " }), en.letters.history).note).toBeNull();
  });

  it("copes with somebody who has left and with a kind of entry it does not know", () => {
    expect(describeHistoryEntry(entry({ actor: null }), en.letters.history).sentence).toBe(
      "A former member recorded that it was sent",
    );
    expect(describeHistoryEntry(entry({ type: "SOMETHING_NEW" }), en.transfers.history).sentence).toBe(
      "Nimal Silva updated this transfer",
    );
  });
});
