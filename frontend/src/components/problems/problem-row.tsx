"use client";

import Link from "next/link";

import { IncidentIcon } from "@/components/incidents/incident-badges";
import { KnownIssueBadge, ProblemStatusBadge } from "@/components/problems/problem-badges";
import type { Problem } from "@/lib/api/types";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";

/**
 * One problem in the list: what keeps happening, how far it is, and how much hangs on it.
 * A known issue says what to do meanwhile right in the row. The whole row is a link.
 */
export function ProblemRow({ institutionId, item }: { institutionId: string; item: Problem }) {
  const t = useT();
  const text = t.problems.row;
  const counts = [
    item.incidentCount > 0
      ? item.incidentCount === 1
        ? text.oneIncident
        : fill(text.incidents, { count: item.incidentCount })
      : null,
    item.caseCount > 0 ? (item.caseCount === 1 ? text.oneCase : fill(text.cases, { count: item.caseCount })) : null,
    item.openActionCount > 0
      ? item.openActionCount === 1
        ? text.oneAction
        : fill(text.actions, { count: item.openActionCount })
      : null,
  ].filter((count): count is string => count !== null);

  return (
    <Link
      href={routes.problem(institutionId, item.id)}
      data-testid="problem-row"
      className="flex items-start gap-3 px-4 py-3.5 outline-none hover:bg-muted/70 focus-visible:bg-muted/70 focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:ring-inset"
    >
      <span
        aria-hidden="true"
        className="mt-0.5 flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
      >
        <IncidentIcon category={item.category} className="size-[1.15rem]" />
      </span>
      <span className="min-w-0 flex-1 space-y-1">
        <span className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
          <span className="min-w-0 text-sm font-semibold break-words text-pretty">{item.title}</span>
          <span className="flex flex-wrap items-center gap-1.5">
            {item.knownIssue && <KnownIssueBadge />}
            <ProblemStatusBadge status={item.status} />
          </span>
        </span>
        {item.knownIssue && item.workaround && (
          <span className="line-clamp-2 block text-sm break-words">
            {fill(text.meanwhile, { workaround: item.workaround })}
          </span>
        )}
        <span className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
          <span className="font-mono">{item.problemNumber}</span>
          <span aria-hidden="true">·</span>
          <span>{t.problemCategories[item.category] ?? item.category}</span>
          {item.asset && (
            <>
              <span aria-hidden="true">·</span>
              <span className="font-mono">{item.asset.assetNumber}</span>
            </>
          )}
          {counts.map((count) => (
            <span key={count} className="contents">
              <span aria-hidden="true">·</span>
              <span>{count}</span>
            </span>
          ))}
          {item.assignedTo && (
            <>
              <span aria-hidden="true">·</span>
              <span className="break-words">{item.assignedTo.displayName}</span>
            </>
          )}
        </span>
      </span>
    </Link>
  );
}
