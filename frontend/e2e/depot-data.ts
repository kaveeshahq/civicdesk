import type { Browser, Page } from "@playwright/test";

import { callApi, signInFromStart } from "./helpers";
import type { Seed } from "./seed";
import { dayFromToday } from "./watch-data";

/**
 * Requests at the stages the seed does not hold, made through the API: for tests that are
 * about how the screens look and behave, not about clicking these together. They are for
 * the department without a manager, so that the administrator alone can take them on.
 */
export interface Buying {
  /** A draft with three quotations: the dearer one recommended with a reason, one withdrawn. */
  gathering: Made;
  /** A draft that asks for nothing yet. */
  empty: Made;
  /** Waits for the final approval, with a recommended quotation: the administrator's turn. */
  deciding: Made;
  /** Waits for the final approval and has no quotation, so it cannot be given. */
  blocked: Made;
  /** Arrived: one of its two pieces is in the asset register. */
  arrived: Made;
  /** The supplier of the cheapest quotation of `gathering`, which is not the recommended one. */
  cheapest: string;
  /** The supplier whose quotation is recommended, on `gathering` and `deciding`. */
  recommended: string;
}

export interface Made {
  id: string;
  number: string;
  title: string;
}

/**
 * @param page a page on which the IT Officer of the procurement institution is signed in
 * @param word tells the requests of one test file from those of another
 */
export async function prepareBuying(page: Page, browser: Browser, seed: Seed, word: string): Promise<Buying> {
  const depot = seed.depot;
  const requests = `/institutions/${depot.institution.id}/procurement-requests`;
  const recommended = depot.supplier;
  const cheapest = "Singer Business Solutions";

  const write = async (title: string, items: { description: string; quantity: number; estimatedUnitPrice: number }[]) => {
    const made = await callApi<{ id: string; requestNumber: string }>(page, "POST", requests, {
      kind: "EQUIPMENT",
      title,
      justification: "The cashier's counter cannot print receipts since the old printers failed.",
      departmentId: depot.finance.id,
      neededBy: dayFromToday(40),
      items,
    });
    return { id: made.id, number: made.requestNumber, title };
  };
  const quotation = (id: string, supplier: string, amount: number) =>
    callApi<{ id: string }>(page, "POST", `${requests}/${id}/quotations`, {
      supplier,
      quotedOn: dayFromToday(-4),
      amount,
      validUntil: dayFromToday(40),
      note: supplier === recommended ? "Includes delivery and a two-year warranty." : null,
    });
  /** Two quotations, the dearer of them recommended, with the reason that needs. */
  const quoted = async (id: string) => {
    const dearer = await quotation(id, recommended, 81500);
    await quotation(id, cheapest, 78000);
    await callApi(page, "PUT", `${requests}/${id}/quotations/${dearer.id}/recommendation`, {
      reason: "They service the printers we already have, and deliver within the week.",
    });
  };
  const handIn = (id: string) => callApi(page, "POST", `${requests}/${id}/status`, { status: "SUBMITTED" });
  const printers = [{ description: "Thermal receipt printer", quantity: 2, estimatedUnitPrice: 38500 }];

  const gathering = await write(`Receipt printers for the cashier (${word}, ${seed.tag})`, [
    ...printers,
    { description: "Paper rolls, box of 50", quantity: 4, estimatedUnitPrice: 2250.5 },
  ]);
  await quoted(gathering.id);
  const mistaken = await quotation(gathering.id, "Abans PLC", 7900);
  await callApi(page, "POST", `${requests}/${gathering.id}/quotations/${mistaken.id}/withdraw`, {
    reason: "A zero was left off the amount.",
  });

  const empty = await write(`Something for the cashier, to be worked out (${word}, ${seed.tag})`, []);

  const deciding = await write(`Cash drawer for the cashier (${word}, ${seed.tag})`, [
    { description: "Cash drawer with lock", quantity: 1, estimatedUnitPrice: 24000 },
  ]);
  await quoted(deciding.id);
  await handIn(deciding.id);

  const blocked = await write(`Counting machine for the cashier (${word}, ${seed.tag})`, [
    { description: "Note counting machine", quantity: 1, estimatedUnitPrice: 68000 },
  ]);
  await handIn(blocked.id);

  const arrived = await write(`Barcode readers for the cashier (${word}, ${seed.tag})`, [
    { description: "Barcode reader", quantity: 2, estimatedUnitPrice: 14500 },
  ]);
  await quoted(arrived.id);
  await handIn(arrived.id);

  // Nobody in Finance can decide, so the administrator gives both approvals.
  const context = await browser.newContext();
  try {
    const theirs = await context.newPage();
    await signInFromStart(theirs, depot.admin.email);
    const approve = (id: string) => callApi(theirs, "POST", `${requests}/${id}/approve`, {});
    await approve(deciding.id);
    await approve(blocked.id);
    await approve(arrived.id);
    await approve(arrived.id);
  } finally {
    await context.close();
  }

  await callApi(page, "POST", `${requests}/${arrived.id}/order`, {
    orderReference: `FD/PO/${seed.tag}/${word}`,
    orderedOn: dayFromToday(-3),
    expectedOn: dayFromToday(-1),
  });
  await callApi(page, "POST", `${requests}/${arrived.id}/receipt`, {
    receivedOn: dayFromToday(-1),
    reference: "LC/DN/5512",
  });
  await callApi(page, "POST", `${requests}/${arrived.id}/assets`, {
    lineNumber: 1,
    category: "SCANNER",
    locationId: depot.headOffice.id,
    description: `Honeywell barcode reader (${word}, ${seed.tag})`,
    serialNumber: `SN-BCR-${seed.tag}-${word}`,
  });

  return { gathering, empty, deciding, blocked, arrived, cheapest, recommended };
}
