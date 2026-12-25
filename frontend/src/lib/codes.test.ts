import { describe, expect, it } from "vitest";

import { isValidCode, tidyCode } from "./codes";

describe("tidying a short code while it is typed", () => {
  it("makes capitals and turns spaces into hyphens", () => {
    expect(tidyCode("bor")).toBe("BOR");
    expect(tidyCode("ds polonnaruwa")).toBe("DS-POLONNARUWA");
    expect(tidyCode("centre_kandy")).toBe("CENTRE-KANDY");
  });

  it("drops what can never be part of a code", () => {
    expect(tidyCode("B.O.R!")).toBe("BOR");
    expect(tidyCode("අ-IT")).toBe("IT");
    expect(tidyCode("a--b")).toBe("A-B");
    expect(tidyCode("-it")).toBe("IT");
  });

  it("lets a hyphen stand at the end while the next part is still to come", () => {
    expect(tidyCode("ds-")).toBe("DS-");
  });

  it("stops at twenty characters", () => {
    expect(tidyCode("a".repeat(30))).toHaveLength(20);
  });

  it("gives what the backend accepts, for ordinary typing", () => {
    for (const typed of ["bor", "ds polonnaruwa", "it 2", "Finance"]) {
      expect(isValidCode(tidyCode(typed))).toBe(true);
    }
  });
});

describe("the rule for a short code", () => {
  it("is the backend's: 2 to 20 characters, groups joined by single hyphens, starting with a letter", () => {
    for (const code of ["BOR", "IT", "DS-POLONNARUWA", "A1", "CENTRE-2-KANDY", "A".repeat(20)]) {
      expect(isValidCode(code)).toBe(true);
    }
    for (const code of ["", "B", "1IT", "bor", "DS-", "-DS", "A--B", "A B", "A".repeat(21)]) {
      expect(isValidCode(code)).toBe(false);
    }
  });
});
