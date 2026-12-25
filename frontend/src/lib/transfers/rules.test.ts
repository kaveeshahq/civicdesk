import { describe, expect, it } from "vitest";

import type { Transfer, TransferPlace, TransferRef, Whereabouts } from "@/lib/api/types";
import { formatDay } from "@/lib/format";
import { en } from "@/lib/messages/en";

import {
  returnAmong,
  routeFixed,
  standingReturn,
  transferActions,
  transferStatusTone,
  transferSteps,
  transferViewStatus,
  whereabouts,
} from "./rules";

const centre: TransferPlace = { locationId: "loc-1", code: "PRC", name: "Polonnaruwa Centre", outside: false };
const office: TransferPlace = { locationId: "loc-2", code: "HO", name: "Head Office", outside: false };
const ref = (status: TransferRef["status"]): TransferRef => ({ id: "t2", transferNumber: "TR-2026-0021", status });

function transfer(over: Partial<Transfer> = {}): Transfer {
  return {
    id: "t1",
    transferNumber: "TR-2026-0015",
    status: "REQUESTED",
    itemDescription: "Desktop computer",
    itemIdentifier: null,
    asset: null,
    accessories: null,
    reason: "For repair",
    from: centre,
    to: office,
    requestedBy: null,
    dispatch: null,
    receipt: null,
    closedReason: null,
    linkedCase: null,
    returnOf: null,
    returnTransfer: null,
    whereabouts: null,
    fileCount: 0,
    version: 0,
    createdAt: "2026-12-17T04:30:00Z",
    updatedAt: "2026-12-17T04:30:00Z",
    ...over,
  };
}

const left = { dispatchedOn: "2026-12-18", handedOverBy: "K. Perera", carriedBy: "S. Bandara (driver)", note: null };
const arrived = { receivedOn: "2026-12-19", receivedBy: "N. Silva", handedBackTo: null, note: null };

describe("the quick views of the transfers", () => {
  it("each show one stage, and the first shows everything", () => {
    expect(transferViewStatus("all")).toBeNull();
    expect(transferViewStatus("waiting")).toBe("REQUESTED");
    expect(transferViewStatus("onTheWay")).toBe("DISPATCHED");
    expect(transferViewStatus("arrived")).toBe("RECEIVED");
  });

  it("mark what is still waiting to leave as needing attention", () => {
    expect(transferStatusTone("REQUESTED")).toBe("warning");
    expect(transferStatusTone("DISPATCHED")).toBe("info");
    expect(transferStatusTone("RECEIVED")).toBe("success");
    expect(transferStatusTone("CANCELLED")).toBe("neutral");
  });
});

describe("what can be done to a transfer", () => {
  it("offers leaving and cancelling while the item has not left", () => {
    expect(transferActions(transfer(), true)).toMatchObject({
      leave: true,
      arrive: false,
      sendBack: false,
      cancel: true,
      withdraw: true,
      correct: true,
      correctLeaving: false,
    });
  });

  it("offers arriving once it is on the way, and no cancelling any more", () => {
    expect(transferActions(transfer({ status: "DISPATCHED", dispatch: left }), true)).toMatchObject({
      leave: false,
      arrive: true,
      cancel: false,
      correctLeaving: true,
      correctArriving: false,
      withdraw: true,
    });
  });

  it("offers sending back once it has arrived, once at a time", () => {
    const there = transfer({ status: "RECEIVED", dispatch: left, receipt: arrived });
    expect(transferActions(there, true)).toMatchObject({ sendBack: true, correctArriving: true, handBack: false });
    expect(transferActions({ ...there, returnTransfer: ref("REQUESTED") }, true)).toMatchObject({ sendBack: false });
    // A return that was called off no longer counts.
    expect(transferActions({ ...there, returnTransfer: ref("CANCELLED") }, true)).toMatchObject({ sendBack: true });
    expect(transferActions({ ...there, returnTransfer: ref("WITHDRAWN") }, true)).toMatchObject({ sendBack: true });
  });

  it("does not send a return back again, and asks who it was handed back to", () => {
    const back = transfer({ status: "RECEIVED", dispatch: left, receipt: arrived, returnOf: ref("RECEIVED") });
    expect(transferActions(back, true)).toMatchObject({ sendBack: false, handBack: true });
    const handed = { ...back, receipt: { ...arrived, handedBackTo: "A. Fernando" } };
    expect(transferActions(handed, true)).toMatchObject({ handBack: false });
  });

  it("keeps a transfer from being withdrawn while its return stands, and says which one", () => {
    const there = transfer({ status: "RECEIVED", dispatch: left, receipt: arrived, returnTransfer: ref("DISPATCHED") });
    const may = transferActions(there, true);
    expect(may.withdraw).toBe(false);
    expect(may.withdrawBlockedBy?.transferNumber).toBe("TR-2026-0021");
    expect(standingReturn({ returnTransfer: ref("WITHDRAWN") })).toBeNull();
  });

  it("offers nothing on a closed transfer, and nothing to someone who only reads", () => {
    for (const may of [
      transferActions(transfer({ status: "CANCELLED" }), true),
      transferActions(transfer({ status: "WITHDRAWN" }), true),
      transferActions(transfer(), false),
    ]) {
      expect(Object.values(may).every((value) => value === false || value === null)).toBe(true);
    }
  });
});

