"use client";

import { useState } from "react";
import Link from "next/link";
import { Plus } from "lucide-react";
import { toast } from "sonner";

import { WorkSheet } from "@/components/assets/work-sheet";
import { ConfirmDialog } from "@/components/confirm-dialog";
import { DetailCard } from "@/components/detail";
import { ErrorState } from "@/components/states/error-state";
import { StatusBadge } from "@/components/status-badge";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { Spinner } from "@/components/ui/spinner";
import { describeError } from "@/lib/api/error-messages";
import type { Asset, AssetStoryEntry, AssetWork as Work } from "@/lib/api/types";
import { REASON_MAX } from "@/lib/assets/asset-schema";
import { useAssetWork, useWithdrawWork } from "@/lib/assets/queries";
import { formatDay, formatRupees } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { usePanel } from "@/lib/use-panel";

/**
 * The work done on an asset, the latest first: repairs, services, upgrades, inspections.
 * A record is never edited. A wrong one is withdrawn, stays listed and marked, and the right
 * one is written down again.
 */
export function AssetWork({
  asset,
  canManage,
  cases,
}: {
  asset: Asset;
  /** Whether work can be written down or withdrawn: by those who keep the register, while the asset is still there. */
  canManage: boolean;
  cases: readonly AssetStoryEntry[];
}) {
  const t = useT();
  const text = t.assets.work;
  const { institutionId, can } = useWorkspace();
  const mayOpenCases = can("institution.case.view-all");
  const work = useAssetWork(institutionId, asset.id);
  const withdraw = useWithdrawWork(institutionId, asset.id);
  const form = usePanel<null>();
  const [withdrawing, setWithdrawing] = useState<Work | null>(null);
  useCloseOnLeave(() => setWithdrawing(null));

  const records = work.data?.pages.flatMap((page) => page.content) ?? [];
  const standing = records.filter((record) => !record.withdrawn).length;

  return (
    <>
      <DetailCard
        title={text.title}
        count={standing}
        testId="asset-work"
        actions={
          canManage ? (
            <Button size="sm" variant="outline" className="h-8" onClick={() => form.show(null)}>
              <Plus aria-hidden="true" />
              {text.add}
            </Button>
          ) : undefined
        }
      >
        {work.isPending ? (
          <div role="status" aria-label={t.app.loading} className="space-y-3">
            <Skeleton className="h-4 w-2/3" />
            <Skeleton className="h-4 w-1/2" />
          </div>
        ) : work.isError && records.length === 0 ? (
          <ErrorState
            className="border-0 py-6"
            title={text.loadFailed}
            error={work.error}
            onRetry={() => void work.refetch()}
            retrying={work.isFetching}
          />
        ) : records.length === 0 ? (
          <p className="text-sm text-muted-foreground">{text.empty}</p>
        ) : (
          <>
            <ul className="space-y-5">
              {records.map((record) => {
                const kind = t.maintenanceKinds[record.kind] ?? record.kind;
                const day = formatDay(record.performedOn);
                return (
                  <li
                    key={record.id}
                    className="flex flex-wrap items-start justify-between gap-x-4 gap-y-2"
                    data-testid="work-record"
                    data-withdrawn={record.withdrawn}
                  >
                    <div className="min-w-0 flex-1 basis-64 space-y-1">
                      <p className="flex flex-wrap items-center gap-x-2 gap-y-1">
                        <span className="text-sm font-semibold">{kind}</span>
                        <span className="text-sm text-muted-foreground">{day}</span>
                        {record.withdrawn && <StatusBadge>{text.withdrawnMark}</StatusBadge>}
                      </p>
                      <p
                        className={
                          record.withdrawn
                            ? "text-sm leading-relaxed break-words whitespace-pre-wrap text-muted-foreground line-through"
                            : "text-sm leading-relaxed break-words whitespace-pre-wrap"
                        }
                      >
                        {record.description}
                      </p>
                      <p className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
                        <span className="break-words">{fill(text.by, { name: record.performedBy })}</span>
                        {record.cost !== null && (
                          <>
                            <span aria-hidden="true">·</span>
                            <span className="tabular-nums">{formatRupees(record.cost)}</span>
                          </>
                        )}
                        {record.linkedCase && (
                          <>
                            <span aria-hidden="true">·</span>
                            {mayOpenCases ? (
                              <Link
                                href={routes.case(institutionId, record.linkedCase.id)}
                                className="rounded-sm underline underline-offset-4 outline-none hover:text-foreground focus-visible:ring-3 focus-visible:ring-ring/50"
                              >
                                {fill(text.underCase, { number: record.linkedCase.caseNumber })}
                              </Link>
                            ) : (
                              <span>{fill(text.underCase, { number: record.linkedCase.caseNumber })}</span>
                            )}
                          </>
                        )}
                        {record.recordedBy && (
                          <>
                            <span aria-hidden="true">·</span>
                            <span>{fill(text.recordedBy, { name: record.recordedBy.displayName })}</span>
                          </>
                        )}
                      </p>
                      {record.withdrawn && (
                        <div className="space-y-1 pt-0.5">
                          {record.withdrawnBy && (
                            <p className="text-xs text-muted-foreground">
                              {fill(text.withdrawnBy, { name: record.withdrawnBy.displayName })}
                            </p>
                          )}
                          {record.withdrawnReason && (
                            <p className="border-l-2 border-border pl-3 text-sm break-words whitespace-pre-wrap text-muted-foreground">
                              {record.withdrawnReason}
                            </p>
                          )}
                        </div>
                      )}
                    </div>
                    {canManage && !record.withdrawn && (
                      <Button
                        variant="ghost"
                        size="sm"
                        className="h-8 shrink-0"
                        aria-label={`${text.withdrawAction}: ${fill(text.named, { kind, day })}`}
                        onClick={() => {
                          withdraw.reset();
                          setWithdrawing(record);
                        }}
                      >
                        {text.withdrawAction}
                      </Button>
                    )}
                  </li>
                );
              })}
            </ul>
            {work.hasNextPage && (
              <Button
                variant="outline"
                className="mt-5"
                disabled={work.isFetchingNextPage}
                onClick={() => void work.fetchNextPage()}
              >
                {work.isFetchingNextPage && <Spinner aria-hidden="true" />}
                {work.isFetchingNextPage ? t.common.loadingMore : text.showMore}
              </Button>
            )}
          </>
        )}
      </DetailCard>

      {canManage && (
        <WorkSheet
          key={form.seq}
          open={form.open}
          onClose={form.hide}
          asset={asset}
          cases={cases}
          onSaved={() => {
            form.hide();
            toast.success(text.form.done);
          }}
        />
      )}

      <ConfirmDialog
        open={withdrawing !== null}
        onClose={() => setWithdrawing(null)}
        title={text.withdrawTitle}
        confirmLabel={text.withdrawConfirm}
        busyLabel={text.withdrawing}
        destructive
        pending={withdraw.isPending}
        error={withdraw.error ? describeError(withdraw.error, t) : null}
        reason={{ label: text.withdrawReason, hint: text.withdrawReasonHint, max: REASON_MAX }}
        onConfirm={(reason) => {
          if (!withdrawing) {
            return;
          }
          withdraw.mutate(
            { recordId: withdrawing.id, reason: reason ?? "" },
            {
              onSuccess: () => {
                setWithdrawing(null);
                toast.success(text.withdrawn);
              },
            },
          );
        }}
      >
        {text.withdrawBody}
      </ConfirmDialog>
    </>
  );
}
