"use client";

import type { ReactNode } from "react";
import Link from "next/link";

import { CaseStatusBadge } from "@/components/cases/case-badges";
import type { CaseRef } from "@/lib/api/types";
import { useWorkspace } from "@/lib/institutions/workspace";
import { routes } from "@/lib/routes";

/**
 * A case, named on the page of something that belongs to it: its number, its title and how
 * far it is. A link for those who may open it; `action` is what can be done about the tie.
 */
export function CaseRefRow({ item, action }: { item: CaseRef; action?: ReactNode }) {
  const { institutionId, can } = useWorkspace();
  const title = <span className="text-sm font-medium break-words">{item.title}</span>;
  return (
    <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2" data-testid="case-ref">
      <div className="min-w-0 space-y-1">
        {can("institution.case.report") ? (
          <Link
            href={routes.case(institutionId, item.id)}
            className="rounded-sm underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50"
          >
            {title}
          </Link>
        ) : (
          title
        )}
        <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-muted-foreground">
          <span className="font-mono">{item.caseNumber}</span>
          <CaseStatusBadge status={item.status} />
        </p>
      </div>
      {action}
    </div>
  );
}
