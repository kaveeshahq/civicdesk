import { describe, expect, it } from "vitest";

import type { NotificationSubject } from "@/lib/api/types";

import { notificationHref } from "./links";

const subject = (type: NotificationSubject["type"], partId: string | null = null): NotificationSubject => ({
  type,
  id: "rec-1",
  reference: "X-2026-0001",
  partId,
});

describe("notificationHref", () => {
  it.each([
    ["CASE", "/i/abc/cases/rec-1"],
    ["TRANSFER", "/i/abc/transfers/rec-1"],
    ["INCIDENT", "/i/abc/incidents/rec-1"],
    ["PROBLEM", "/i/abc/problems/rec-1"],
    ["PROCUREMENT_REQUEST", "/i/abc/procurement/rec-1"],
    ["ASSET", "/i/abc/assets/rec-1"],
  ] as const)("leads a %s notification to its record", (type, href) => {
    expect(notificationHref("abc", subject(type))).toBe(href);
  });

  it("points at the part of the record it is about", () => {
    expect(notificationHref("abc", subject("PROBLEM", "action-9"))).toBe("/i/abc/problems/rec-1#part-action-9");
  });

  it("falls back to the inbox for a kind of record it does not know yet", () => {
    const unknown = { ...subject("CASE"), type: "SOMETHING_NEW" } as unknown as NotificationSubject;
    expect(notificationHref("abc", unknown)).toBe("/i/abc/notifications");
  });
});
