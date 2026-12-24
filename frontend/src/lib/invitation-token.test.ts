import { describe, expect, it } from "vitest";

import { invitationLink, invitationStore, readInvitationToken } from "./invitation-token";

const TOKEN = "0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c.Zm9vYmFyYmF6cXV4Zm9vYmFyYmF6cXV4Zm9vYmFyYmF6cQ";

describe("readInvitationToken", () => {
  it("reads the token after the #, where no server ever sees it", () => {
    expect(readInvitationToken(`#token=${TOKEN}`, "")).toBe(TOKEN);
  });

  it("also accepts a token after the ?", () => {
    expect(readInvitationToken("", `?token=${TOKEN}`)).toBe(TOKEN);
    expect(readInvitationToken("", `token=${TOKEN}`)).toBe(TOKEN);
  });

  it("prefers the one after the #", () => {
    expect(readInvitationToken("#token=from-hash", "?token=from-query")).toBe("from-hash");
  });

  it("finds nothing in a link without a token, or with one that cannot be real", () => {
    expect(readInvitationToken("", "")).toBeNull();
    expect(readInvitationToken("#token=", "")).toBeNull();
    expect(readInvitationToken("#token=%20%20", "")).toBeNull();
    expect(readInvitationToken("#other=1", "?x=2")).toBeNull();
    expect(readInvitationToken(`#token=${"x".repeat(201)}`, "")).toBeNull();
  });
});

describe("invitationLink", () => {
  it("builds a link that reads back to the same token", () => {
    const link = invitationLink("https://civicdesk.example", TOKEN);
    expect(link.startsWith("https://civicdesk.example/invitation#token=")).toBe(true);
    expect(readInvitationToken(new URL(link).hash, new URL(link).search)).toBe(TOKEN);
    expect(new URL(link).search).toBe("");
  });
});

describe("invitationStore", () => {
  it("keeps the invitation for this tab until it is cleared", () => {
    expect(invitationStore.read()).toBeNull();

    invitationStore.save({ token: TOKEN, email: "nimal@example.gov.lk" });
    expect(invitationStore.read()).toEqual({ token: TOKEN, email: "nimal@example.gov.lk" });

    invitationStore.clear();
    expect(invitationStore.read()).toBeNull();
  });

  it("ignores anything in its place that is not an invitation", () => {
    window.sessionStorage.setItem("civicdesk.invitation", "not json");
    expect(invitationStore.read()).toBeNull();
    window.sessionStorage.setItem("civicdesk.invitation", JSON.stringify({ email: "a@b.lk" }));
    expect(invitationStore.read()).toBeNull();
    window.sessionStorage.setItem("civicdesk.invitation", JSON.stringify({ token: TOKEN, email: 5 }));
    expect(invitationStore.read()).toEqual({ token: TOKEN, email: null });
  });
});
