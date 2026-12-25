"use client";

import Link from "next/link";
import { Plus, Truck, Undo2 } from "lucide-react";
import { toast } from "sonner";

import { DetailCard } from "@/components/detail";
import { TransferFormSheet } from "@/components/transfers/transfer-form-sheet";
import { TransferStatusBadge } from "@/components/transfers/transfer-row";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import type { Case, CaseTransfer } from "@/lib/api/types";
import { formatDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { whereabouts } from "@/lib/transfers/rules";
import { usePanel } from "@/lib/use-panel";

/**
 * Where the equipment of a case is. Everyone who sees the case sees each transfer and where
 * its item is now; those who look after transfers can open them and ask for one right here,
 * with the equipment of the case already filled in.
 */
export function CaseTransfers({
  item,
  transfers,
  pending,
  failed,
  onRetry,
}: {
  item: Case;
  transfers: readonly CaseTransfer[];
  pending: boolean;
  failed: boolean;
  onRetry: () => void;
}) {
  const t = useT();
  const text = t.cases.transfers;
  const { institutionId, can } = useWorkspace();
  const mayOpen = can("institution.transfer.view");
  const mayManage = can("institution.transfer.manage");
  const requestForm = usePanel<null>();

  // Somebody who only follows the case is not shown an empty box about transfers.
  if (!mayManage && transfers.length === 0 && !failed) {
    return null;
  }

  return (
    <>
      <DetailCard
        title={text.title}
        count={transfers.length}
        testId="case-transfers"
        actions={
          mayManage ? (
            <Button size="sm" variant="outline" className="h-8" onClick={() => requestForm.show(null)}>
              <Plus aria-hidden="true" />
              {text.request}
            </Button>
          ) : undefined
        }
      >
        {pending ? (
          <div role="status" aria-label={t.app.loading} className="space-y-3">
            <Skeleton className="h-4 w-2/3" />
            <Skeleton className="h-4 w-1/2" />
          </div>
        ) : failed ? (
          <p role="alert" className="flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
            {text.loadFailed}
            <Button variant="outline" size="sm" className="h-8" onClick={onRetry}>
              {t.common.tryAgain}
            </Button>
          </p>
        ) : transfers.length === 0 ? (
          <p className="text-sm text-muted-foreground">{text.empty}</p>
        ) : (
          <ul className="space-y-4">
            {transfers.map((transfer) => {
              const Icon = transfer.returnOf ? Undo2 : Truck;
              const what = <span className="text-sm font-medium break-words">{transfer.itemDescription}</span>;
              return (
                <li key={transfer.id} className="flex items-start gap-3" data-testid="case-transfer">
                  <Icon aria-hidden="true" className="mt-0.5 size-4 shrink-0 text-muted-foreground" />
                  <div className="min-w-0 flex-1 space-y-1">
                    <p className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
                      {mayOpen ? (
                        <Link
                          href={routes.transfer(institutionId, transfer.id)}
                          className="min-w-0 rounded-sm underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50"
                        >
                          {what}
                        </Link>
                      ) : (
                        what
                      )}
                      <TransferStatusBadge status={transfer.status} />
                    </p>
                    {transfer.status !== "WITHDRAWN" && (
                      <p className="text-sm break-words" data-testid="case-transfer-where">
                        {whereabouts(transfer, t.transfers.where, formatDay)}
                      </p>
                    )}
                    <p className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
                      <span className="font-mono">{transfer.transferNumber}</span>
                      {transfer.returnOf && (
                        <>
                          <span aria-hidden="true">·</span>
                          <span>{fill(t.transfers.returnOf, { number: transfer.returnOf.transferNumber })}</span>
                        </>
                      )}
                      <span aria-hidden="true">·</span>
                      <span className="break-words">
                        {fill(t.transfers.route, { from: transfer.from.name, to: transfer.to.name })}
                      </span>
                    </p>
                  </div>
                </li>
              );
            })}
          </ul>
        )}
      </DetailCard>

      {mayManage && (
        <TransferFormSheet
          key={requestForm.seq}
          open={requestForm.open}
          onClose={requestForm.hide}
          existing={null}
          forCase={{
            id: item.id,
            caseNumber: item.caseNumber,
            equipment: item.asset
              ? { id: item.asset.id, assetNumber: item.asset.assetNumber, description: item.equipmentDescription }
              : null,
            start: {
              assetId: item.asset?.id,
              itemDescription: item.equipmentDescription,
              // With an asset the register's own number is used.
              itemIdentifier: item.asset ? null : item.equipmentIdentifier,
              // Equipment is usually where its case says the problem is.
              fromLocationId: item.location?.active ? item.location.id : null,
            },
          }}
          onSaved={(saved) => {
            requestForm.hide();
            toast.success(fill(text.requested, { number: saved.transferNumber, case: item.caseNumber }));
          }}
        />
      )}
    </>
  );
}
