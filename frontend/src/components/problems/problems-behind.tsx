"use client";

import Link from "next/link";

import { DetailCard } from "@/components/detail";
import { KnownIssueBadge, ProblemStatusBadge } from "@/components/problems/problem-badges";
import { Button } from "@/components/ui/button";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useProblemsBehind } from "@/lib/problems/queries";
import { routes } from "@/lib/routes";

/**
 * The problems behind an incident or a case, on its page, for IT staff: the cause that is
 * being worked on, and what to do meanwhile if that is known. Shown only when there is one.
 */
export function ProblemsBehind({ kind, id }: { kind: "incident" | "case"; id: string }) {
  const t = useT();
  const text = t.problems.behind;
  const { institutionId, can } = useWorkspace();
  const allowed = can("institution.problem.view");
  const found = useProblemsBehind(institutionId, kind, id, allowed);
  const problems = found.data ?? [];

  if (!allowed || found.isPending || (problems.length === 0 && !found.isError)) {
    return null;
  }
  return (
    <DetailCard title={text.title} count={problems.length} testId="problems-behind">
      {found.isError && problems.length === 0 ? (
        <p role="alert" className="flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
          {text.loadFailed}
          <Button variant="outline" size="sm" className="h-8" onClick={() => void found.refetch()}>
            {t.common.tryAgain}
          </Button>
        </p>
      ) : (
        <ul className="space-y-4">
          {problems.map((problem) => (
            <li key={problem.id} className="space-y-1" data-testid="problem-ref">
              <p className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
                <Link
                  href={routes.problem(institutionId, problem.id)}
                  className="min-w-0 rounded-sm text-sm font-medium break-words underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50"
                >
                  {problem.title}
                </Link>
                <span className="flex flex-wrap items-center gap-1.5">
                  {problem.knownIssue && <KnownIssueBadge />}
                  <ProblemStatusBadge status={problem.status} />
                </span>
              </p>
              {problem.workaround && (
                <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">
                  {fill(t.problems.row.meanwhile, { workaround: problem.workaround })}
                </p>
              )}
              <p className="font-mono text-xs text-muted-foreground">{problem.problemNumber}</p>
            </li>
          ))}
        </ul>
      )}
    </DetailCard>
  );
}
