"use client";

import Link from "next/link";

import { IncidentIcon, IncidentStatusBadge, MajorBadge, SeverityBadge } from "@/components/incidents/incident-badges";
import type { Incident } from "@/lib/api/types";
import { formatDateTime } from "@/lib/format";
import { placesOf, standing } from "@/lib/incidents/rules";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useNow } from "@/lib/use-now";

/**
 * One incident in the list: what is wrong, how things stand and where. The whole row is a
 * link to the incident.
 */
export function IncidentRow({ institutionId, item }: { institutionId: string; item: Incident }) {
  const t = useT();
  const text = t.incidents;
  const now = useNow();
  const places = placesOf(item);

  return (
    <Link
      href={routes.incident(institutionId, item.id)}
      data-testid="incident-row"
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
            {item.major && <MajorBadge short />}
            <SeverityBadge severity={item.severity} />
            <IncidentStatusBadge status={item.status} />
          </span>
        </span>
        <span className="block text-sm break-words text-muted-foreground">
          {standing(item, now, { ...text.standing, duration: t.duration })}
          <span aria-hidden="true"> · </span>
          {places || text.noPlace}
        </span>
        <span className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
          <span className="font-mono">{item.incidentNumber}</span>
          <span aria-hidden="true">·</span>
          <span>{t.incidentCategories[item.category] ?? item.category}</span>
          <span aria-hidden="true">·</span>
          <span>{fill(text.row.since, { time: formatDateTime(item.startedAt) })}</span>
          {item.caseCount > 0 && (
            <>
              <span aria-hidden="true">·</span>
              <span>{item.caseCount === 1 ? text.row.oneCase : fill(text.row.cases, { count: item.caseCount })}</span>
            </>
          )}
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
