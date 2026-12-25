"use client";

import { useId, useState, type ReactNode } from "react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { ArrowLeft, Ban, CircleCheck, Pencil, UserCheck, UserPlus, type LucideIcon } from "lucide-react";
import { toast } from "sonner";
import { cn } from "cn";

import { AssignDialog } from "@/components/cases/assign-dialog";
import { CasePriorityBadge, CaseStatusBadge } from "@/components/cases/case-badges";
import { CaseFormSheet } from "@/components/cases/case-form-sheet";
import { CaseHistory } from "@/components/cases/case-history";
import { CaseProgress } from "@/components/cases/case-progress";
import { ConfirmDialog, type ConfirmWords } from "@/components/confirm-dialog";
import { RowActions, type RowAction } from "@/components/lists/row-actions";
import { Notice } from "@/components/notice";
import { ErrorState } from "@/components/states/error-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { Spinner } from "@/components/ui/spinner";
import { isApiError } from "@/lib/api/client";
import { describeError } from "@/lib/api/error-messages";
import type { Case } from "@/lib/api/types";
import { APPROVAL_NOTE_MAX, NEXT_ACTION_MAX, NOTE_MAX, RESOLUTION_MAX } from "@/lib/cases/case-schema";
import {
  useAssignCase,
  useCase,
  useCaseTimeline,
  useDecideApproval,
  useMoveCase,
  useSetNextAction,
} from "@/lib/cases/queries";
import {
  canAssign,
  canCorrect,
  canDecideApproval,
  caseReader,
  isFinished,
  moveText,
  movesFor,
  stagesReached,
  type CaseMove,
} from "@/lib/cases/rules";
import { formatDateTime } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { usePanel } from "@/lib/use-panel";

