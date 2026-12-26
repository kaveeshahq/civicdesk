"use client";

import type { ReactNode } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Plus, Repeat } from "lucide-react";
import { toast } from "sonner";

import { AssetNumber } from "@/components/assets/asset-number";
import { BackLink } from "@/components/detail";
import { IncidentIcon } from "@/components/incidents/incident-badges";
import { PageHeader } from "@/components/page-header";
import { ProblemStatusBadge } from "@/components/problems/problem-badges";
import { ProblemFormSheet } from "@/components/problems/problem-form-sheet";
import { EmptyState } from "@/components/states/empty-state";
import { ErrorState } from "@/components/states/error-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import type { ProblemRef } from "@/lib/api/types";
import { formatDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useProblemCandidates } from "@/lib/problems/queries";
import { startFromAsset, startFromPlace, type ProblemStart } from "@/lib/problems/rules";
import { routes } from "@/lib/routes";
import { usePanel } from "@/lib/use-panel";

/**
 * Where trouble repeats: equipment that case after case names, and places where one kind of
 * incident keeps happening. Each line can become a problem with everything filled in, or
 * says which problem already looks at it. Nothing here is stored: it is worked out afresh.
 */
export function ProblemRepeatsScreen() {
  const t = useT();
  const text = t.problems.repeats;
  const router = useRouter();
  const { institutionId, can } = useWorkspace();
  const allowed = can("institution.problem.view");
  const canManage = can("institution.problem.manage");
  const found = useProblemCandidates(institutionId, allowed);
  const form = usePanel<ProblemStart>();

  if (!allowed) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }
  const data = found.data;
  const nothing = data !== undefined && data.assets.length === 0 && data.incidents.length === 0;

  const write = (start: ProblemStart, what: string) =>
    canManage ? (
      <Button
        size="sm"
        variant="outline"
        className="h-8"
        aria-label={fill(text.writeFor, { what })}
        onClick={() => form.show(start)}
      >
        <Plus aria-hidden="true" />
        {text.write}
      </Button>
    ) : null;

  return (
    <>
      <BackLink href={routes.problems(institutionId)}>{t.problems.detail.back}</BackLink>
      <PageHeader
        title={text.title}
        description={
          data
            ? fill(text.subtitle, { threshold: data.threshold, since: formatDay(data.since) })
            : undefined
        }
      />

      {found.isPending ? (
        <div role="status" aria-label={t.app.loading} className="space-y-3">
          <Skeleton className="h-24 w-full rounded-xl" />
          <Skeleton className="h-24 w-full rounded-xl" />
        </div>
      ) : !data ? (
        <ErrorState
          title={text.loadFailed}
          error={found.error}
          onRetry={() => void found.refetch()}
          retrying={found.isFetching}
        />
      ) : nothing ? (
        <section className="rounded-xl border bg-card">
          <EmptyState icon={Repeat} title={text.emptyTitle}>
            {text.emptyBody}
          </EmptyState>
        </section>
      ) : (
        <div className="space-y-8">
          {data.assets.length > 0 && (
            <Group title={text.assets}>
              {data.assets.map((line) => {
                const name = line.asset.description?.trim() || line.asset.assetNumber;
                return (
                  <Line
                    key={line.asset.id}
                    icon={<IncidentIcon category="HARDWARE" className="size-[1.15rem]" />}
                    title={name}
                    meta={
                      <>
                        <AssetNumber asset={line.asset} />
                        <span aria-hidden="true"> · </span>
                        {fill(text.assetLine, { count: line.caseCount })}
                      </>
                    }
                    problems={line.problems}
                    action={write(startFromAsset(line, text), name)}
                  >
                    {line.cases.map((item) => (
                      <li key={item.id}>
                        <Link
                          href={routes.case(institutionId, item.id)}
                          className="rounded-sm underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50"
                        >
                          <span className="font-mono text-xs">{item.caseNumber}</span>
                          <span aria-hidden="true"> · </span>
                          {item.title}
                        </Link>
                      </li>
                    ))}
                  </Line>
                );
              })}
            </Group>
          )}

          {data.incidents.length > 0 && (
            <Group title={text.incidents}>
              {data.incidents.map((line) => {
                const name = fill(text.kindAt, {
                  kind: t.incidentCategories[line.category] ?? line.category,
                  place: line.location.name,
                });
                return (
                  <Line
                    key={`${line.category}-${line.location.id}`}
                    icon={<IncidentIcon category={line.category} className="size-[1.15rem]" />}
                    title={name}
                    meta={fill(text.placeLine, { count: line.incidentCount })}
                    problems={line.problems}
                    action={write(startFromPlace(line, text, t.incidentCategories), name)}
                  >
                    {line.incidents.map((item) => (
                      <li key={item.id}>
                        <Link
                          href={routes.incident(institutionId, item.id)}
                          className="rounded-sm underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50"
                        >
                          <span className="font-mono text-xs">{item.incidentNumber}</span>
                          <span aria-hidden="true"> · </span>
                          {item.title}
                        </Link>
                      </li>
                    ))}
                  </Line>
                );
              })}
            </Group>
          )}
        </div>
      )}

      {canManage && (
        <ProblemFormSheet
          key={form.seq}
          open={form.open}
          onClose={form.hide}
          existing={null}
          start={form.target}
          onSaved={(saved) => {
            form.hide();
            toast.success(fill(t.problems.form.recorded, { number: saved.problemNumber }));
            router.push(routes.problem(institutionId, saved.id));
          }}
        />
      )}
    </>
  );
}

