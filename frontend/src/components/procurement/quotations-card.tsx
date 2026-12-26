"use client";

import { useId, useState } from "react";
import { Ban, ChevronDown, Pencil, Plus, Star, StarOff } from "lucide-react";
import { toast } from "sonner";
import { cn } from "cn";

import { ConfirmDialog } from "@/components/confirm-dialog";
import { DetailCard } from "@/components/detail";
import { FilesCard } from "@/components/files/files-card";
import { RowActions, type RowAction } from "@/components/lists/row-actions";
import { QuotationFormSheet } from "@/components/procurement/quotation-form-sheet";
import { ErrorState } from "@/components/states/error-state";
import { StatusBadge } from "@/components/status-badge";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { describeError } from "@/lib/api/error-messages";
import type { ProcurementRequest, Quotation } from "@/lib/api/types";
import { formatDateTime, formatDay, formatRupees } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import {
  useQuotations,
  useRecommendQuotation,
  useUnrecommendQuotation,
  useWithdrawQuotation,
} from "@/lib/procurement/queries";
import { QUOTATION_FILES_MAX, QUOTATIONS_MAX, quotationsOpen } from "@/lib/procurement/rules";
import { NOTE_MAX, RECOMMEND_MAX } from "@/lib/procurement/schema";
import { usePanel } from "@/lib/use-panel";

/**
 * What the suppliers offered: who, when, for how much and until when it holds, with the
 * cheapest and the recommended one marked. Whoever works on the request adds and corrects
 * them, attaches the scanned copies, and says which one to go with.
 */
