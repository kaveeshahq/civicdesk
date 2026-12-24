import { describe, expect, it } from "vitest";

import type { MyInstitution } from "@/lib/api/types";

import { institutionToOpen, lastInstitution, rememberInstitution } from "./last-used";

const institution = (id: string, status: MyInstitution["status"] = "ACTIVE"): MyInstitution => ({
  id,
  code: id.toUpperCase(),
  name: `Institution ${id}`,
  status,
});

describe("institutionToOpen", () => {
  it("goes straight into the only institution", () => {
    expect(institutionToOpen([institution("a")], null)).toBe("a");
  });

  it("goes back to the one used last time", () => {
    expect(institutionToOpen([institution("a"), institution("b")], "b")).toBe("b");
  });

  it("lets the person choose when there are several and none was used before", () => {
    expect(institutionToOpen([institution("a"), institution("b")], null)).toBeNull();
  });

  it("lets the person choose when the one used last time is gone or cannot be opened", () => {
    expect(institutionToOpen([institution("a"), institution("b")], "gone")).toBeNull();
    expect(institutionToOpen([institution("a"), institution("b", "SUSPENDED")], "b")).toBeNull();
  });

  it("does not walk into an institution that cannot be opened", () => {
    expect(institutionToOpen([institution("a", "PENDING")], null)).toBeNull();
    expect(institutionToOpen([institution("a", "PENDING")], "a")).toBeNull();
  });

  it("has nowhere to go for someone with no institution", () => {
    expect(institutionToOpen([], "a")).toBeNull();
  });
});

describe("remembering the last institution", () => {
  it("keeps it across visits", () => {
    expect(lastInstitution()).toBeNull();
    rememberInstitution("abc");
    expect(lastInstitution()).toBe("abc");
  });
});