function Group({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="space-y-3">
      <h2 className="text-base font-semibold">{title}</h2>
      <ul className="space-y-3">{children}</ul>
    </section>
  );
}

/** One thing that keeps having trouble: what it is, how often, what it was, and who asks why. */
function Line({
  icon,
  title,
  meta,
  problems,
  action,
  children,
}: {
  icon: ReactNode;
  title: string;
  meta: ReactNode;
  problems: readonly ProblemRef[];
  /** Offered only while nobody has asked why yet. */
  action: ReactNode;
  /** The cases or incidents it was. */
  children: ReactNode;
}) {
  const t = useT();
  const text = t.problems.repeats;
  const { institutionId } = useWorkspace();
  return (
    <li className="rounded-xl border bg-card p-4 sm:p-5" data-testid="repeat-line">
      <div className="flex items-start gap-3">
        <span
          aria-hidden="true"
          className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
        >
          {icon}
        </span>
        <div className="min-w-0 flex-1 space-y-2">
          <div className="flex flex-wrap items-start justify-between gap-x-4 gap-y-2">
            <div className="min-w-0 space-y-0.5">
              <h3 className="text-sm font-semibold break-words">{title}</h3>
              <p className="text-sm text-muted-foreground">{meta}</p>
            </div>
            {problems.length === 0 && action}
          </div>
          {problems.length > 0 && (
            <div className="rounded-lg border bg-muted/40 px-3 py-2.5" data-testid="repeat-problems">
              <p className="text-xs font-medium text-muted-foreground">{text.already}</p>
              <ul className="mt-1 space-y-1.5">
                {problems.map((problem) => (
                  <li key={problem.id} className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm">
                    <Link
                      href={routes.problem(institutionId, problem.id)}
                      className="min-w-0 rounded-sm font-medium break-words underline underline-offset-4 outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
                    >
                      <span className="font-mono">{problem.problemNumber}</span>
                      <span aria-hidden="true"> · </span>
                      {problem.title}
                    </Link>
                    <ProblemStatusBadge status={problem.status} />
                  </li>
                ))}
              </ul>
            </div>
          )}
          <details className="text-sm">
            <summary className="w-fit cursor-pointer rounded-sm font-medium text-muted-foreground outline-none hover:text-foreground focus-visible:ring-3 focus-visible:ring-ring/50">
              {text.show}
            </summary>
            <ul className="mt-2 space-y-1.5 break-words">{children}</ul>
          </details>
        </div>
      </div>
    </li>
  );
}
