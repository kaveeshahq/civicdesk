"use client";

import { useId, useState } from "react";
import { useParams } from "next/navigation";
import { Ban, Pencil, RotateCcw, UserPlus, type LucideIcon } from "lucide-react";
import { toast } from "sonner";

import { AssetNumber } from "@/components/assets/asset-number";
import { ConfirmDialog, type ConfirmWords } from "@/components/confirm-dialog";
import { BackLink, DetailCard, DetailSkeleton, Fact } from "@/components/detail";
import { RowActions, type RowAction } from "@/components/lists/row-actions";
import { Notice } from "@/components/notice";
import { ProblemActions } from "@/components/problems/problem-actions";
import { KnownIssueBadge, ProblemStatusBadge } from "@/components/problems/problem-badges";
import { ProblemFormSheet } from "@/components/problems/problem-form-sheet";
import { ProblemLinks } from "@/components/problems/problem-links";
import { ProblemProgress } from "@/components/problems/problem-progress";
import { ResponsibleDialog } from "@/components/responsible-dialog";
import { ErrorState } from "@/components/states/error-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { Timeline } from "@/components/timeline";
import { Button } from "@/components/ui/button";
import { Spinner } from "@/components/ui/spinner";
import { isApiError } from "@/lib/api/client";
import { describeError } from "@/lib/api/error-messages";
import type { Problem } from "@/lib/api/types";
import { formatDateTime } from "@/lib/format";
import { moreAbout } from "@/lib/incidents/rules";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import {
  useAddProblemUpdate,
  useAssignProblem,
  useMoveProblem,
  useProblem,
  useProblemCases,
  useProblemIncidents,
  useProblemTimeline,
  useWithdrawProblem,
} from "@/lib/problems/queries";
import { isFinal, problemMoves, resolveBlocked, type ProblemMove, type ProblemStep } from "@/lib/problems/rules";
import { CAUSE_MAX, NOTE_MAX, RESOLUTION_MAX, UPDATE_MAX, WITHDRAW_MAX } from "@/lib/problems/schema";
import { routes } from "@/lib/routes";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { usePanel } from "@/lib/use-panel";

/** One problem: how far it is, the cause, what is being done about it, and what it is behind. */
export function ProblemDetailScreen() {
  const t = useT();
  const text = t.problems.detail;
  const { problemId } = useParams<{ problemId: string }>();
  const { institutionId, can } = useWorkspace();
  const allowed = can("institution.problem.view");
  const found = useProblem(institutionId, problemId, allowed);

  if (!allowed) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }

  const back = <BackLink href={routes.problems(institutionId)}>{text.back}</BackLink>;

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

type Asking = Exclude<ProblemStep, "investigate"> | "withdraw";

