"use client";

import { useId, useState } from "react";
import { Check, Undo2, X } from "lucide-react";
import { toast } from "sonner";

import { ConfirmDialog, type ConfirmWords } from "@/components/confirm-dialog";
import { Notice } from "@/components/notice";
import { Button } from "@/components/ui/button";
import { describeError } from "@/lib/api/error-messages";
import type { ProcurementRequest, Quotation } from "@/lib/api/types";
import { formatRupees } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useApproveRequest, useMoveRequest, useRejectRequest } from "@/lib/procurement/queries";
import { approvalBlocker, decisionStep } from "@/lib/procurement/rules";
import { NOTE_MAX } from "@/lib/procurement/schema";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";

type Asking = "approve" | "reject" | "sendBack";

/**
 * Shown to whoever's turn it is to decide a request: which of the two approvals this is,
 * what it would be approved on, and the three ways to answer. When the final approval cannot
 * be given yet, it says what is missing instead of letting the person find out by trying.
 */
export function DecisionBox({
  item,
  quotations,
  visible,
  canSendBack,
}: {
  item: ProcurementRequest;
  /**
   * Whether it is this person's turn now. The box goes once they have answered, but what
   * asked them stays, so that it can say how it went.
   */
  visible: boolean;
  /** The request's quotations, or null while they are not known. */
  quotations: readonly Quotation[] | null;
  canSendBack: boolean;
}) {
  const t = useT();
  const text = t.procurement.decide;
  const id = useId();
  const { institutionId } = useWorkspace();
  const approve = useApproveRequest(institutionId, item.id);
  const reject = useRejectRequest(institutionId, item.id);
  const move = useMoveRequest(institutionId, item.id);
  const [asking, setAsking] = useState<Asking | null>(null);
  useCloseOnLeave(() => setAsking(null));

  const number = item.requestNumber;
  const department = item.department?.name ?? "";
  const step = decisionStep(item.status);
  const blocker = approvalBlocker(item, quotations);
  const recommended = item.recommendation;
  const pending = approve.isPending || reject.isPending || move.isPending;

  function ask(what: Asking) {
    approve.reset();
    reject.reset();
    move.reset();
    setAsking(what);
  }

  const close = () => setAsking(null);
  const question: {
    title: string;
    body: string;
    words: ConfirmWords;
    confirmLabel: string;
    destructive: boolean;
    pending: boolean;
    error: unknown;
    onConfirm: (written: string) => void;
  } | null =
    asking === "approve"
      ? {
          title: fill(text.approveTitle, { number }),
          body:
            step === "final" && recommended
              ? fill(text.approveBodyFinal, {
                  supplier: recommended.supplier,
                  amount: formatRupees(recommended.amount),
                })
              : fill(text.approveBodyDepartment, { department }),
          words: {
            label: text.approveNote,
            hint: text.approveHint,
            max: NOTE_MAX,
            optional: true,
          },
          confirmLabel: text.approveConfirm,
          destructive: false,
          pending: approve.isPending,
          error: approve.error,
          onConfirm: (written) =>
            approve.mutate(written, {
              onSuccess: (saved) => {
                close();
                toast.success(
                  fill(saved.status === "APPROVED" ? text.approvedFinal : text.approvedDepartment, { number }),
                );
              },
            }),
        }
      : asking === "reject"
        ? {
            title: fill(text.rejectTitle, { number }),
            body: text.rejectBody,
            words: {
              label: text.rejectReason,
              hint: text.rejectHint,
              max: NOTE_MAX,
            },
            confirmLabel: text.rejectConfirm,
            destructive: true,
            pending: reject.isPending,
            error: reject.error,
            onConfirm: (written) =>
              reject.mutate(written, {
                onSuccess: () => {
                  close();
                  toast.success(fill(text.rejected, { number }));
                },
              }),
          }
        : asking === "sendBack"
          ? {
              title: fill(text.sendBackTitle, { number }),
              body: text.sendBackBody,
              words: {
                label: text.sendBackReason,
                hint: text.sendBackHint,
                max: NOTE_MAX,
              },
              confirmLabel: text.sendBackConfirm,
              destructive: false,
              pending: move.isPending,
              error: move.error,
              onConfirm: (written) =>
                move.mutate(
                  { status: "DRAFT", note: written },
                  {
                    onSuccess: () => {
                      close();
                      toast.success(fill(text.sentBack, { number }));
                    },
                  },
                ),
            }
          : null;

  return (
    <>
      {visible && (
        <section
          aria-labelledby={`${id}-title`}
          data-testid="decision-box"
          className="space-y-3 rounded-xl border-2 border-primary/50 bg-primary/5 p-4 sm:p-5"
        >
          <h2 id={`${id}-title`} className="text-base font-semibold">
            {text.title}
          </h2>
          <div className="space-y-1.5 text-sm leading-relaxed">
            <p>{step === "final" ? text.final : fill(text.department, { department })}</p>
            {step === "final" && recommended && (
              <>
                <p className="font-medium" data-testid="decision-on">
                  {fill(text.finalOn, {
                    supplier: recommended.supplier,
                    amount: formatRupees(recommended.amount),
                  })}
                </p>
                {!recommended.cheapest && recommended.reason && (
                  <p className="break-words">{fill(text.notCheapest, { reason: recommended.reason })}</p>
                )}
              </>
            )}
          </div>
          {blocker && (
            <Notice tone="warning" className="bg-card">
              <span id={`${id}-blocked`} data-testid="decision-blocked">
                {text.blocked[blocker]}
              </span>
            </Notice>
          )}
          <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap">
            <Button
              disabled={pending || blocker !== null}
              aria-describedby={blocker ? `${id}-blocked` : undefined}
              onClick={() => ask("approve")}
            >
              <Check aria-hidden="true" />
              {text.approve}
            </Button>
            {canSendBack && (
              <Button variant="outline" className="bg-card" disabled={pending} onClick={() => ask("sendBack")}>
                <Undo2 aria-hidden="true" />
                {text.sendBack}
              </Button>
            )}
            <Button variant="outline" className="bg-card" disabled={pending} onClick={() => ask("reject")}>
              <X aria-hidden="true" />
              {text.reject}
            </Button>
          </div>
        </section>
      )}

      <ConfirmDialog
        open={question !== null}
        onClose={close}
        title={question?.title ?? ""}
        confirmLabel={question?.confirmLabel ?? ""}
        busyLabel={t.procurement.working}
        destructive={question?.destructive ?? false}
        pending={question?.pending ?? false}
        error={question?.error ? describeError(question.error, t) : null}
        reason={question?.words}
        onConfirm={(written) => question?.onConfirm(written)}
      >
        {question?.body}
      </ConfirmDialog>
    </>
  );
}