/** One case: what was reported, how far it is, its whole history, and what can be done next. */
export function CaseDetailScreen() {
  const t = useT();
  const text = t.cases.detail;
  const { caseId } = useParams<{ caseId: string }>();
  const { institutionId, can } = useWorkspace();
  const seesOthers = can("institution.case.view-all") || can("institution.case.view-department");
  const found = useCase(institutionId, caseId);

  if (!can("institution.case.report")) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }

  const back = (
    <Link
      href={routes.cases(institutionId)}
      className="mb-4 inline-flex items-center gap-1.5 rounded-md text-sm font-medium text-muted-foreground outline-none hover:text-foreground focus-visible:ring-3 focus-visible:ring-ring/50"
    >
      <ArrowLeft aria-hidden="true" className="size-4" />
      {seesOthers ? text.back : text.backOwn}
    </Link>
  );

  if (found.isPending) {
    return (
      <>
        {back}
        <div role="status" aria-label={t.app.loading} className="space-y-4">
          <Skeleton className="h-4 w-1/4" />
          <Skeleton className="h-8 w-2/3" />
          <Skeleton className="mt-6 h-16 w-full rounded-xl" />
          <Skeleton className="h-56 w-full rounded-xl" />
        </div>
      </>
    );
  }
  if (!found.data) {
    // A case that is not this person's to see is answered exactly like one that does not exist.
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

type Asking =
  | { kind: "move"; move: CaseMove }
  | { kind: "approve" }
  | { kind: "refuse" }
  | { kind: "next-action" };

function Loaded({ item }: { item: Case }) {
  const t = useT();
  const text = t.cases.detail;
  const { institutionId, membership, can } = useWorkspace();
  const reader = caseReader(membership.membershipId, can);
  const number = item.caseNumber;

  const timeline = useCaseTimeline(institutionId, item.id);
  const entries = timeline.data?.pages.flatMap((page) => page.content) ?? [];
  const reached = stagesReached(entries, timeline.isSuccess && !timeline.hasNextPage);

  const move = useMoveCase(institutionId, item.id);
  const decide = useDecideApproval(institutionId, item.id);
  const assign = useAssignCase(institutionId, item.id);
  const nextAction = useSetNextAction(institutionId, item.id);
  const editForm = usePanel<null>();
  const [asking, setAsking] = useState<Asking | null>(null);
  const [assigning, setAssigning] = useState(false);
  useCloseOnLeave(() => {
    setAsking(null);
    setAssigning(false);
  });

  const finished = isFinished(item.status);
  const mine = item.assignedTo?.membershipId === membership.membershipId;
  const ownReport = item.reportedBy?.membershipId === membership.membershipId;
  const mayCorrect = canCorrect(item, reader);
  const mayAssign = canAssign(item, reader);
  const mayDecide = canDecideApproval(item, reader);
  const moves = movesFor(item, reader);
  const forward = moves.filter((candidate) => !candidate.destructive);
  const busy = move.isPending || assign.isPending;

  function moveLabel(candidate: CaseMove): string {
    if (candidate.withdraw) {
      return t.cases.move.withdraw;
    }
    return moveText(t.cases.move.label, item.status, candidate.status) ?? candidate.status;
  }

  function moved(saved: Case) {
    toast.success(fill(t.cases.move.done, { number, status: t.caseStatus[saved.status] ?? saved.status }));
  }

  function start(candidate: CaseMove) {
    if (candidate.words === "none") {
      move.mutate(
        { status: candidate.status },
        { onSuccess: moved, onError: (error) => toast.error(describeError(error, t)) },
      );
      return;
    }
    move.reset();
    setAsking({ kind: "move", move: candidate });
  }

  function take() {
    assign.mutate(membership.membershipId, {
      onSuccess: () => toast.success(fill(t.cases.assign.taken, { number })),
      onError: (error) => toast.error(describeError(error, t)),
    });
  }

  // --- the buttons at the top: the usual next step, one alternative, and the rest in a menu
  const extra: RowAction[] = [
    ...forward.slice(2).map((candidate) => ({
      key: candidate.status,
      label: moveLabel(candidate),
      icon: CircleCheck as LucideIcon,
      onSelect: () => start(candidate),
    })),
    ...(mayCorrect
      ? [{ key: "edit", label: text.edit, icon: Pencil as LucideIcon, onSelect: () => editForm.show(null) }]
      : []),
    ...moves
      .filter((candidate) => candidate.destructive)
      .map((candidate) => ({
        key: candidate.status,
        label: moveLabel(candidate),
        icon: Ban as LucideIcon,
        destructive: true,
        onSelect: () => start(candidate),
      })),
  ];

  const actions =
    forward.length > 0 ? (
      <>
        {forward.slice(0, 2).map((candidate, index) => (
          <Button
            key={candidate.status}
            variant={index === 0 ? "default" : "outline"}
            disabled={busy}
            onClick={() => start(candidate)}
          >
            {index === 0 && move.isPending && <Spinner aria-hidden="true" />}
            {moveLabel(candidate)}
          </Button>
        ))}
        <RowActions name={number} label={text.more} actions={extra} />
      </>
    ) : (
      // With no next step to take, the few things left are plain buttons, not a menu of one.
      extra.map((action) => (
        <Button
          key={action.key}
          variant="outline"
          className={action.destructive ? "text-destructive hover:text-destructive" : undefined}
          disabled={busy}
          onClick={action.onSelect}
        >
          <action.icon aria-hidden="true" />
          {action.label}
        </Button>
      ))
    );

  // --- the question being asked, if any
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
    if (asking.kind === "move") {
      const candidate = asking.move;
      const m = t.cases.move;
      const label = moveLabel(candidate);
      const words: ConfirmWords =
        candidate.words === "resolution"
          ? {
              label: m.resolution,
              hint: m.resolutionHint,
              max: RESOLUTION_MAX,
              requiredMessage: m.resolutionRequired,
            }
          : candidate.words === "reason"
            ? { label: m.reason, hint: m.reasonHint, max: NOTE_MAX }
            : { label: m.note, hint: m.noteHint, max: NOTE_MAX, optional: true };
      return {
        title: fill(
          candidate.withdraw ? m.withdrawTitle : (moveText(m.title, item.status, candidate.status) ?? label),
          { number },
        ),
        body: candidate.withdraw ? m.withdrawBody : (moveText(m.body, item.status, candidate.status) ?? ""),
        words,
        confirmLabel: candidate.withdraw ? m.withdrawConfirm : (m.confirm[candidate.status] ?? label),
        destructive: candidate.destructive,
        pending: move.isPending,
        error: move.error,
        onConfirm: (written) =>
          move.mutate(
            candidate.words === "resolution"
              ? { status: candidate.status, resolution: written }
              : { status: candidate.status, note: written || undefined },
            {
              onSuccess: (saved) => {
                close();
                moved(saved);
              },
            },
          ),
      };
    }
    if (asking.kind === "approve" || asking.kind === "refuse") {
      const a = t.cases.approval;
      const approved = asking.kind === "approve";
      return {
        title: fill(approved ? a.approveTitle : a.refuseTitle, { number }),
        body: approved ? a.approveBody : a.refuseBody,
        words: approved
          ? { label: a.note, hint: a.noteHint, max: APPROVAL_NOTE_MAX, optional: true }
          : { label: a.reason, hint: a.reasonHint, max: APPROVAL_NOTE_MAX },
        confirmLabel: approved ? a.approveConfirm : a.refuseConfirm,
        destructive: !approved,
        pending: decide.isPending,
        error: decide.error,
        onConfirm: (written) =>
          decide.mutate(
            { approved, note: written || undefined },
            {
              onSuccess: () => {
                close();
                toast.success(fill(approved ? a.approved : a.refused, { number }));
              },
            },
          ),
      };
    }
    const n = t.cases.nextAction;
    return {
      title: fill(n.title, { number }),
      body: n.body,
      words: {
        label: n.label,
        max: NEXT_ACTION_MAX,
        optional: true,
        initial: item.nextAction ?? "",
        placeholder: n.placeholder,
      },
      confirmLabel: n.submit,
      destructive: false,
      pending: nextAction.isPending,
      error: nextAction.error,
      onConfirm: (written) =>
        nextAction.mutate(written || null, {
          onSuccess: () => {
            close();
            toast.success(written ? n.saved : n.cleared);
          },
        }),
    };
  }

  const equipment = [item.equipmentDescription, item.equipmentIdentifier].some(Boolean) || item.asset !== null;

  return (
    <>
      <div className="mb-5 flex flex-wrap items-start justify-between gap-x-6 gap-y-4">
        <div className="min-w-0 space-y-2">
          <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm text-muted-foreground">
            <span className="font-mono">{number}</span>
            <span aria-hidden="true">·</span>
            <span>{t.caseTypes[item.type] ?? item.type}</span>
          </p>
          <h1 className="text-2xl font-semibold tracking-tight break-words text-balance">{item.title}</h1>
          <p className="flex flex-wrap items-center gap-1.5" data-testid="case-state">
            <CaseStatusBadge status={item.status} />
            <CasePriorityBadge priority={item.priority} />
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">{actions}</div>
      </div>

      <div className="space-y-5">
        {item.status === "AWAITING_APPROVAL" &&
          (mayDecide ? (
            <section className="rounded-xl border border-amber-300 bg-amber-50 p-4 sm:p-5 dark:border-amber-900 dark:bg-amber-950/40">
              <h2 className="text-base font-semibold text-amber-950 dark:text-amber-100">{t.cases.approval.title}</h2>
              <p className="mt-1 max-w-2xl text-sm leading-relaxed text-amber-950 dark:text-amber-100">
                {t.cases.approval.body}
              </p>
              <div className="mt-4 flex flex-wrap gap-2">
                <Button
                  onClick={() => {
                    decide.reset();
                    setAsking({ kind: "approve" });
                  }}
                >
                  {t.cases.approval.approve}
                </Button>
                <Button
                  variant="outline"
                  onClick={() => {
                    decide.reset();
                    setAsking({ kind: "refuse" });
                  }}
                >
                  {t.cases.approval.refuse}
                </Button>
              </div>
            </section>
          ) : (
            <Notice tone="warning" title={t.cases.approval.waitingTitle}>
              {t.cases.approval.waitingBody}
            </Notice>
          ))}

        {item.status === "CANCELLED" ? <Notice>{text.cancelled}</Notice> : <CaseProgress item={item} reached={reached} />}

        {!reader.canManage && ownReport && (
          <p className="text-sm leading-relaxed text-muted-foreground">
            {finished ? text.finishedHint : item.status === "REPORTED" ? text.ownHint : text.startedHint}
          </p>
        )}

        <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_20rem]">
          <div className="min-w-0 space-y-5">
            <Card title={text.description}>
              <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{item.description}</p>
            </Card>
            {item.resolution && (
              <Card title={text.resolution} accent>
                <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{item.resolution}</p>
              </Card>
            )}
            <CaseHistory institutionId={institutionId} caseId={item.id} timeline={timeline} />
          </div>

          <Card title={text.facts}>
            <dl className="space-y-4" data-testid="case-facts">
              <Fact label={text.assignedTo}>
                <span className={item.assignedTo ? undefined : "text-muted-foreground"}>
                  {item.assignedTo ? item.assignedTo.displayName : text.nobody}
                  {mine && <span className="text-muted-foreground"> ({text.you})</span>}
                </span>
                {mayAssign && (
                  <span className="mt-2 flex flex-wrap gap-2">
                    {!mine && (
                      <Button size="sm" className="h-8" disabled={busy} onClick={take}>
                        <UserCheck aria-hidden="true" />
                        {text.takeIt}
                      </Button>
                    )}
                    <Button
                      size="sm"
                      variant="outline"
                      className="h-8"
                      disabled={busy}
                      onClick={() => {
                        assign.reset();
                        setAssigning(true);
                      }}
                    >
                      <UserPlus aria-hidden="true" />
                      {item.assignedTo ? text.reassign : text.assign}
                    </Button>
                  </span>
                )}
              </Fact>
              {!finished && (item.nextAction || reader.canManage) && (
                <Fact label={text.nextAction}>
                  <span className={cn("break-words", !item.nextAction && "text-muted-foreground")}>
                    {item.nextAction ?? text.noNextAction}
                  </span>
                  {reader.canManage && (
                    <span className="mt-2 block">
                      <Button
                        size="sm"
                        variant="outline"
                        className="h-8"
                        onClick={() => {
                          nextAction.reset();
                          setAsking({ kind: "next-action" });
                        }}
                      >
                        {item.nextAction ? text.changeNextAction : text.setNextAction}
                      </Button>
                    </span>
                  )}
                </Fact>
              )}
              <Fact label={text.reportedBy}>
                {item.reportedBy?.displayName ?? text.formerMember}
                {ownReport && <span className="text-muted-foreground"> ({text.you})</span>}
              </Fact>
              <Fact label={text.reportedOn}>{formatDateTime(item.createdAt)}</Fact>
              {item.closedAt && <Fact label={text.closedOn}>{formatDateTime(item.closedAt)}</Fact>}
              <Fact label={text.category}>{t.caseCategories[item.category] ?? item.category}</Fact>
              <Fact label={text.priority}>{t.casePriorities[item.priority] ?? item.priority}</Fact>
              {item.department && <Fact label={text.department}>{item.department.name}</Fact>}
              {item.location && <Fact label={text.location}>{item.location.name}</Fact>}
              {equipment && (
                <>
                  {item.equipmentDescription && <Fact label={text.equipment}>{item.equipmentDescription}</Fact>}
                  {item.asset && (
                    <Fact label={text.assetNumber}>
                      <span className="font-mono">{item.asset.assetNumber}</span>
                    </Fact>
                  )}
                  {item.equipmentIdentifier && (
                    <Fact label={text.identifier}>
                      <span className="font-mono break-all">{item.equipmentIdentifier}</span>
                    </Fact>
                  )}
                </>
              )}
              <Fact label={text.updated}>{formatDateTime(item.updatedAt)}</Fact>
            </dl>
          </Card>
        </div>
      </div>

      <CaseFormSheet
        key={editForm.seq}
        open={editForm.open}
        onClose={editForm.hide}
        existing={item}
        onSaved={(saved) => {
          editForm.hide();
          toast.success(fill(t.cases.form.saved, { number: saved.caseNumber }));
        }}
      />

      <ConfirmDialog
        open={dialog !== null}
        onClose={() => setAsking(null)}
        title={dialog?.title ?? ""}
        confirmLabel={dialog?.confirmLabel ?? ""}
        busyLabel={t.cases.move.working}
        destructive={dialog?.destructive ?? false}
        pending={dialog?.pending ?? false}
        error={dialog?.error ? describeError(dialog.error, t) : null}
        reason={dialog?.words}
        onConfirm={(written) => dialog?.onConfirm(written)}
      >
        {dialog?.body}
      </ConfirmDialog>

      <AssignDialog
        open={assigning}
        onClose={() => setAssigning(false)}
        item={item}
        pending={assign.isPending}
        error={assign.error}
        onAssign={(membershipId, name) =>
          assign.mutate(membershipId, {
            onSuccess: () => {
              setAssigning(false);
              const a = t.cases.assign;
              toast.success(
                membershipId === null
                  ? fill(a.cleared, { number })
                  : membershipId === membership.membershipId
                    ? fill(a.taken, { number })
                    : fill(a.given, { number, name: name ?? "" }),
              );
            },
          })
        }
      />
    </>
  );
}

function Card({ title, accent = false, children }: { title: string; accent?: boolean; children: ReactNode }) {
  const id = useId();
  return (
    <section
      aria-labelledby={id}
      className={cn("rounded-xl border bg-card", accent && "border-emerald-300 dark:border-emerald-900")}
    >
      <h2 id={id} className="border-b px-4 py-3 text-base font-semibold sm:px-5">
        {title}
      </h2>
      <div className="p-4 sm:p-5">{children}</div>
    </section>
  );
}

function Fact({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="space-y-0.5">
      <dt className="text-xs font-medium text-muted-foreground">{label}</dt>
      <dd className="text-sm break-words">{children}</dd>
    </div>
  );
}
