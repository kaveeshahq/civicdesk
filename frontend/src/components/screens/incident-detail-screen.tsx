"use client";

import { useState } from "react";
import { useParams } from "next/navigation";
import { Ban, CircleCheck, Pencil, RotateCcw, UserPlus, type LucideIcon } from "lucide-react";
import { toast } from "sonner";
import { cn } from "cn";

import { AssetNumber } from "@/components/assets/asset-number";
import { ConfirmDialog, type ConfirmWords } from "@/components/confirm-dialog";
import { BackLink, DetailCard, DetailSkeleton, Fact } from "@/components/detail";
import { IncidentIcon, IncidentStatusBadge, MajorBadge, SeverityBadge } from "@/components/incidents/incident-badges";
import { IncidentCases } from "@/components/incidents/incident-cases";
import { IncidentFormSheet } from "@/components/incidents/incident-form-sheet";
import { RestoreSheet } from "@/components/incidents/restore-sheet";
import { RowActions, type RowAction } from "@/components/lists/row-actions";
import { Notice } from "@/components/notice";
import { ProblemsBehind } from "@/components/problems/problems-behind";
import { ResponsibleDialog } from "@/components/responsible-dialog";
import { ErrorState } from "@/components/states/error-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { Timeline } from "@/components/timeline";
import { Button } from "@/components/ui/button";
import { Spinner } from "@/components/ui/spinner";
import { isApiError } from "@/lib/api/client";
import { describeError } from "@/lib/api/error-messages";
import type { Incident } from "@/lib/api/types";
import { formatDateTime } from "@/lib/format";
import {
  useAddIncidentUpdate,
  useAssignIncident,
  useIncident,
  useIncidentCases,
  useIncidentTimeline,
  useMoveIncident,
  useWithdrawIncident,
} from "@/lib/incidents/queries";
import {
  canChange,
  canWithdraw,
  incidentMoves,
  isGoingOn,
  moreAbout,
  standing,
  workaroundOf,
  type IncidentMove,
} from "@/lib/incidents/rules";
import { NOTE_MAX, UPDATE_MAX, WITHDRAW_MAX } from "@/lib/incidents/schema";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { useNow } from "@/lib/use-now";
import { usePanel } from "@/lib/use-panel";

/** One incident: how things stand, what happened so far, its cases, and the next step. */
export function IncidentDetailScreen() {
  const t = useT();
  const text = t.incidents.detail;
  const { incidentId } = useParams<{ incidentId: string }>();
  const { institutionId, can } = useWorkspace();
  const allowed = can("institution.incident.view");
  const found = useIncident(institutionId, incidentId, allowed);

  if (!allowed) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }

  const back = <BackLink href={routes.incidents(institutionId)}>{text.back}</BackLink>;

  if (found.isPending) {
    return (
      <>
        {back}
        <DetailSkeleton />
      </>
    );
  }
  if (!found.data) {
    const missing = isApiError(found.error) && [400, 404].includes(found.error.status);
    return (
      <>
        {back}
        <ErrorState
          error={found.error}
          title={missing ? text.notFoundTitle : undefined}
          message={missing ? text.notFoundBody : undefined}
          onRetry={missing ? undefined : () => void found.refetch()}
          retrying={found.isFetching}
        />
      </>
    );
  }
  return (
    <>
      {back}
      <Loaded item={found.data} />
    </>
  );
}

type Asking = "again" | "close" | "withdraw";

