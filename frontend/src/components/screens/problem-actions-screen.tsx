"use client";

import Link from "next/link";
import { ListChecks } from "lucide-react";

import { BackLink } from "@/components/detail";
import { ListFrame } from "@/components/lists/list-frame";
import { PageHeader } from "@/components/page-header";
import { ActionBadge } from "@/components/problems/problem-badges";
import { EmptyState } from "@/components/states/empty-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { formatDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useOpenActions } from "@/lib/problems/queries";
import { routes } from "@/lib/routes";

/** Every corrective action still to be done, across all problems: the late ones first. */
export function ProblemActionsScreen() {
  const t = useT();
  const text = t.problems.openActions;
  const { institutionId, can } = useWorkspace();
  const allowed = can("institution.problem.view");
  const actions = useOpenActions(institutionId, allowed);

  if (!allowed) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }
  const rows = actions.data ?? [];

  return (
    <>
      <BackLink href={routes.problems(institutionId)}>{t.problems.detail.back}</BackLink>
      <PageHeader title={text.title} description={text.subtitle} />
      <ListFrame
        label={text.title}
        pending={actions.isPending}
        error={actions.isError && !actions.data ? actions.error : null}
        loadFailedTitle={text.loadFailed}
        onRetry={() => void actions.refetch()}
        retrying={actions.isFetching}
        updating={false}
        empty={
          rows.length > 0 ? null : (
            <EmptyState icon={ListChecks} title={text.emptyTitle}>
              {text.emptyBody}
            </EmptyState>
          )
        }
      >
        <ul className="divide-y">
          {rows.map(({ problem, action }) => (
            <li key={action.id}>
              {/* It leads to the action itself, on the page of its problem. */}
              <Link
                href={`${routes.problem(institutionId, problem.id)}#part-${action.id}`}
                data-testid="open-action"
                className="block space-y-1 px-4 py-3.5 outline-none hover:bg-muted/70 focus-visible:bg-muted/70 focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:ring-inset"
              >
                <span className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
                  <span className="min-w-0 text-sm font-semibold break-words text-pretty">{action.description}</span>
                  <ActionBadge action={action} />
                </span>
                <span className="block text-sm break-words text-muted-foreground">
                  {fill(t.problems.actions.who, {
                    name: action.assignedTo?.displayName ?? t.problems.detail.formerMember,
                    day: formatDay(action.dueOn),
                  })}
                </span>
                <span className="block text-xs break-words text-muted-foreground">
                  {fill(text.forProblem, { number: problem.problemNumber, title: problem.title })}
                </span>
              </Link>
            </li>
          ))}
        </ul>
      </ListFrame>
    </>
  );
}