function Loaded({ item }: { item: Problem }) {
  const t = useT();
  const text = t.problems;
  const d = text.detail;
  const id = useId();
  const { institutionId, membership, can } = useWorkspace();
  const canManage = can("institution.problem.manage");
  const number = item.problemNumber;

  const timeline = useProblemTimeline(institutionId, item.id);
  const incidents = useProblemIncidents(institutionId, item.id);
  const cases = useProblemCases(institutionId, item.id);
  // The incidents and cases an entry names lead to them.
  const links = new Map<string, string>();
  for (const incident of incidents.data ?? []) {
    links.set(incident.incidentNumber, routes.incident(institutionId, incident.id));
  }
  for (const linked of cases.data ?? []) {
    links.set(linked.caseNumber, routes.case(institutionId, linked.id));
  }

  const move = useMoveProblem(institutionId, item.id);
  const assign = useAssignProblem(institutionId, item.id);
  const withdraw = useWithdrawProblem(institutionId, item.id);
  const addUpdate = useAddProblemUpdate(institutionId, item.id);
  const editForm = usePanel<null>();
  const [asking, setAsking] = useState<Asking | null>(null);
  const [assigning, setAssigning] = useState(false);
  useCloseOnLeave(() => {
    setAsking(null);
    setAssigning(false);
  });

  const mayChange = canManage && !isFinal(item.status);
  const moves = mayChange ? problemMoves(item) : { main: [], more: [] };
  const blocked = resolveBlocked(item, text.resolveBlocked);
  const mine = item.assignedTo?.membershipId === membership.membershipId;
  const description = moreAbout(item);

  function start(candidate: ProblemMove) {
    if (candidate.step === "investigate") {
      move.mutate(
        { status: candidate.status },
        {
          onSuccess: () => toast.success(fill(text.investigating, { number })),
          onError: (error) => toast.error(describeError(error, t)),
        },
      );
      return;
    }
    move.reset();
    setAsking(candidate.step);
  }

  const extra: RowAction[] = [
    ...moves.more.map((candidate) => ({
      key: candidate.step,
      label: text.step[candidate.step],
      icon: RotateCcw as LucideIcon,
      onSelect: () => start(candidate),
    })),
    ...(mayChange ? [{ key: "edit", label: d.edit, icon: Pencil as LucideIcon, onSelect: () => editForm.show(null) }] : []),
    ...(mayChange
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
    const moved = (message: string) => ({
      onSuccess: () => {
        close();
        toast.success(fill(message, { number }));
      },
    });
    const about = { destructive: false, pending: move.isPending, error: move.error };
    switch (asking) {
      case "identify":
        return {
          ...about,
          title: fill(text.identifyTitle, { number }),
          body: text.identifyBody,
          words: {
            label: text.identifyLabel,
            hint: text.identifyHint,
            max: CAUSE_MAX,
            requiredMessage: text.identifyRequired,
          },
          confirmLabel: text.identifyConfirm,
          onConfirm: (written) => move.mutate({ status: "IDENTIFIED", rootCause: written }, moved(text.identified)),
        };
      case "resolve":
        return {
          ...about,
          title: fill(text.resolveTitle, { number }),
          body: text.resolveBody,
          words: {
            label: text.resolveLabel,
            hint: text.resolveHint,
            max: RESOLUTION_MAX,
            requiredMessage: text.resolveRequired,
          },
          confirmLabel: text.resolveConfirm,
          onConfirm: (written) => move.mutate({ status: "RESOLVED", resolution: written }, moved(text.resolved)),
        };
      case "notCause":
        return {
          ...about,
          title: fill(text.notCauseTitle, { number }),
          body: text.notCauseBody,
          words: { label: text.backReason, max: NOTE_MAX },
          confirmLabel: text.backConfirm,
          onConfirm: (written) => move.mutate({ status: "INVESTIGATING", note: written }, moved(text.wentBack)),
        };
      case "cameBack":
        return {
          ...about,
          title: fill(text.cameBackTitle, { number }),
          body: text.cameBackBody,
          words: { label: text.backReason, max: NOTE_MAX },
          confirmLabel: text.backConfirm,
          onConfirm: (written) => move.mutate({ status: "IDENTIFIED", note: written }, moved(text.wentBack)),
        };
      case "close":
        return {
          ...about,
          title: fill(text.closeTitle, { number }),
          body: text.closeBody,
          confirmLabel: text.closeConfirm,
          onConfirm: () => move.mutate({ status: "CLOSED" }, moved(text.closed)),
        };
      default:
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
  }

  const resolveWaits = blocked !== null && moves.main.some((candidate) => candidate.step === "resolve");

  return (
    <>
      <div className="mb-5 flex flex-wrap items-start justify-between gap-x-6 gap-y-4">
        <div className="min-w-0 space-y-2">
          <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm text-muted-foreground">
            <span className="font-mono">{number}</span>
            <span aria-hidden="true">·</span>
            <span>{t.problemCategories[item.category] ?? item.category}</span>
          </p>
          <h1 className="text-2xl font-semibold tracking-tight break-words text-balance">{item.title}</h1>
          <p className="flex flex-wrap items-center gap-1.5" data-testid="problem-state">
            <ProblemStatusBadge status={item.status} />
            {item.knownIssue && <KnownIssueBadge />}
          </p>
        </div>
        <div className="flex max-w-full flex-col items-end gap-2">
          <div className="flex flex-wrap items-center justify-end gap-2">
            {moves.main.map((candidate, index) => {
              const waits = candidate.step === "resolve" && blocked !== null;
              return (
                <Button
                  key={candidate.step}
                  variant={index === 0 ? "default" : "outline"}
                  disabled={move.isPending || waits}
                  aria-describedby={waits ? `${id}-blocked` : undefined}
                  onClick={() => start(candidate)}
                >
                  {candidate.step === "investigate" && move.isPending && <Spinner aria-hidden="true" />}
                  {text.step[candidate.step]}
                </Button>
              );
            })}
            <RowActions name={number} label={d.more} actions={extra} />
          </div>
          {resolveWaits && (
            <p id={`${id}-blocked`} className="max-w-sm text-right text-sm leading-relaxed text-muted-foreground" data-testid="resolve-blocked">
              {blocked}
            </p>
          )}
        </div>
      </div>

      <div className="space-y-5">
        {item.status === "WITHDRAWN" ? (
          <Notice tone="warning" title={d.withdrawnTitle}>
            {item.withdrawnReason}
          </Notice>
        ) : (
          <ProblemProgress status={item.status} />
        )}
        {item.status === "CLOSED" && <Notice>{d.closedNote}</Notice>}

        <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_20rem]">
          <div className="min-w-0 space-y-5">
            {item.workaround && (
              <DetailCard title={d.workaround} testId="problem-workaround">
                <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{item.workaround}</p>
              </DetailCard>
            )}
            {item.rootCause && (
              <DetailCard title={d.rootCause} testId="problem-cause">
                <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{item.rootCause}</p>
              </DetailCard>
            )}
            {item.resolution && (
              <DetailCard title={d.resolution} accent testId="problem-resolution">
                <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{item.resolution}</p>
              </DetailCard>
            )}
            {description && (
              <DetailCard title={d.description}>
                <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{description}</p>
              </DetailCard>
            )}
            <ProblemActions item={item} />
            <ProblemLinks
              item={item}
              incidents={incidents.data ?? []}
              cases={cases.data ?? []}
              pending={incidents.isPending || cases.isPending}
              failed={incidents.isError || cases.isError}
              onRetry={() => {
                void incidents.refetch();
                void cases.refetch();
              }}
            />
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
            <dl className="space-y-4" data-testid="problem-facts">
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
              <Fact label={d.kind}>{t.problemCategories[item.category] ?? item.category}</Fact>
              <Fact label={d.knownIssue}>{item.knownIssue ? d.yes : d.no}</Fact>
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
          <ProblemFormSheet
            key={editForm.seq}
            open={editForm.open}
            onClose={editForm.hide}
            existing={item}
            onSaved={(saved) => {
              editForm.hide();
              toast.success(fill(text.form.saved, { number: saved.problemNumber }));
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