function Loaded({ item }: { item: Incident }) {
  const t = useT();
  const text = t.incidents;
  const d = text.detail;
  const now = useNow();
  const { institutionId, membership, can } = useWorkspace();
  const canManage = can("institution.incident.manage");
  const number = item.incidentNumber;

  const timeline = useIncidentTimeline(institutionId, item.id);
  const entries = timeline.data?.pages.flatMap((page) => page.content) ?? [];
  const cases = useIncidentCases(institutionId, item.id);
  // The cases an entry names lead to them.
  const links = new Map<string, string>();
  if (can("institution.case.report")) {
    for (const linked of cases.data ?? []) {
      links.set(linked.caseNumber, routes.case(institutionId, linked.id));
    }
  }

  const move = useMoveIncident(institutionId, item.id);
  const assign = useAssignIncident(institutionId, item.id);
  const withdraw = useWithdrawIncident(institutionId, item.id);
  const addUpdate = useAddIncidentUpdate(institutionId, item.id);
  const editForm = usePanel<null>();
  const restore = usePanel<"workaround" | "resolve">();
  const [asking, setAsking] = useState<Asking | null>(null);
  const [assigning, setAssigning] = useState(false);
  useCloseOnLeave(() => {
    setAsking(null);
    setAssigning(false);
  });

  const mayChange = canManage && canChange(item);
  const moves = mayChange ? incidentMoves(item) : { main: [], more: [] };
  const mine = item.assignedTo?.membershipId === membership.membershipId;
  const workaround = workaroundOf(item, entries);
  const description = moreAbout(item);
  const down = isGoingOn(item.status) && item.status !== "MITIGATED";

  function start(candidate: IncidentMove) {
    if (candidate.step === "start") {
      move.mutate(
        { status: candidate.status },
        {
          onSuccess: () => toast.success(fill(text.started, { number })),
          onError: (error) => toast.error(describeError(error, t)),
        },
      );
      return;
    }
    if (candidate.step === "workaround" || candidate.step === "resolve") {
      restore.show(candidate.step);
      return;
    }
    move.reset();
    setAsking(candidate.step);
  }

  const icons: Record<string, LucideIcon> = { again: RotateCcw };
  const extra: RowAction[] = [
    ...moves.more.map((candidate) => ({
      key: candidate.step,
      label: text.step[candidate.step],
      icon: icons[candidate.step] ?? CircleCheck,
      onSelect: () => start(candidate),
    })),
    ...(mayChange ? [{ key: "edit", label: d.edit, icon: Pencil as LucideIcon, onSelect: () => editForm.show(null) }] : []),
    ...(canManage && canWithdraw(item)
      ? [
          {
            key: "withdraw",
            label: d.withdraw,
            icon: Ban as LucideIcon,
            destructive: true,
            onSelect: () => {
              withdraw.reset();
              setAsking("withdraw");
            },
          },
        ]
      : []),
  ];

  const dialog = describeQuestion();

  function describeQuestion(): {
    title: string;
    body: string;
    words?: ConfirmWords;
    confirmLabel: string;
    destructive: boolean;
    pending: boolean;
    error: unknown;
    onConfirm: (written: string) => void;
  } | null {
    if (!asking) {
      return null;
    }
    const close = () => setAsking(null);
    if (asking === "again") {
      return {
        title: fill(text.againTitle, { number }),
        body: text.againBody,
        words: { label: text.againReason, hint: text.againHint, max: NOTE_MAX },
        confirmLabel: text.againConfirm,
        destructive: false,
        pending: move.isPending,
        error: move.error,
        onConfirm: (written) =>
          move.mutate(
            { status: "INVESTIGATING", note: written },
            {
              onSuccess: () => {
                close();
                toast.success(fill(text.againDone, { number }));
              },
            },
          ),
      };
    }
    if (asking === "close") {
      return {
        title: fill(text.closeTitle, { number }),
        body: text.closeBody,
        confirmLabel: text.closeConfirm,
        destructive: false,
        pending: move.isPending,
        error: move.error,
        onConfirm: () =>
          move.mutate(
            { status: "CLOSED" },
            {
              onSuccess: () => {
                close();
                toast.success(fill(text.closed, { number }));
              },
            },
          ),
      };
    }
    return {
      title: fill(text.withdrawTitle, { number }),
      body: text.withdrawBody,
      words: { label: text.withdrawReason, hint: text.withdrawHint, max: WITHDRAW_MAX },
      confirmLabel: text.withdrawConfirm,
      destructive: true,
      pending: withdraw.isPending,
      error: withdraw.error,
      onConfirm: (written) =>
        withdraw.mutate(written, {
          onSuccess: () => {
            close();
            toast.success(fill(text.withdrawn, { number }));
          },
        }),
    };
  }

  return (
    <>
      <div className="mb-5 flex flex-wrap items-start justify-between gap-x-6 gap-y-4">
        <div className="min-w-0 space-y-2">
          <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm text-muted-foreground">
            <span className="font-mono">{number}</span>
            <span aria-hidden="true">·</span>
            <span>{t.incidentCategories[item.category] ?? item.category}</span>
          </p>
          <h1 className="text-2xl font-semibold tracking-tight break-words text-balance">{item.title}</h1>
          <p className="flex flex-wrap items-center gap-1.5" data-testid="incident-state">
            <IncidentStatusBadge status={item.status} />
            <SeverityBadge severity={item.severity} />
            {item.major && <MajorBadge />}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {moves.main.map((candidate, index) => (
            <Button
              key={candidate.step}
              variant={index === 0 ? "default" : "outline"}
              disabled={move.isPending}
              onClick={() => start(candidate)}
            >
              {index === 0 && candidate.step === "start" && move.isPending && <Spinner aria-hidden="true" />}
              {text.step[candidate.step]}
            </Button>
          ))}
          <RowActions name={number} label={d.more} actions={extra} />
        </div>
      </div>

      <div className="space-y-5">
        {item.status === "WITHDRAWN" ? (
          <Notice tone="warning" title={d.withdrawnTitle}>
            {item.withdrawnReason}
          </Notice>
        ) : (
          <section
            aria-label={t.incidentStatus[item.status] ?? item.status}
            data-testid="incident-standing"
            className={cn(
              "flex items-start gap-3 rounded-xl border p-4 sm:p-5",
              down
                ? "border-red-200 bg-red-50 text-red-950 dark:border-red-900 dark:bg-red-950/40 dark:text-red-100"
                : item.status === "MITIGATED"
                  ? "border-blue-200 bg-blue-50 text-blue-950 dark:border-blue-900 dark:bg-blue-950/40 dark:text-blue-100"
                  : "border-emerald-200 bg-emerald-50 text-emerald-950 dark:border-emerald-900 dark:bg-emerald-950/40 dark:text-emerald-100",
            )}
          >
            <IncidentIcon category={item.category} className="mt-1 size-5 shrink-0" />
            <div className="min-w-0 space-y-0.5">
              <p className="text-lg font-semibold text-balance">
                {standing(item, now, { ...text.standing, duration: t.duration })}
              </p>
              <p className="text-sm leading-relaxed">
                {fill(t.serviceStatus.since, { time: formatDateTime(item.startedAt) })}
                {item.restoredAt && (
                  <>
                    <span aria-hidden="true"> · </span>
                    {fill(t.serviceStatus.workedAgainAt, { time: formatDateTime(item.restoredAt) })}
                  </>
                )}
              </p>
            </div>
          </section>
        )}

        {item.status === "CLOSED" && <Notice>{d.closedNote}</Notice>}

        <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_20rem]">
          <div className="min-w-0 space-y-5">
            {workaround && (
              <DetailCard title={d.workaround} testId="incident-workaround">
                <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{workaround}</p>
              </DetailCard>
            )}
            {item.resolution && (
              <DetailCard title={d.resolution} accent testId="incident-resolution">
                <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{item.resolution}</p>
              </DetailCard>
            )}
            {description && (
              <DetailCard title={d.description}>
                <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{description}</p>
              </DetailCard>
            )}
            <IncidentCases item={item} />
            <ProblemsBehind kind="incident" id={item.id} />
            <Timeline
              timeline={timeline}
              words={text.history}
              links={links}
              update={
                mayChange
                  ? {
                      placeholder: text.history.updatePlaceholder,
                      max: UPDATE_MAX,
                      pending: addUpdate.isPending,
                      error: addUpdate.error,
                      add: (written, done) => addUpdate.mutate(written, { onSuccess: done }),
                    }
                  : null
              }
            />
          </div>

          <DetailCard title={d.facts}>
            <dl className="space-y-4" data-testid="incident-facts">
              <Fact label={d.responsible}>
                <span>
                  {item.assignedTo?.displayName ?? d.formerMember}
                  {mine && <span className="text-muted-foreground"> ({d.you})</span>}
                </span>
                {mayChange && (
                  <span className="mt-2 block">
                    <Button
                      size="sm"
                      variant="outline"
                      className="h-8"
                      onClick={() => {
                        assign.reset();
                        setAssigning(true);
                      }}
                    >
                      <UserPlus aria-hidden="true" />
                      {d.giveTo}
                    </Button>
                  </span>
                )}
              </Fact>
              <Fact label={d.kind}>{t.incidentCategories[item.category] ?? item.category}</Fact>
              <Fact label={d.severity}>{t.incidentSeverities[item.severity] ?? item.severity}</Fact>
              <Fact label={d.where}>
                {item.locations.length === 0 ? (
                  <span className="text-muted-foreground">{text.noPlace}</span>
                ) : (
                  <span className="block space-y-0.5">
                    {item.locations.map((location) => (
                      <span key={location.id} className="block">
                        {location.name}
                      </span>
                    ))}
                  </span>
                )}
              </Fact>
              <Fact label={d.began}>{formatDateTime(item.startedAt)}</Fact>
              {item.restoredAt && <Fact label={d.workedAgain}>{formatDateTime(item.restoredAt)}</Fact>}
              {item.asset && (
                <Fact label={d.asset}>
                  <AssetNumber asset={item.asset} />
                  {item.asset.description && <span className="block break-words">{item.asset.description}</span>}
                </Fact>
              )}
              <Fact label={d.recordedBy}>{item.recordedBy?.displayName ?? d.formerMember}</Fact>
              <Fact label={d.recordedOn}>{formatDateTime(item.createdAt)}</Fact>
              <Fact label={d.updated}>{formatDateTime(item.updatedAt)}</Fact>
            </dl>
          </DetailCard>
        </div>
      </div>

      {canManage && (
        <>
          <IncidentFormSheet
            key={`edit-${editForm.seq}`}
            open={editForm.open}
            onClose={editForm.hide}
            existing={item}
            onSaved={(saved) => {
              editForm.hide();
              toast.success(fill(text.form.saved, { number: saved.incidentNumber }));
            }}
          />
          <RestoreSheet
            key={`restore-${restore.seq}`}
            open={restore.open}
            onClose={restore.hide}
            item={item}
            kind={restore.target ?? "resolve"}
            onSaved={(saved) => {
              restore.hide();
              toast.success(
                fill(saved.status === "MITIGATED" ? text.restore.doneWorkaround : text.restore.doneResolve, { number }),
              );
            }}
          />
          <ConfirmDialog
            open={dialog !== null}
            onClose={() => setAsking(null)}
            title={dialog?.title ?? ""}
            confirmLabel={dialog?.confirmLabel ?? ""}
            busyLabel={text.working}
            destructive={dialog?.destructive ?? false}
            pending={dialog?.pending ?? false}
            error={dialog?.error ? describeError(dialog.error, t) : null}
            reason={dialog?.words}
            onConfirm={(written) => dialog?.onConfirm(written)}
          >
            {dialog?.body}
          </ConfirmDialog>
          <ResponsibleDialog
            open={assigning}
            onClose={() => setAssigning(false)}
            title={fill(text.assign.title, { number })}
            body={text.assign.body}
            current={item.assignedTo}
            pending={assign.isPending}
            error={assign.error}
            onChoose={(membershipId, name) =>
              assign.mutate(membershipId, {
                onSuccess: () => {
                  setAssigning(false);
                  toast.success(
                    fill(membershipId === membership.membershipId ? text.assign.taken : text.assign.given, {
                      number,
                      name,
                    }),
                  );
                },
              })
            }
          />
        </>
      )}
    </>
  );
}
