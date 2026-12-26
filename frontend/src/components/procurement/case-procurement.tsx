"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { Plus } from "lucide-react";
import { toast } from "sonner";

import { DetailCard } from "@/components/detail";
import { ProcurementIcon, ProcurementStatusBadge, YourTurnBadge } from "@/components/procurement/procurement-badges";
import { RequestFormSheet } from "@/components/procurement/request-form-sheet";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import type { Case } from "@/lib/api/types";
import { formatDay, formatRupees, todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useCaseProcurement } from "@/lib/procurement/queries";
import { seesProcurement, standing } from "@/lib/procurement/rules";
import { routes } from "@/lib/routes";
import { useNow } from "@/lib/use-now";
import { usePanel } from "@/lib/use-panel";

/**
 * What was asked to be bought for a case, with how far each request is. Shown to those who
 * have to do with procurement; everyone else reads in the case's history how the purchase
 * is going. A request can be written right here, with the case and its equipment filled in.
 */
export function CaseProcurement({ item }: { item: Case }) {
  const t = useT();
  const text = t.procurement;
  const router = useRouter();
  const { institutionId, can } = useWorkspace();
  const allowed = seesProcurement(can);
  const canRequest = can("institution.procurement.request");
  const requests = useCaseProcurement(institutionId, item.id, allowed);
  const form = usePanel<null>();
  const now = useNow();
  const today = now > 0 ? todayAsDay(new Date(now)) : "";
  const finished = item.status === "CLOSED" || item.status === "CANCELLED";
  const mayWrite = canRequest && !finished;
  const rows = requests.data ?? [];

  // Nothing bought and nothing to buy: no empty box on the page.
  if (!allowed || (!mayWrite && rows.length === 0 && !requests.isError)) {
    return null;
  }

  return (
    <>
      <DetailCard
        title={text.forCase.title}
        count={rows.length}
        testId="case-procurement"
        actions={
          mayWrite ? (
            <Button size="sm" variant="outline" className="h-8" onClick={() => form.show(null)}>
              <Plus aria-hidden="true" />
              {text.forCase.write}
            </Button>
          ) : undefined
        }
      >
        {requests.isPending ? (
          <div role="status" aria-label={t.app.loading} className="space-y-3">
            <Skeleton className="h-4 w-2/3" />
            <Skeleton className="h-4 w-1/2" />
          </div>
        ) : requests.isError && !requests.data ? (
          <p role="alert" className="flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
            {text.forCase.loadFailed}
            <Button variant="outline" size="sm" className="h-8" onClick={() => void requests.refetch()}>
              {t.common.tryAgain}
            </Button>
          </p>
        ) : rows.length === 0 ? (
          <p className="text-sm text-muted-foreground">{text.forCase.empty}</p>
        ) : (
          <ul className="space-y-4">
            {rows.map((request) => (
              <li key={request.id} className="flex items-start gap-3" data-testid="case-request">
                <ProcurementIcon kind={request.kind} className="mt-0.5 size-4 shrink-0 text-muted-foreground" />
                <div className="min-w-0 flex-1 space-y-1">
                  <p className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
                    <Link
                      href={routes.procurementRequest(institutionId, request.id)}
                      className="min-w-0 rounded-sm text-sm font-medium break-words underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50"
                    >
                      {request.title}
                    </Link>
                    <span className="flex flex-wrap items-center gap-1.5">
                      {request.canDecide && <YourTurnBadge />}
                      <ProcurementStatusBadge status={request.status} />
                    </span>
                  </p>
                  <p className="text-sm break-words">
                    {standing(request, today, text.standing, (day) => formatDay(day))}
                  </p>
                  <p className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
                    <span className="font-mono">{request.requestNumber}</span>
                    {request.items.length > 0 && (
                      <>
                        <span aria-hidden="true">·</span>
                        <span className="tabular-nums">{formatRupees(request.estimatedTotal)}</span>
                      </>
                    )}
                    {request.requestedBy && (
                      <>
                        <span aria-hidden="true">·</span>
                        <span className="break-words">{fill(text.row.by, { name: request.requestedBy.displayName })}</span>
                      </>
                    )}
                  </p>
                </div>
              </li>
            ))}
          </ul>
        )}
      </DetailCard>

      {mayWrite && (
        <RequestFormSheet
          key={form.seq}
          open={form.open}
          onClose={form.hide}
          existing={null}
          forCase={{ id: item.id, caseNumber: item.caseNumber, title: item.title }}
          forAsset={
            item.asset
              ? { id: item.asset.id, assetNumber: item.asset.assetNumber, description: item.equipmentDescription }
              : null
          }
          onSaved={(saved) => {
            form.hide();
            toast.success(fill(text.form.drafted, { number: saved.requestNumber }));
            router.push(routes.procurementRequest(institutionId, saved.id));
          }}
        />
      )}
    </>
  );
}
