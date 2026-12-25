import { describe, expect, it } from "vitest";

import type { Transfer, TransferPlace } from "@/lib/api/types";
import { en } from "@/lib/messages/en";

import {
  arriveSchema,
  leaveSchema,
  samePlace,
  sendBackSchema,
  transferDetails,
  transferFormValues,
  transferSchema,
} from "./transfer-schema";

const schema = transferSchema(en, true);
const TODAY = "2026-12-20";

const filled = {
  assetId: "",
  itemDescription: "Desktop computer, Dell OptiPlex 3080",
  itemIdentifier: "BOR/INV/2021/0456",
  accessories: "",
  reason: "For repair at the IT unit",
  fromKind: "LOCATION",
  fromLocationId: "loc-1",
  fromPlace: "",
  toKind: "LOCATION",
  toLocationId: "loc-2",
  toPlace: "",
};

type Parser = { safeParse: (values: unknown) => { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } } };

function problems(values: Record<string, string>, using: Parser = schema): Record<string, string> {
  const result = using.safeParse(values);
  if (result.success || !result.error) {
    return {};
  }
  return Object.fromEntries(result.error.issues.map((issue) => [String(issue.path[0]), issue.message]));
}

describe("the form for asking for a transfer", () => {
  it("starts between two of the institution's own locations, with the equipment of its case filled in", () => {
    expect(transferFormValues(null)).toMatchObject({ fromKind: "LOCATION", toKind: "LOCATION", itemDescription: "", reason: "" });
    expect(
      transferFormValues(null, { itemDescription: "Laptop", itemIdentifier: "SN-1", fromLocationId: "loc-1" }),
    ).toMatchObject({ itemDescription: "Laptop", itemIdentifier: "SN-1", fromLocationId: "loc-1", toLocationId: "" });
  });

  it("accepts a journey between two locations, or with one end outside", () => {
    expect(problems(filled)).toEqual({});
    expect(problems({ ...filled, toKind: "OUTSIDE", toLocationId: "", toPlace: "ABC Computers, Colombo 03" })).toEqual({});
    expect(problems({ ...filled, fromKind: "OUTSIDE", fromLocationId: "", fromPlace: "Supplier's warehouse" })).toEqual({});
  });

  it("needs the item in words unless it was picked from the register", () => {
    expect(problems({ ...filled, itemDescription: " " })).toEqual({
      itemDescription: "Say what is being moved, or pick it from the asset register.",
    });
    expect(problems({ ...filled, itemDescription: "", assetId: "asset-1" })).toEqual({});
  });

  it("needs a reason and both ends of the journey", () => {
    expect(problems({ ...filled, reason: "", fromLocationId: "", toKind: "OUTSIDE", toPlace: "" })).toEqual({
      reason: "Say why it is being moved.",
      fromLocationId: "Choose the location.",
      toPlace: "Say where that is.",
    });
  });

  it("refuses a journey with both ends outside, or both ends the same place", () => {
    expect(
      problems({ ...filled, fromKind: "OUTSIDE", fromPlace: "Shop A", toKind: "OUTSIDE", toPlace: "Shop B" }),
    ).toEqual({ toKind: "Both ends are outside. A transfer starts or ends at one of your locations." });
    expect(problems({ ...filled, toLocationId: "loc-1" })).toEqual({
      toLocationId: "It is already there. Choose a different place.",
    });
  });

  it("does not ask about the route once it can no longer be changed", () => {
    const fixed = transferSchema(en, false);
    expect(problems({ ...filled, fromLocationId: "", toLocationId: "" }, fixed)).toEqual({});
  });
});