export function QuotationsCard({ item, canManage }: { item: ProcurementRequest; canManage: boolean }) {
  const t = useT();
  const text = t.procurement.quotations;
  const { institutionId } = useWorkspace();
  const quotations = useQuotations(institutionId, item.id);
  const recommend = useRecommendQuotation(institutionId, item.id);
  const unrecommend = useUnrecommendQuotation(institutionId, item.id);
  const withdraw = useWithdrawQuotation(institutionId, item.id);
  const form = usePanel<Quotation | null>();
  const recommending = usePanel<Quotation>();
  const withdrawing = usePanel<Quotation>();

  const listed = quotations.data ?? [];
  const counting = listed.filter((quotation) => !quotation.withdrawn).length;
  const full = counting >= QUOTATIONS_MAX;

  function takeBack(quotation: Quotation) {
    unrecommend.mutate(quotation.id, {
      onSuccess: () => toast.success(text.unrecommendDone),
      onError: (error) => toast.error(describeError(error, t)),
    });
  }

  return (
    <>
      <DetailCard
        title={text.title}
        count={counting}
        flush
        testId="quotations"
        actions={
          canManage && !full ? (
            <Button size="sm" variant="outline" className="h-8" onClick={() => form.show(null)}>
              <Plus aria-hidden="true" />
              {text.add}
            </Button>
          ) : undefined
        }
      >
        {quotations.isPending ? (
          <div role="status" aria-label={t.app.loading} className="space-y-3 p-4 sm:p-5">
            <Skeleton className="h-4 w-2/3" />
            <Skeleton className="h-4 w-1/2" />
          </div>
        ) : quotations.isError && !quotations.data ? (
          <ErrorState
            className="border-0 py-6"
            title={text.loadFailed}
            error={quotations.error}
            onRetry={() => void quotations.refetch()}
            retrying={quotations.isFetching}
          />
        ) : listed.length === 0 ? (
          <p className="px-4 py-4 text-sm leading-relaxed text-muted-foreground sm:px-5">
            {canManage ? text.empty : text.emptyReader}
          </p>
        ) : (
          <ul className="divide-y">
            {listed.map((quotation) => (
              <li key={quotation.id}>
                <QuotationRow
                  requestId={item.id}
                  quotation={quotation}
                  canManage={canManage}
                  busy={recommend.isPending || unrecommend.isPending}
                  onRecommend={() => {
                    recommend.reset();
                    recommending.show(quotation);
                  }}
                  onTakeBack={() => takeBack(quotation)}
                  onCorrect={() => form.show(quotation)}
                  onWithdraw={() => {
                    withdraw.reset();
                    withdrawing.show(quotation);
                  }}
                />
              </li>
            ))}
          </ul>
        )}
        {canManage && full && (
          <p className="border-t px-4 py-3 text-sm leading-relaxed text-muted-foreground sm:px-5">
            {fill(text.full, { max: QUOTATIONS_MAX })}
          </p>
        )}
        {!quotationsOpen(item.status) && listed.length > 0 && item.approval && (
          <p className="border-t px-4 py-3 text-sm leading-relaxed text-muted-foreground sm:px-5">{text.fixed}</p>
        )}
      </DetailCard>

      {canManage && (
        <>
          <QuotationFormSheet
            key={`form-${form.seq}`}
            open={form.open}
            onClose={form.hide}
            requestId={item.id}
            existing={form.target ?? null}
            onSaved={(saved, added) => {
              form.hide();
              toast.success(fill(added ? text.form.added : text.form.saved, { supplier: saved.supplier }));
            }}
          />
          <ConfirmDialog
            key={`recommend-${recommending.seq}`}
            open={recommending.open}
            onClose={recommending.hide}
            title={fill(text.recommendTitle, { supplier: recommending.target?.supplier ?? "" })}
            confirmLabel={text.recommendConfirm}
            busyLabel={t.procurement.working}
            pending={recommend.isPending}
            error={recommend.error ? describeError(recommend.error, t) : null}
            reason={{
              label: text.recommendReason,
              hint: text.recommendHint,
              max: RECOMMEND_MAX,
              // The cheapest may say why too; any other has to.
              optional: recommending.target?.cheapest ?? false,
              requiredMessage: text.recommendRequired,
            }}
            onConfirm={(reason) => {
              const target = recommending.target;
              if (!target) {
                return;
              }
              recommend.mutate(
                { quotationId: target.id, reason },
                {
                  onSuccess: () => {
                    recommending.hide();
                    toast.success(fill(text.recommendDone, { supplier: target.supplier }));
                  },
                },
              );
            }}
          >
            {recommending.target?.cheapest ? text.recommendBodyCheapest : text.recommendBodyNotCheapest}
          </ConfirmDialog>
          <ConfirmDialog
            key={`withdraw-${withdrawing.seq}`}
            open={withdrawing.open}
            onClose={withdrawing.hide}
            title={fill(text.withdrawTitle, { supplier: withdrawing.target?.supplier ?? "" })}
            confirmLabel={text.withdrawConfirm}
            busyLabel={t.procurement.working}
            destructive
            pending={withdraw.isPending}
            error={withdraw.error ? describeError(withdraw.error, t) : null}
            reason={{ label: text.withdrawReason, hint: text.withdrawHint, max: NOTE_MAX }}
            onConfirm={(reason) => {
              const target = withdrawing.target;
              if (!target) {
                return;
              }
              withdraw.mutate(
                { quotationId: target.id, reason },
                {
                  onSuccess: () => {
                    withdrawing.hide();
                    toast.success(fill(text.withdrawDone, { supplier: target.supplier }));
                  },
                },
              );
            }}
          >
            {text.withdrawBody}
          </ConfirmDialog>
        </>
      )}
    </>
  );
}

