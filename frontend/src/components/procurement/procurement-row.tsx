"use client";

import Link from "next/link";

import { ProcurementIcon, ProcurementStatusBadge, YourTurnBadge } from "@/components/procurement/procurement-badges";
import { StatusBadge } from "@/components/status-badge";
import type { ProcurementRequest } from "@/lib/api/types";
import { formatDay, formatRupees, todayAsDay } from "@/lib/format";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { isLate, standing } from "@/lib/procurement/rules";
import { routes } from "@/lib/routes";
import { useNow } from "@/lib/use-now";

/**
 * One request in the list: what is wanted, how things stand and for whom. The whole row is
 * a link to the request. When it is this person's turn to decide, the row says so.
 */
export function ProcurementRow({ institutionId, item }: { institutionId: string; item: ProcurementRequest }) {
  const t = useT();
  const text = t.procurement;
  const now = useNow();
  const today = now > 0 ? todayAsDay(new Date(now)) : "";

  return (
    <Link
      href={routes.procurementRequest(institutionId, item.id)}
      data-testid="procurement-row"
      className="flex items-start gap-3 px-4 py-3.5 outline-none hover:bg-muted/70 focus-visible:bg-muted/70 focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:ring-inset"
    >
      <span
        aria-hidden="true"
        className="mt-0.5 flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
      >
        <ProcurementIcon kind={item.kind} className="size-[1.15rem]" />
      </span>
      <span className="min-w-0 flex-1 space-y-1">
        <span className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
          <span className="min-w-0 text-sm font-semibold break-words text-pretty">{item.title}</span>
          <span className="flex flex-wrap items-center gap-1.5">
            {item.canDecide && <YourTurnBadge />}
            {isLate(item, today) && <StatusBadge tone="warning">{text.late}</StatusBadge>}
            <ProcurementStatusBadge status={item.status} />
          </span>
        </span>
        <span className="block text-sm break-words text-muted-foreground">
          {standing(item, today, text.standing, (day) => formatDay(day))}
        </span>
        <span className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
          <span className="font-mono">{item.requestNumber}</span>
          <span aria-hidden="true">·</span>
          <span>{t.procurementKinds[item.kind] ?? item.kind}</span>
          {item.department && (
            <>
              <span aria-hidden="true">·</span>
              <span className="break-words">{fill(text.row.for, { department: item.department.name })}</span>
            </>
          )}
          {item.items.length > 0 && (
            <>
              <span aria-hidden="true">·</span>
              <span className="tabular-nums">{formatRupees(item.estimatedTotal)}</span>
            </>
          )}
          {item.requestedBy && (
            <>
              <span aria-hidden="true">·</span>
              <span className="break-words">{fill(text.row.by, { name: item.requestedBy.displayName })}</span>
            </>
          )}
          {item.neededBy && (
            <>
              <span aria-hidden="true">·</span>
              <span>{fill(text.row.neededBy, { day: formatDay(item.neededBy) })}</span>
            </>
          )}
        </span>
      </span>
    </Link>
  );
}