describe("what is sent for a transfer", () => {
  it("names each end exactly one way", () => {
    const sent = transferDetails(
      schema.parse({ ...filled, toKind: "OUTSIDE", toLocationId: "loc-2", toPlace: "  ABC Computers  ", accessories: " Power cable " }),
    );
    expect(sent).toEqual({
      itemDescription: "Desktop computer, Dell OptiPlex 3080",
      itemIdentifier: "BOR/INV/2021/0456",
      accessories: "Power cable",
      reason: "For repair at the IT unit",
      from: { locationId: "loc-1" },
      to: { place: "ABC Computers" },
      assetId: null,
    });
  });

  it("leaves the number to the register when an asset is named", () => {
    const sent = transferDetails(schema.parse({ ...filled, assetId: "asset-1" }));
    expect(sent).toMatchObject({ assetId: "asset-1", itemIdentifier: null });
  });

  it("sends a fixed route back exactly as it stands", () => {
    const from: TransferPlace = { locationId: "loc-9", code: "X", name: "Kandy Office", outside: false };
    const to: TransferPlace = { locationId: null, code: null, name: "ABC Computers", outside: true };
    const sent = transferDetails(transferSchema(en, false).parse({ ...filled, fromLocationId: "", toLocationId: "" }), { from, to });
    expect(sent.from).toEqual({ locationId: "loc-9" });
    expect(sent.to).toEqual({ place: "ABC Computers" });
    expect(samePlace(to)).toEqual({ place: "ABC Computers" });
  });

  it("fills the form from an existing transfer", () => {
    const existing = {
      itemDescription: "Printer",
      itemIdentifier: null,
      asset: { id: "asset-7", assetNumber: "AST-0007" },
      accessories: "Toner",
      reason: "Service",
      from: { locationId: "loc-1", code: "A", name: "A", outside: false },
      to: { locationId: null, code: null, name: "Print Care Ltd", outside: true },
    } as Transfer;
    expect(transferFormValues(existing)).toEqual({
      assetId: "asset-7",
      itemDescription: "Printer",
      itemIdentifier: "",
      accessories: "Toner",
      reason: "Service",
      fromKind: "LOCATION",
      fromLocationId: "loc-1",
      fromPlace: "",
      toKind: "OUTSIDE",
      toLocationId: "",
      toPlace: "Print Care Ltd",
    });
  });
});

describe("recording that an item left", () => {
  const leaving = leaveSchema(en, TODAY);

  it("needs a day that is not in the future and who handed it over", () => {
    expect(problems({ dispatchedOn: TODAY, handedOverBy: "K. Perera", carriedBy: "", note: "" }, leaving)).toEqual({});
    expect(problems({ dispatchedOn: "2026-12-21", handedOverBy: " ", carriedBy: "", note: "" }, leaving)).toEqual({
      dispatchedOn: "The day it left cannot be in the future.",
      handedOverBy: "Enter who handed it over.",
    });
    expect(problems({ dispatchedOn: "", handedOverBy: "K. Perera", carriedBy: "", note: "" }, leaving)).toEqual({
      dispatchedOn: "Enter the day it left.",
    });
  });
});

describe("recording that an item arrived", () => {
  const arriving = arriveSchema(en, TODAY, "2026-12-18");
  const ok = { receivedOn: "2026-12-19", receivedBy: "N. Silva", handedBackTo: "", note: "" };

  it("takes a day from the day it left until today, and who took it in", () => {
    expect(problems(ok, arriving)).toEqual({});
    expect(problems({ ...ok, receivedOn: "2026-12-18" }, arriving)).toEqual({});
  });

  it("refuses an arrival before the leaving, or in the future", () => {
    expect(problems({ ...ok, receivedOn: "2026-12-17" }, arriving)).toEqual({
      receivedOn: "It cannot arrive before the day it left (18 December 2026).",
    });
    expect(problems({ ...ok, receivedOn: "2026-12-21", receivedBy: "" }, arriving)).toEqual({
      receivedOn: "The day it arrived cannot be in the future.",
      receivedBy: "Enter who took it in.",
    });
  });
});

describe("sending an item back", () => {
  it("needs only a reason", () => {
    expect(problems({ reason: "Repair finished", accessories: "" }, sendBackSchema(en))).toEqual({});
    expect(problems({ reason: "", accessories: "" }, sendBackSchema(en))).toEqual({ reason: "Say why it is going back." });
  });
});
