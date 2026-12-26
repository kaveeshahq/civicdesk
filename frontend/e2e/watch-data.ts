import type { Page } from "@playwright/test";

import { callApi } from "./helpers";
import type { Seed } from "./seed";

/**
 * Things going on at the institution of the incident and problem tests, made through the
 * API by the IT Officer signed in on the page: for tests that are about how the screens
 * look and behave, not about clicking these together.
 */
export interface Ongoing {
  /** Being looked into: critical, major, at both offices, with the switch at fault and a case. */
  outage: { id: string; number: string; title: string };
  /** Working again with a workaround. */
  eased: { id: string; number: string; title: string };
  /** A known issue about the switch whose cause is known, with one action to do and one done. */
  problem: { id: string; number: string; title: string };
  action: string;
}

/** A day some days from today, as the backend writes days. In Sri Lanka's time, like the backend. */
export function dayFromToday(days: number): string {
  const today = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Colombo" }).format(new Date());
  const [year, month, date] = today.split("-").map(Number);
  return new Date(Date.UTC(year, month - 1, date + days)).toISOString().slice(0, 10);
}

export async function prepareOngoing(page: Page, seed: Seed, word: string): Promise<Ongoing> {
  const watch = seed.watch;
  const api = `/institutions/${watch.institution.id}`;
  const post = <T>(path: string, body: unknown) => callApi<T>(page, "POST", `${api}${path}`, body);
  interface MadeIncident {
    id: string;
    incidentNumber: string;
  }
  interface MadeProblem {
    id: string;
    problemNumber: string;
  }

  const outageTitle = `The file server cannot be reached (${word}, ${seed.tag})`;
  const outage = await post<MadeIncident>("/incidents", {
    title: outageTitle,
    description: "Shared drives and the payroll system are both down. The switch in Matara shows no link.",
    category: "SERVER",
    severity: "CRITICAL",
    major: true,
    startedAt: new Date(Date.now() - 95 * 60_000).toISOString(),
    locationIds: [watch.headOffice.id, watch.branch.id],
    assetId: watch.switch.id,
  });
  await post(`/incidents/${outage.id}/status`, { status: "INVESTIGATING" });
  await post(`/incidents/${outage.id}/updates`, { text: "The supplier was called. An engineer is coming this afternoon." });
  // A case is part of one incident at a time: whichever of the three is still free.
  for (const reported of watch.switchCases) {
    const part = await page.request.get(`/api/v1${api}/cases/${reported.id}/incident`);
    if (part.status() === 204) {
      await callApi(page, "PUT", `${api}/incidents/${outage.id}/cases/${reported.id}`);
      break;
    }
  }

  const easedTitle = `Email is delayed by an hour (${word}, ${seed.tag})`;
  const eased = await post<MadeIncident>("/incidents", {
    title: easedTitle,
    description: easedTitle,
    category: "EMAIL",
    severity: "MEDIUM",
    startedAt: new Date(Date.now() - 26 * 3_600_000).toISOString(),
    locationIds: [watch.headOffice.id],
  });
  await post(`/incidents/${eased.id}/status`, {
    status: "MITIGATED",
    note: "Urgent letters go by fax until the mail server is replaced.",
  });

  const problemTitle = `The switch at Matara fails when it gets hot (${word}, ${seed.tag})`;
  const problem = await post<MadeProblem>("/problems", {
    title: problemTitle,
    description: "It has failed on most afternoons since October.",
    category: "HARDWARE",
    assetId: watch.switch.id,
    workaround: "Switch it off for ten minutes, then on again.",
    knownIssue: true,
    incidentIds: [outage.id],
  });
  await post(`/problems/${problem.id}/status`, {
    status: "IDENTIFIED",
    rootCause: "The rack has no ventilation, so the power supply overheats.",
  });
  const action = "Fit a fan in the rack";
  await post(`/problems/${problem.id}/actions`, {
    description: action,
    assignedTo: watch.secondOfficerMembershipId,
    dueOn: dayFromToday(10),
  });
  const done = await post<{ id: string }>(`/problems/${problem.id}/actions`, {
    description: "Ask the supplier for a quotation",
    assignedTo: watch.secondOfficerMembershipId,
    dueOn: dayFromToday(3),
  });
  await post(`/problems/${problem.id}/actions/${done.id}/complete`, { note: "The quotation arrived." });

  return {
    outage: { id: outage.id, number: outage.incidentNumber, title: outageTitle },
    eased: { id: eased.id, number: eased.incidentNumber, title: easedTitle },
    problem: { id: problem.id, number: problem.problemNumber, title: problemTitle },
    action,
  };
}
