import { describe, expect, it } from "vitest";

import { mentionIn } from "./mentions";

describe("the number a history note starts with", () => {
  it("is found for an entry about a letter", () => {
    expect(mentionIn("LETTER_LINKED", "IN-2026-0007 (PRC/ADM/44): Request to repair a desktop")).toEqual({
      number: "IN-2026-0007",
      rest: " (PRC/ADM/44): Request to repair a desktop",
    });
    expect(mentionIn("LETTER_SENT", "OUT-2026-0012: Reply. Sent on 2026-12-20")?.number).toBe("OUT-2026-0012");
  });

  it("is found for an entry about a transfer", () => {
    expect(mentionIn("TRANSFER_DISPATCHED", "TR-2026-0015: Desktop computer. Dispatched on 2026-12-18")).toEqual({
      number: "TR-2026-0015",
      rest: ": Desktop computer. Dispatched on 2026-12-18",
    });
    expect(mentionIn("TRANSFER_LINKED", "TR-2026-10231: Printer")?.number).toBe("TR-2026-10231");
  });

  it("finds the incident a case was told about", () => {
    expect(mentionIn("INCIDENT_LINKED", "INC-2026-0003: Network down at Kandy")).toEqual({
      number: "INC-2026-0003",
      rest: ": Network down at Kandy",
    });
    expect(mentionIn("INCIDENT_RESOLVED", "INC-2026-0003: Network down. Resolved. “Switch replaced”")?.number).toBe(
      "INC-2026-0003",
    );
    expect(mentionIn("INCIDENT_LINKED", "TR-2026-0015: Desktop")).toBeNull();
  });

  it("is not looked for anywhere else", () => {
    // A comment that quotes a number stays as it was written.
    expect(mentionIn("COMMENT", "TR-2026-0015 has left")).toBeNull();
    expect(mentionIn("STATUS_CHANGED", "Followed the transfer.")).toBeNull();
    // Only at the very start, and only the kind the entry is about.
    expect(mentionIn("LETTER_LINKED", "See IN-2026-0007")).toBeNull();
    expect(mentionIn("LETTER_LINKED", "TR-2026-0015: Desktop")).toBeNull();
    expect(mentionIn("TRANSFER_LINKED", null)).toBeNull();
  });
});
