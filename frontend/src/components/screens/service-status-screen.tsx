"use client";

import { useRouter } from "next/navigation";
import { CircleCheck, Plus } from "lucide-react";
import { toast } from "sonner";

import { CaseFormSheet } from "@/components/cases/case-form-sheet";
import { IncidentIcon, MajorBadge } from "@/components/incidents/incident-badges";
import { Notice } from "@/components/notice";
import { PageHeader } from "@/components/page-header";
import { EmptyState } from "@/components/states/empty-state";
import { ErrorState } from "@/components/states/error-state";
import { StatusBadge } from "@/components/status-badge";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import type { CurrentIncident } from "@/lib/api/types";
import { formatDateTime } from "@/lib/format";
import { useCurrentIncidents } from "@/lib/incidents/queries";
import { incidentStatusTone, placesOf, standing } from "@/lib/incidents/rules";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useNow } from "@/lib/use-now";
import { usePanel } from "@/lib/use-panel";

/**
 * What is disrupted right now, for every member: what, where and since when. It says so
 * calmly when nothing is wrong, and it is the place to look before reporting a problem.
 */
export function ServiceStatusScreen() {
  const t = useT();
  const text = t.serviceStatus;
  const router = useRouter();
  const { institutionId, institution, can } = useWorkspace();
  const current = useCurrentIncidents(institutionId);
  const reportForm = usePanel<null>();
  const mayReport = can("institution.case.report");
  const known = current.data ?? [];

  const reportButton = mayReport ? (
    <Button variant={known.length > 0 ? "outline" : "default"} onClick={() => reportForm.show(null)}>
      <Plus aria-hidden="true" />
      {text.report}
    </Button>
  ) : undefined;

  return (
    <>
      <PageHeader
        title={text.title}
        description={fill(text.subtitle, { institution: institution?.name ?? "" })}
        actions={reportButton}
      />

      {current.isPending ? (
        <div role="status" aria-label={t.app.loading} className="space-y-3">
          <Skeleton className="h-24 w-full rounded-xl" />
          <Skeleton className="h-24 w-full rounded-xl" />
        </div>
      ) : current.isError && !current.data ? (
        <ErrorState
          title={text.loadFailed}
          error={current.error}
          onRetry={() => void current.refetch()}
          retrying={current.isFetching}
        />
      ) : known.length === 0 ? (
        <section className="rounded-xl border bg-card" data-testid="all-well">
          <EmptyState icon={CircleCheck} title={text.allWellTitle}>
            {text.allWellBody}
          </EmptyState>
        </section>
      ) : (
        <div className="space-y-4">
          <Notice>{text.known}</Notice>
          <ul aria-label={text.list} className="space-y-3">
            {known.map((item) => (
              <li key={item.id}>
                <Disruption item={item} />
              </li>
            ))}
          </ul>
        </div>
      )}

      {mayReport && (
        <CaseFormSheet
          key={reportForm.seq}
          open={reportForm.open}
          onClose={reportForm.hide}
          existing={null}
          onSaved={(saved) => {
            reportForm.hide();
            toast.success(fill(t.cases.form.reported, { number: saved.caseNumber }));
            router.push(routes.case(institutionId, saved.id));
          }}
        />
      )}
    </>
  );
}

function Disruption({ item }: { item: CurrentIncident }) {
  const t = useT();
  const text = t.serviceStatus;
  const now = useNow();
  const places = placesOf(item);

  return (
    <article className="flex items-start gap-3 rounded-xl border bg-card p-4 sm:p-5" data-testid="disruption">
      <span
        aria-hidden="true"
        className="mt-0.5 flex size-10 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
      >
        <IncidentIcon category={item.category} className="size-5" />
      </span>
      <div className="min-w-0 flex-1 space-y-1.5">
        <div className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
          <h2 className="min-w-0 text-base font-semibold break-words text-pretty">{item.title}</h2>
          <p className="flex flex-wrap items-center gap-1.5">
            {item.major && <MajorBadge short />}
            <StatusBadge tone={incidentStatusTone(item.status)}>{text.state[item.status] ?? item.status}</StatusBadge>
          </p>
        </div>
        <p className="text-sm font-medium">{standing(item, now, { ...t.incidents.standing, duration: t.duration })}</p>
        <dl className="grid gap-x-6 gap-y-1 text-sm sm:grid-cols-[auto_1fr]">
          <dt className="text-muted-foreground">{text.where}</dt>
          <dd className="break-words">{places || text.noPlace}</dd>
          <dt className="sr-only">{t.incidents.detail.began}</dt>
          <dd className="text-muted-foreground sm:col-span-2">
            {fill(text.since, { time: formatDateTime(item.startedAt) })}
            {item.restoredAt && (
              <>
                <span aria-hidden="true"> · </span>
                {fill(text.workedAgainAt, { time: formatDateTime(item.restoredAt) })}
              </>
            )}
          </dd>
        </dl>
      </div>
    </article>
  );
}
