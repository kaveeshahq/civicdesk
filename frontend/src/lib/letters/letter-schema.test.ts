import { describe, expect, it } from "vitest";

import type { Letter } from "@/lib/api/types";
import { en } from "@/lib/messages/en";

import { letterDetails, letterFormValues, letterSchema, sendSchema, SUBJECT_MAX } from "./letter-schema";

const TODAY = "2026-12-20";
const schema = letterSchema(en, TODAY);

const incoming = {
  direction: "INCOMING",
  subject: "Request to repair a desktop computer",
  referenceNumber: "",
  correspondent: "Polonnaruwa Rehabilitation Centre",
  letterDate: "2026-12-15",
  receivedOn: "2026-12-18",
  deliveryMethod: "POST",
  summary: "",
};

const outgoing = { ...incoming, direction: "OUTGOING", referenceNumber: "BOR/IT/2026/118", receivedOn: "", deliveryMethod: "" };

type Parser = { safeParse: (values: unknown) => { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } } };

function problems(values: Record<string, string | null>, using: Parser = schema): Record<string, string> {
  const result = using.safeParse(values);
  if (result.success || !result.error) {
    return {};
  }
  return Object.fromEntries(result.error.issues.map((issue) => [String(issue.path[0]), issue.message]));
}

describe("the form for entering a letter", () => {
  it("starts with the way unanswered, dated today and received today", () => {
    expect(letterFormValues(null, TODAY)).toMatchObject({ direction: "", letterDate: TODAY, receivedOn: TODAY, subject: "" });
  });

  it("asks which way the letter went before anything else can be right", () => {
    expect(problems({ ...incoming, direction: "" })).toMatchObject({
      direction: "Choose whether the letter came in or is going out.",
    });
  });

  it("accepts a letter that came in, with or without a reference number", () => {
    expect(problems(incoming)).toEqual({});
    expect(problems({ ...incoming, referenceNumber: "PRC/ADM/44" })).toEqual({});
  });

  it("needs the day a received letter arrived, and keeps both days out of the future", () => {
    expect(problems({ ...incoming, receivedOn: "" })).toEqual({ receivedOn: "Enter the day the letter arrived." });
    expect(problems({ ...incoming, receivedOn: "2026-12-21" })).toEqual({
      receivedOn: "The day it arrived cannot be in the future.",
    });
    expect(problems({ ...incoming, letterDate: "2026-12-25" })).toEqual({
      letterDate: "A letter that was received cannot be dated in the future.",
    });
  });

  it("needs a reference number on a letter going out, which may be dated ahead", () => {
    expect(problems(outgoing)).toEqual({});
    expect(problems({ ...outgoing, letterDate: "2026-12-28" })).toEqual({});
    expect(problems({ ...outgoing, referenceNumber: "  " })).toEqual({
      referenceNumber: "Enter the reference number of the letter. An outgoing letter always has one.",
    });
  });

  it("asks for the subject, the correspondent and the date in its own words", () => {
    expect(problems({ ...incoming, subject: " ", correspondent: "", letterDate: "" })).toEqual({
      subject: "Enter the subject of the letter.",
      correspondent: "Say who the letter is from or to.",
      letterDate: "Enter the date written on the letter.",
    });
    expect(problems({ ...incoming, subject: "x".repeat(SUBJECT_MAX + 1) }).subject).toContain(String(SUBJECT_MAX));
  });
});

describe("what is sent for a letter", () => {
  it("trims, and sends nothing for what was left empty", () => {
    expect(letterDetails(schema.parse({ ...incoming, subject: "  Repair  ", summary: "  " }))).toEqual({
      direction: "INCOMING",
      referenceNumber: null,
      subject: "Repair",
      letterDate: "2026-12-15",
      correspondent: "Polonnaruwa Rehabilitation Centre",
      receivedOn: "2026-12-18",
      deliveryMethod: "POST",
      summary: null,
    });
  });

  it("drops the day of arrival and the way it came for a letter going out", () => {
    const sent = letterDetails(schema.parse({ ...outgoing, receivedOn: "2026-12-18", deliveryMethod: "POST" }));
    expect(sent).toMatchObject({ direction: "OUTGOING", receivedOn: null, deliveryMethod: null });
  });

  it("fills the form from an existing entry", () => {
    const existing = {
      direction: "OUTGOING",
      subject: "Reply",
      referenceNumber: "BOR/IT/1",
      correspondent: "Ministry",
      letterDate: "2026-12-10",
      receivedOn: null,
      deliveryMethod: null,
      summary: null,
    } as Letter;
    expect(letterFormValues(existing, TODAY)).toEqual({
      direction: "OUTGOING",
      subject: "Reply",
      referenceNumber: "BOR/IT/1",
      correspondent: "Ministry",
      letterDate: "2026-12-10",
      receivedOn: "",
      deliveryMethod: "",
      summary: "",
    });
  });
});

describe("recording that a letter was sent", () => {
  const sending = sendSchema(en, TODAY, "2026-12-15");

  it("takes a day between the date on the letter and today, and a way of sending", () => {
    expect(problems({ sentOn: "2026-12-15", deliveryMethod: "BY_HAND" }, sending)).toEqual({});
    expect(problems({ sentOn: TODAY, deliveryMethod: "POST" }, sending)).toEqual({});
  });

  it("refuses a day in the future or before the date on the letter", () => {
    expect(problems({ sentOn: "2026-12-21", deliveryMethod: "POST" }, sending)).toEqual({
      sentOn: "The day it was sent cannot be in the future.",
    });
    expect(problems({ sentOn: "2026-12-14", deliveryMethod: "POST" }, sending)).toEqual({
      sentOn: "A letter cannot be sent before the date written on it (15 December 2026).",
    });
  });

  it("asks for both answers", () => {
    expect(problems({ sentOn: "", deliveryMethod: "" }, sending)).toEqual({
      sentOn: "Enter the day the letter was sent.",
      deliveryMethod: "Choose how the letter was sent.",
    });
  });
});
