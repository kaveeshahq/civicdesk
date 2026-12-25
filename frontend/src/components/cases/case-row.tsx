"use client";

import Link from "next/link";
import { LifeBuoy, Wrench } from "lucide-react";

import { CasePriorityBadge, CaseStatusBadge } from "@/components/cases/case-badges";
import { Skeleton } from "@/components/ui/skeleton";
import type { Case } from "@/lib/api/types";
import { isFinished } from "@/lib/cases/rules";
import { formatDateTime, timeAgo } from "@/lib/format";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useNow } from "@/lib/use-now";

/**
 * One case in a list: what it is about, how far it is, and who has it. The whole row is a
 * link to the case.
 */
export function CaseRow({
  institutionId,
  item,
  showPeople,
}: {
  institutionId: string;
  item: Case;
  /** Who reported it and who has it. Left out for someone who only sees their own cases. */
  showPeople: boolean;
}) {
  const t = useT();
  const text = t.cases.row;
  const now = useNow();
  const Icon = item.type === "EQUIPMENT_REPAIR" ? Wrench : LifeBuoy;

  const facts: string[] = [t.caseCategories[item.category] ?? item.category];
  if (showPeople && item.reportedBy) {
    facts.push(fill(text.reportedBy, { name: item.reportedBy.displayName }));
  }
  if (showPeople && item.department) {
    facts.push(item.department.name);
  }
  if (item.assignedTo) {
    facts.push(fill(text.assignedTo, { name: item.assignedTo.displayName }));
  } else if (!isFinished(item.status)) {
    facts.push(text.unassigned);
  }

  return (
    <Link
      href={routes.case(institutionId, item.id)}
      data-testid="case-row"
      className="flex items-start gap-3 px-4 py-3.5 outline-none hover:bg-muted/70 focus-visible:bg-muted/70 focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:ring-inset"
    >
      <span
        aria-hidden="true"
        title={t.caseTypes[item.type]}
        className="mt-0.5 flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
      >
        <Icon className="size-[1.15rem]" />
      </span>
      <span className="min-w-0 flex-1 space-y-1">
        <span className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
          <span className="min-w-0 text-sm font-semibold break-words text-pretty">{item.title}</span>
          <span className="flex shrink-0 flex-wrap items-center gap-1.5">
            <CasePriorityBadge priority={item.priority} />
            <CaseStatusBadge status={item.status} />
          </span>
        </span>
        <span className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
          <span className="font-mono">{item.caseNumber}</span>
          <span className="sr-only">{t.caseTypes[item.type]}</span>
          {facts.map((fact) => (
            <span key={fact} className="contents">
              <span aria-hidden="true">·</span>
              <span>{fact}</span>
            </span>
          ))}
          {now > 0 && (
            <>
              <span aria-hidden="true">·</span>
              <time dateTime={item.createdAt} title={formatDateTime(item.createdAt)}>
                {fill(text.reported, { when: timeAgo(item.createdAt, new Date(now), t.time.justNow) })}
              </time>
            </>
          )}
        </span>
      </span>
    </Link>
  );
}

/** Grey bars in the shape of a case, shown while the real ones load. */
export function CaseRowSkeleton() {
  return (
    <div className="flex items-start gap-3 px-4 py-3.5" aria-hidden="true">
      <Skeleton className="size-9 shrink-0 rounded-lg" />
      <div className="flex-1 space-y-2 py-0.5">
        <Skeleton className="h-4 w-3/5" />
        <Skeleton className="h-3 w-2/5" />
      </div>
      <Skeleton className="hidden h-5 w-20 rounded-full sm:block" />
    </div>
  );
}