describe("what can no longer be changed", () => {
  it("is the route, once the item has left, and always on a return", () => {
    expect(routeFixed(transfer())).toBeNull();
    expect(routeFixed(transfer({ status: "DISPATCHED" }))).toBe("left");
    expect(routeFixed(transfer({ status: "RECEIVED" }))).toBe("left");
    expect(routeFixed(transfer({ returnOf: ref("RECEIVED") }))).toBe("return");
  });
});

describe("the line of steps", () => {
  it("shows how far the transfer is, with the days that are known", () => {
    expect(transferSteps(transfer())).toEqual([
      { key: "asked", state: "current", day: null },
      { key: "left", state: "upcoming", day: null },
      { key: "arrived", state: "upcoming", day: null },
    ]);
    expect(transferSteps(transfer({ status: "DISPATCHED", dispatch: left }))).toEqual([
      { key: "asked", state: "done", day: null },
      { key: "left", state: "current", day: "2026-12-18" },
      { key: "arrived", state: "upcoming", day: null },
    ]);
    expect(transferSteps(transfer({ status: "RECEIVED", dispatch: left, receipt: arrived }))?.map((step) => step.state)).toEqual([
      "done",
      "done",
      "done",
    ]);
  });

  it("calls the last step of a return arriving back, and has no steps for a closed transfer", () => {
    expect(transferSteps(transfer({ returnOf: ref("RECEIVED") }))?.[2].key).toBe("arrivedBack");
    expect(transferSteps(transfer({ status: "CANCELLED" }))).toBeNull();
    expect(transferSteps(transfer({ status: "WITHDRAWN" }))).toBeNull();
  });
});

describe("saying where the item is", () => {
  const words = en.transfers.where;
  const where = (state: Whereabouts["state"], over: Partial<Whereabouts> = {}): Whereabouts => ({
    state,
    place: null,
    heldBy: null,
    since: null,
    summary: "The backend's own sentence.",
    ...over,
  });
  const say = (over: Partial<Transfer>) => whereabouts(transfer(over), words, formatDay);

  it("says it has not left yet", () => {
    expect(say({ whereabouts: where("AT_ORIGIN", { place: centre }) })).toBe(
      "Still at Polonnaruwa Centre. It has not left yet.",
    );
    expect(say({ status: "CANCELLED", whereabouts: where("AT_ORIGIN", { place: centre }) })).toBe(
      "At Polonnaruwa Centre. This transfer was cancelled before the item left.",
    );
  });

  it("says it is on the way, since when, and with whom if that is known", () => {
    expect(say({ status: "DISPATCHED", whereabouts: where("IN_TRANSIT", { since: "2026-12-18", heldBy: "S. Bandara (driver)" }) })).toBe(
      "On its way from Polonnaruwa Centre to Head Office since 18 December 2026. Carried by S. Bandara (driver).",
    );
    expect(say({ status: "DISPATCHED", whereabouts: where("IN_TRANSIT", { since: "2026-12-18" }) })).toBe(
      "On its way from Polonnaruwa Centre to Head Office since 18 December 2026.",
    );
  });

  it("says where it arrived and who has it", () => {
    expect(say({ status: "RECEIVED", whereabouts: where("AT_DESTINATION", { place: office, since: "2026-12-19", heldBy: "N. Silva" }) })).toBe(
      "At Head Office since 19 December 2026. With N. Silva.",
    );
  });

  it("follows the item on its way back and when it is back", () => {
    expect(say({ status: "RECEIVED", whereabouts: where("RETURNING", { since: "2026-12-22", heldBy: "S. Bandara" }) })).toBe(
      "On its way back to Polonnaruwa Centre since 22 December 2026. Carried by S. Bandara.",
    );
    expect(say({ status: "RECEIVED", whereabouts: where("RETURNED", { place: centre, since: "2026-12-23", heldBy: "A. Fernando" }) })).toBe(
      "Back at Polonnaruwa Centre since 23 December 2026. With A. Fernando.",
    );
  });

  it("says a withdrawn transfer tells nothing, and falls back to the backend's sentence for a state it does not know", () => {
    expect(say({ status: "WITHDRAWN", whereabouts: null })).toBe(words.withdrawn);
    expect(say({ whereabouts: where("SOMEWHERE_NEW" as Whereabouts["state"]) })).toBe("The backend's own sentence.");
  });
});

describe("finding the return of a transfer among the transfers of a case", () => {
  it("finds the one that stands, not one that was called off", () => {
    const first = { id: "t1", returnOf: null, status: "RECEIVED" as const };
    const calledOff = { id: "t2", returnOf: { ...ref("CANCELLED"), id: "t1" }, status: "CANCELLED" as const };
    const standing = { id: "t3", returnOf: { ...ref("REQUESTED"), id: "t1" }, status: "REQUESTED" as const };
    expect(returnAmong(first, [first, calledOff, standing])).toBe(standing);
    expect(returnAmong(first, [first, calledOff])).toBeNull();
  });
});
