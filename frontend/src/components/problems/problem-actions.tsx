"use client";

import { useState } from "react";
import { Ban, Check, Pencil, Plus } from "lucide-react";
import { toast } from "sonner";
import { cn } from "cn";

import { ConfirmDialog, type ConfirmWords } from "@/components/confirm-dialog";
import { DetailCard } from "@/components/detail";
import { ActionFormSheet } from "@/components/problems/action-form-sheet";
import { ActionBadge } from "@/components/problems/problem-badges";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { describeError } from "@/lib/api/error-messages";
import type { Problem, ProblemAction } from "@/lib/api/types";
import { formatDateTime, formatDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useCompleteAction, useDropAction, useProblemActions } from "@/lib/problems/queries";
import { canAskAction, isFinal, sortActions } from "@/lib/problems/rules";
import { ACTION_NOTE_MAX } from "@/lib/problems/schema";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { usePanel } from "@/lib/use-panel";

/** As much of an action as fits in a button's name or a question. */
function short(description: string): string {
  const text = description.trim();
  return text.length > 60 ? `${text.slice(0, 57)}…` : text;
}

/**
 * What is being done about a problem: each action says what, who and by when, and the late
 * ones are marked. An action ends as done or given up, and is a record from then on.
 */
export function ProblemActions({ item }: { item: Problem }) {
  const t = useT();
  const text = t.problems.actions;
  const { institutionId, can } = useWorkspace();
  const canManage = can("institution.problem.manage");
  const actions = useProblemActions(institutionId, item.id);
  const complete = useCompleteAction(institutionId, item.id);
  const drop = useDropAction(institutionId, item.id);
  const form = usePanel<ProblemAction | null>();
  const [ending, setEnding] = useState<{ how: "done" | "drop"; action: ProblemAction } | null>(null);
  useCloseOnLeave(() => setEnding(null));

  const rows = sortActions(actions.data ?? []);
  const open = rows.filter((action) => action.status === "OPEN").length;
  const mayAdd = canManage && canAskAction(item);
  const mayEnd = canManage && !isFinal(item.status);

  const question: {
    title: string;
    body: string;
    words: ConfirmWords;
    confirmLabel: string;
    destructive: boolean;
    pending: boolean;
    error: unknown;
    onConfirm: (written: string) => void;
  } | null = !ending
    ? null
    : ending.how === "done"
      ? {
          title: text.doneTitle,
          body: fill(text.doneBody, { action: short(ending.action.description) }),
          words: { label: text.doneNote, hint: text.doneNoteHint, max: ACTION_NOTE_MAX, optional: true },
          confirmLabel: text.doneConfirm,
          destructive: false,
          pending: complete.isPending,
          error: complete.error,
          onConfirm: (written) =>
            complete.mutate(
              { id: ending.action.id, note: written || null },
              {
                onSuccess: () => {
                  setEnding(null);
                  toast.success(text.doneToast);
                },
              },
            ),
        }
      : {
          title: text.dropTitle,
          body: fill(text.dropBody, { action: short(ending.action.description) }),
          words: { label: text.dropReason, max: ACTION_NOTE_MAX },
          confirmLabel: text.dropConfirm,
          destructive: true,
          pending: drop.isPending,
          error: drop.error,
          onConfirm: (written) =>
            drop.mutate(
              { id: ending.action.id, reason: written },
              {
                onSuccess: () => {
                  setEnding(null);
                  toast.success(text.dropToast);
                },
              },
            ),
        };

  return (
    <>
      <DetailCard
        title={text.title}
        count={open}
        flush
        testId="problem-actions"
        actions={
          mayAdd ? (
            <Button size="sm" variant="outline" className="h-8" onClick={() => form.show(null)}>
              <Plus aria-hidden="true" />
              {text.add}
            </Button>
          ) : undefined
        }
      >
        {actions.isPending ? (
          <div role="status" aria-label={t.app.loading} className="space-y-3 p-4 sm:p-5">
            <Skeleton className="h-4 w-2/3" />
            <Skeleton className="h-4 w-1/2" />
          </div>
        ) : actions.isError ? (
          <p role="alert" className="flex flex-wrap items-center gap-3 p-4 text-sm text-muted-foreground sm:p-5">
            {text.loadFailed}
            <Button variant="outline" size="sm" className="h-8" onClick={() => void actions.refetch()}>
              {t.common.tryAgain}
            </Button>
          </p>
        ) : rows.length === 0 ? (
          <p className="p-4 text-sm leading-relaxed text-muted-foreground sm:p-5">
            {mayAdd ? text.empty : item.status === "RESOLVED" && canManage ? text.noMoreNew : text.emptyFinal}
          </p>
        ) : (
          <ul className="divide-y">
            {rows.map((action) => {
              const isOpen = action.status === "OPEN";
              const name = short(action.description);
              return (
                // A notification about an action leads here, to this very line.
                <li
                  key={action.id}
                  id={`part-${action.id}`}
                  data-testid="problem-action"
                  data-status={action.status}
                  className={cn(
                    "scroll-mt-24 space-y-2 px-4 py-3.5 target:bg-primary/5 sm:px-5",
                    action.status === "OPEN" && action.overdue && "bg-red-50/60 dark:bg-red-950/20",
                  )}
                >
                  <div className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
                    <p
                      className={cn(
                        "min-w-0 text-sm font-medium break-words whitespace-pre-wrap",
                        !isOpen && "text-muted-foreground",
                      )}
                    >
                      {action.description}
                    </p>
                    <ActionBadge action={action} />
                  </div>
                  <p className="text-sm break-words text-muted-foreground">
                    {fill(text.who, {
                      name: action.assignedTo?.displayName ?? t.problems.detail.formerMember,
                      day: formatDay(action.dueOn),
                    })}
                  </p>
                  {!isOpen && (
                    <p className="text-sm break-words text-muted-foreground">
                      {action.closedBy
                        ? fill(text.closedBy, {
                            status: t.problemActionStatus[action.status] ?? action.status,
                            day: formatDateTime(action.closedAt ?? ""),
                            name: action.closedBy.displayName,
                          })
                        : fill(text.closedOn, {
                            status: t.problemActionStatus[action.status] ?? action.status,
                            day: formatDateTime(action.closedAt ?? ""),
                          })}
                      {action.closedNote && (
                        <span className="mt-1 block border-l-2 border-border pl-3 whitespace-pre-wrap">
                          {action.closedNote}
                        </span>
                      )}
                    </p>
                  )}
                  {isOpen && mayEnd && (
                    <div className="flex flex-wrap gap-2 pt-0.5">
                      <Button
                        size="sm"
                        className="h-8"
                        aria-label={fill(text.doneNamed, { action: name })}
                        onClick={() => {
                          complete.reset();
                          setEnding({ how: "done", action });
                        }}
                      >
                        <Check aria-hidden="true" />
                        {text.done}
                      </Button>
                      <Button
                        size="sm"
                        variant="outline"
                        className="h-8"
                        aria-label={fill(text.editNamed, { action: name })}
                        onClick={() => form.show(action)}
                      >
                        <Pencil aria-hidden="true" />
                        {text.edit}
                      </Button>
                      <Button
                        size="sm"
                        variant="ghost"
                        className="h-8"
                        aria-label={fill(text.dropNamed, { action: name })}
                        onClick={() => {
                          drop.reset();
                          setEnding({ how: "drop", action });
                        }}
                      >
                        <Ban aria-hidden="true" />
                        {text.drop}
                      </Button>
                    </div>
                  )}
                </li>
              );
            })}
          </ul>
        )}
        {rows.length > 0 && item.status === "RESOLVED" && canManage && (
          <p className="border-t px-4 py-3 text-sm leading-relaxed text-muted-foreground sm:px-5">{text.noMoreNew}</p>
        )}
      </DetailCard>

      {canManage && (
        <>
          <ActionFormSheet
            key={form.seq}
            open={form.open}
            onClose={form.hide}
            problemId={item.id}
            existing={form.target ?? null}
            onSaved={(saved, added) => {
              form.hide();
              toast.success(
                added
                  ? fill(text.form.added, { name: saved.assignedTo?.displayName ?? t.problems.detail.formerMember })
                  : text.form.saved,
              );
            }}
          />
          <ConfirmDialog
            open={question !== null}
            onClose={() => setEnding(null)}
            title={question?.title ?? ""}
            confirmLabel={question?.confirmLabel ?? ""}
            busyLabel={t.problems.working}
            destructive={question?.destructive ?? false}
            pending={question?.pending ?? false}
            error={question?.error ? describeError(question.error, t) : null}
            reason={question?.words}
            onConfirm={(written) => question?.onConfirm(written)}
          >
            {question?.body}
          </ConfirmDialog>
        </>
      )}
    </>
  );
}