function QuotationRow({
  requestId,
  quotation,
  canManage,
  busy,
  onRecommend,
  onTakeBack,
  onCorrect,
  onWithdraw,
}: {
  requestId: string;
  quotation: Quotation;
  /** This person works on the request, and its quotations can still be changed. */
  canManage: boolean;
  busy: boolean;
  onRecommend: () => void;
  onTakeBack: () => void;
  onCorrect: () => void;
  onWithdraw: () => void;
}) {
  const t = useT();
  const text = t.procurement.quotations;
  const id = useId();
  const [showScans, setShowScans] = useState(false);
  const mayChange = canManage && !quotation.withdrawn;
  const facts = [
    fill(text.quotedOn, { day: formatDay(quotation.quotedOn) }),
    quotation.validUntil ? fill(text.validUntil, { day: formatDay(quotation.validUntil) }) : null,
    quotation.supplierReference ? fill(text.reference, { reference: quotation.supplierReference }) : null,
    quotation.addedBy ? fill(text.addedBy, { name: quotation.addedBy.displayName }) : null,
  ].filter(Boolean);
  // Somebody who only reads is not shown an empty box of scans.
  const hasScans = quotation.fileCount > 0 || mayChange;

  const more: RowAction[] = mayChange
    ? [
        { key: "correct", label: text.correct, icon: Pencil, onSelect: onCorrect },
        ...(quotation.recommended
          ? [{ key: "unrecommend", label: text.unrecommend, icon: StarOff, onSelect: onTakeBack }]
          : []),
        { key: "withdraw", label: text.withdraw, icon: Ban, destructive: true, onSelect: onWithdraw },
      ]
    : [];

  return (
    <div
      className="space-y-3 px-4 py-4 sm:px-5"
      data-testid="quotation"
      data-withdrawn={quotation.withdrawn}
      data-recommended={quotation.recommended}
    >
      <div className="flex items-start gap-3">
        <div className="min-w-0 flex-1 space-y-1.5">
          <p className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
            <span
              className={cn(
                "min-w-0 text-sm font-semibold break-words",
                quotation.withdrawn && "text-muted-foreground line-through",
              )}
            >
              {quotation.supplier}
            </span>
            <span
              className={cn(
                "text-sm font-semibold tabular-nums",
                quotation.withdrawn && "text-muted-foreground line-through",
              )}
              data-testid="quotation-amount"
            >
              {formatRupees(quotation.amount)}
            </span>
          </p>
          {(quotation.recommended || quotation.cheapest || quotation.expired || quotation.withdrawn) && (
            <p className="flex flex-wrap items-center gap-1.5">
              {quotation.recommended && <StatusBadge tone="success">{text.recommended}</StatusBadge>}
              {quotation.cheapest && !quotation.withdrawn && <StatusBadge tone="info">{text.cheapest}</StatusBadge>}
              {quotation.expired && !quotation.withdrawn && <StatusBadge tone="warning">{text.expired}</StatusBadge>}
              {quotation.withdrawn && <StatusBadge>{text.withdrawnMark}</StatusBadge>}
            </p>
          )}
          <p className="text-xs leading-relaxed break-words text-muted-foreground">{facts.join(" · ")}</p>
          {quotation.note && (
            <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{quotation.note}</p>
          )}
          {quotation.recommended && quotation.recommendationReason && (
            <p className="border-l-2 border-emerald-400 pl-3 text-sm leading-relaxed break-words whitespace-pre-wrap dark:border-emerald-700">
              {fill(text.why, { reason: quotation.recommendationReason })}
            </p>
          )}
          {quotation.withdrawn && (
            <>
              <p className="text-xs leading-relaxed text-muted-foreground">
                {quotation.withdrawnBy
                  ? fill(text.withdrawnBy, {
                      name: quotation.withdrawnBy.displayName,
                      when: quotation.withdrawnAt ? formatDateTime(quotation.withdrawnAt) : "",
                    })
                  : fill(text.withdrawnOn, { when: quotation.withdrawnAt ? formatDateTime(quotation.withdrawnAt) : "" })}
              </p>
              {quotation.withdrawnReason && (
                <p className="border-l-2 border-border pl-3 text-sm leading-relaxed break-words whitespace-pre-wrap text-muted-foreground">
                  {quotation.withdrawnReason}
                </p>
              )}
            </>
          )}
        </div>
        <RowActions name={quotation.supplier} actions={more} />
      </div>

      {(hasScans || (mayChange && !quotation.recommended)) && (
        <div className="flex flex-wrap items-center gap-2">
          {mayChange && !quotation.recommended && (
            <Button
              size="sm"
              variant="outline"
              className="h-8"
              disabled={busy}
              aria-label={fill(text.recommendNamed, { supplier: quotation.supplier })}
              onClick={onRecommend}
            >
              <Star aria-hidden="true" />
              {text.recommend}
            </Button>
          )}
          {hasScans && (
            <Button
              size="sm"
              variant="ghost"
              className="h-8"
              aria-expanded={showScans}
              aria-controls={`${id}-scans`}
              onClick={() => setShowScans(!showScans)}
            >
              {fill(text.scansCount, { count: quotation.fileCount })}
              <ChevronDown aria-hidden="true" className={cn("transition-transform", showScans && "rotate-180")} />
            </Button>
          )}
        </div>
      )}

      {hasScans && (
        <div id={`${id}-scans`} hidden={!showScans}>
          {showScans && (
            <FilesCard
              owner={{ kind: "quotations", requestId, id: quotation.id }}
              title={fill(text.scansOf, { supplier: quotation.supplier })}
              empty={mayChange ? text.scansEmpty : text.scansEmptyReader}
              canManage={mayChange}
              max={QUOTATION_FILES_MAX}
            />
          )}
        </div>
      )}
    </div>
  );
}
