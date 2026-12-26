"use client";

import { useState } from "react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import {
  ArrowLeftRight,
  Ban,
  CircleAlert,
  HeartPulse,
  MapPin,
  Pencil,
  ShoppingCart,
  Trash2,
  Undo2,
  UserPlus,
  Wrench,
  type LucideIcon,
} from "lucide-react";
import { toast } from "sonner";

import { AssetChangeSheet } from "@/components/assets/asset-change-sheet";
import { AssetStatusBadge, ConditionBadge, WarrantyBadge } from "@/components/assets/asset-badges";
import { AssetFormSheet } from "@/components/assets/asset-form-sheet";
import { AssetStory } from "@/components/assets/asset-story";
import { AssetWork } from "@/components/assets/asset-work";
import { DisposeSheet } from "@/components/assets/dispose-sheet";
import { GiveSheet } from "@/components/assets/give-sheet";
import { TakeBackSheet } from "@/components/assets/take-back-sheet";
import { CaseFormSheet } from "@/components/cases/case-form-sheet";
import { ConfirmDialog } from "@/components/confirm-dialog";
import { BackLink, DetailCard, DetailSkeleton, Fact } from "@/components/detail";
import { RowActions, type RowAction } from "@/components/lists/row-actions";
import { Notice } from "@/components/notice";
import { RecordHistory } from "@/components/record-history";
import { ErrorState } from "@/components/states/error-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { RequestFormSheet } from "@/components/procurement/request-form-sheet";
import { TransferFormSheet } from "@/components/transfers/transfer-form-sheet";
import { Button } from "@/components/ui/button";
import { isApiError } from "@/lib/api/client";
import { describeError } from "@/lib/api/error-messages";
import type { Asset } from "@/lib/api/types";
import { REASON_MAX, type ChangeKind } from "@/lib/assets/asset-schema";
import { useAsset, useAssetStory, useWithdrawAsset } from "@/lib/assets/queries";
import {
  assetActions,
  awayTransfer,
  casesOf,
  inRegister,
  warrantyStanding,
  whereaboutsOf,
  whereSentence,
} from "@/lib/assets/rules";
import { formatDateTime, formatDay, formatRupees, todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { queryKeys } from "@/lib/query-keys";
import { routes } from "@/lib/routes";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { usePanel } from "@/lib/use-panel";

/** One piece of equipment: who has it and where it is, what it is, and everything done with it. */
export function AssetDetailScreen() {
  const t = useT();
  const text = t.assets.detail;
  const { assetId } = useParams<{ assetId: string }>();
  const { institutionId, can } = useWorkspace();
  const allowed = can("institution.asset.view");
  const found = useAsset(institutionId, assetId, allowed);

  if (!allowed) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }

  const back = <BackLink href={routes.assets(institutionId)}>{text.back}</BackLink>;

  if (found.isPending) {
    return (
      <>
        {back}
        <DetailSkeleton />
      </>
    );
  }
  if (!found.data) {
    // Equipment of another institution is answered exactly like equipment that does not exist.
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
      <Loaded asset={found.data} />
    </>
  );
}

function Loaded({ asset }: { asset: Asset }) {
  const t = useT();
  const text = t.assets.detail;
  const router = useRouter();
  const queryClient = useQueryClient();
  const { institutionId, can } = useWorkspace();
  const canManage = can("institution.asset.manage");
  const may = assetActions(asset, canManage);
  const here = inRegister(asset.status);
  const mayReport = here && can("institution.case.report");
  const mayTransfer = here && can("institution.transfer.manage");
  // A repair by someone outside, a part, or a replacement: asked for with this equipment named.
  const mayBuy = here && can("institution.procurement.request");
  const number = asset.assetNumber;
  const held = asset.assignment !== null;

  const story = useAssetStory(institutionId, asset.id);
  const entries = story.data ?? [];
  const withdraw = useWithdrawAsset(institutionId, asset.id);

  const giveForm = usePanel<null>();
  const takeBackForm = usePanel<null>();
  const changeForm = usePanel<ChangeKind>();
  const editForm = usePanel<null>();
  const disposeForm = usePanel<null>();
  const reportForm = usePanel<null>();
  const transferForm = usePanel<null>();
  const buyForm = usePanel<null>();
  const [withdrawing, setWithdrawing] = useState(false);
  useCloseOnLeave(() => setWithdrawing(false));

  const [today] = useState(() => todayAsDay());
  const warranty = warrantyStanding(asset.warrantyUntil, today);
  const travelling = awayTransfer(asset.away, entries);
  const transferHref =
    travelling && can("institution.transfer.view") ? routes.transfer(institutionId, travelling.id) : null;

  // --- the buttons at the top: the usual step, and the rest in a menu
  const next: { label: string; icon: LucideIcon; onClick: () => void } | null = may.takeBack
    ? { label: t.assets.takeBack.action, icon: Undo2, onClick: () => takeBackForm.show(null) }
    : may.give
      ? { label: t.assets.give.action, icon: UserPlus, onClick: () => giveForm.show(null) }
      : null;

  const more: RowAction[] = [
    ...(may.give && held
      ? [{ key: "pass-on", label: t.assets.give.passOn, icon: UserPlus as LucideIcon, onSelect: () => giveForm.show(null) }]
      : []),
    ...(may.move
      ? [
          {
            key: "move",
            label: t.assets.change.location.action,
            icon: MapPin as LucideIcon,
            onSelect: () => changeForm.show("location"),
          },
        ]
      : []),
    ...(may.status
      ? [
          {
            key: "status",
            label: t.assets.change.status.action,
            icon: Wrench as LucideIcon,
            onSelect: () => changeForm.show("status"),
          },
        ]
      : []),
    ...(may.condition
      ? [
          {
            key: "condition",
            label: t.assets.change.condition.action,
            icon: HeartPulse as LucideIcon,
            onSelect: () => changeForm.show("condition"),
          },
        ]
      : []),
    ...(may.correct
      ? [{ key: "edit", label: text.edit, icon: Pencil as LucideIcon, onSelect: () => editForm.show(null) }]
      : []),
    ...(mayReport
      ? [{ key: "report", label: text.report, icon: CircleAlert as LucideIcon, onSelect: () => reportForm.show(null) }]
      : []),
    ...(mayTransfer
      ? [
          {
            key: "transfer",
            label: text.transfer,
            icon: ArrowLeftRight as LucideIcon,
            onSelect: () => transferForm.show(null),
          },
        ]
      : []),
    ...(mayBuy
      ? [
          {
            key: "buy",
            label: t.procurement.forAsset.action,
            icon: ShoppingCart as LucideIcon,
            onSelect: () => buyForm.show(null),
          },
        ]
      : []),
    ...(may.dispose
      ? [
          {
            key: "dispose",
            label: t.assets.dispose.action,
            icon: Trash2 as LucideIcon,
            destructive: true,
            onSelect: () => disposeForm.show(null),
          },
        ]
      : []),
    ...(may.withdraw
      ? [
          {
            key: "withdraw",
            label: t.assets.withdraw.action,
            icon: Ban as LucideIcon,
            destructive: true,
            onSelect: () => {
              withdraw.reset();
              setWithdrawing(true);
            },
          },
        ]
      : []),
  ];

  const warrantyWords =
    warranty.standing === "none" || !asset.warrantyUntil
      ? t.assets.warranty.none
      : fill(t.assets.warranty[warranty.standing], { day: formatDay(asset.warrantyUntil) });
  const daysLeft =
    here && warranty.standing === "soon" && warranty.daysLeft !== null
      ? warranty.daysLeft === 0
        ? t.assets.warranty.lastDay
        : warranty.daysLeft === 1
          ? t.assets.warranty.oneDayLeft
          : fill(t.assets.warranty.daysLeft, { days: warranty.daysLeft })
      : null;
  const missing = <span className="text-muted-foreground">{text.notRecorded}</span>;

  return (
    <>
      <div className="mb-5 flex flex-wrap items-start justify-between gap-x-6 gap-y-4">
        <div className="min-w-0 space-y-2">
          <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm text-muted-foreground">
            <span className="font-mono">{number}</span>
            <span aria-hidden="true">·</span>
            <span>{t.assetCategories[asset.category] ?? asset.category}</span>
          </p>
          <h1 className="text-2xl font-semibold tracking-tight break-words text-balance">{asset.description}</h1>
          <p className="flex flex-wrap items-center gap-1.5" data-testid="asset-state">
            <AssetStatusBadge status={asset.status} />
            {here && <ConditionBadge condition={asset.condition} />}
            {here && <WarrantyBadge warrantyUntil={asset.warrantyUntil} />}
          </p>
        </div>
        {(next || more.length > 0) && (
          <div className="flex flex-wrap items-center gap-2">
            {next && (
              <Button onClick={next.onClick}>
                <next.icon aria-hidden="true" />
                {next.label}
              </Button>
            )}
            {more.length > 0 && <RowActions name={number} label={text.more} actions={more} />}
          </div>
        )}
      </div>

      <div className="space-y-5">
        {asset.status === "DISPOSED" && asset.disposal && (
          <Notice title={text.disposed}>
            {fill(text.disposedBody, {
              method: t.disposalMethods[asset.disposal.method] ?? asset.disposal.method,
              day: formatDay(asset.disposal.disposedOn),
              reason: asset.disposal.reason,
            })}
            {asset.disposal.reference && (
              <span className="mt-1 block">{fill(text.disposedReference, { reference: asset.disposal.reference })}</span>
            )}
          </Notice>
        )}
        {asset.status === "WITHDRAWN" && (
          <Notice title={text.withdrawn}>{fill(text.withdrawnBody, { reason: asset.withdrawnReason ?? "" })}</Notice>
        )}

        <section
          aria-labelledby="where-title"
          className="rounded-xl border bg-card p-4 sm:p-5"
          data-testid="whereabouts"
          data-held={held}
        >
          <h2 id="where-title" className="flex items-center gap-2 text-sm font-medium text-muted-foreground">
            <MapPin aria-hidden="true" className="size-4" />
            {t.assets.where.title}
          </h2>
          <p className="mt-1.5 text-lg leading-snug font-semibold break-words text-pretty">
            {whereSentence(whereaboutsOf(asset, t.disposalMethods), t.assets.where, formatDay)}
          </p>
          {here && asset.assignment && (
            <p className="mt-2 text-sm text-muted-foreground">
              {fill(text.since, { day: formatDay(asset.assignment.assignedOn) })}
            </p>
          )}
          {here && asset.assignment?.note && (
            <p className="mt-1 text-sm break-words whitespace-pre-wrap text-muted-foreground">
              {fill(text.holderNote, { note: asset.assignment.note })}
            </p>
          )}
          {here && asset.away && transferHref && (
            <p className="mt-2 text-sm">
              <Link
                href={transferHref}
                className="rounded-sm font-medium text-foreground underline underline-offset-4 outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
              >
                {fill(t.assets.openTransfer, { number: asset.away.reference })}
              </Link>
            </p>
          )}
        </section>

        <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_20rem]">
          <div className="min-w-0 space-y-5">
            <DetailCard title={text.about} testId="asset-about">
              <dl className="grid gap-4 sm:grid-cols-2">
                <Fact label={text.category}>{t.assetCategories[asset.category] ?? asset.category}</Fact>
                <Fact label={text.condition}>{t.assetConditions[asset.condition] ?? asset.condition}</Fact>
                <Fact label={text.inventoryNumber}>
                  {asset.inventoryNumber ? <span className="font-mono break-all">{asset.inventoryNumber}</span> : missing}
                </Fact>
                <Fact label={text.serialNumber}>
                  {asset.serialNumber ? <span className="font-mono break-all">{asset.serialNumber}</span> : missing}
                </Fact>
                {asset.notes && (
                  <Fact label={text.notes} wide>
                    <span className="whitespace-pre-wrap">{asset.notes}</span>
                  </Fact>
                )}
              </dl>
            </DetailCard>

            <DetailCard title={text.purchase} testId="asset-purchase">
              <dl className="grid gap-4 sm:grid-cols-2">
                <Fact label={text.purchasedOn}>{asset.purchasedOn ? formatDay(asset.purchasedOn) : missing}</Fact>
                <Fact label={text.supplier}>{asset.supplier ?? missing}</Fact>
                <Fact label={text.purchaseCost}>
                  {asset.purchaseCost !== null ? (
                    <span className="tabular-nums">{formatRupees(asset.purchaseCost)}</span>
                  ) : (
                    missing
                  )}
                </Fact>
                <Fact label={text.purchaseReference}>{asset.purchaseReference ?? missing}</Fact>
                <Fact label={text.warranty} wide>
                  <span data-testid="asset-warranty" data-standing={warranty.standing}>
                    {warranty.standing === "none" ? <span className="text-muted-foreground">{warrantyWords}</span> : warrantyWords}
                    {daysLeft && <span className="text-muted-foreground"> · {daysLeft}</span>}
                  </span>
                </Fact>
              </dl>
            </DetailCard>

            <AssetWork asset={asset} canManage={may.work} cases={casesOf(entries)} />

            <AssetStory
              entries={entries}
              pending={story.isPending}
              error={story.isError && entries.length === 0 ? story.error : null}
              onRetry={() => void story.refetch()}
              retrying={story.isFetching}
            />

            <RecordHistory kind="assets" id={asset.id} words={t.assets.history} friendlyDays />
          </div>

          <DetailCard title={text.facts}>
            <dl className="space-y-4" data-testid="asset-facts">
              <Fact label={text.registeredBy}>{asset.registeredBy?.displayName ?? text.formerMember}</Fact>
              <Fact label={text.registeredOn}>{formatDateTime(asset.createdAt)}</Fact>
              <Fact label={text.updated}>{formatDateTime(asset.updatedAt)}</Fact>
            </dl>
          </DetailCard>
        </div>
      </div>

      {/*
        The forms stay on the page for whoever keeps the register, whatever the asset allows
        right now: a form that saved "taken back" or "disposed of" must still be there to
        close itself and say so, although that step is no longer offered.
      */}
      {canManage && (
        <GiveSheet
          key={`give-${giveForm.seq}`}
          open={giveForm.open}
          onClose={giveForm.hide}
          asset={asset}
          onSaved={(saved) => {
            giveForm.hide();
            const holder = saved.assignment?.holder?.name ?? saved.assignment?.department?.name ?? "";
            toast.success(fill(t.assets.give.done, { number, holder }));
          }}
        />
      )}

      {canManage && (
        <TakeBackSheet
          key={`back-${takeBackForm.seq}`}
          open={takeBackForm.open}
          onClose={takeBackForm.hide}
          asset={asset}
          onSaved={() => {
            takeBackForm.hide();
            toast.success(fill(t.assets.takeBack.done, { number }));
          }}
        />
      )}

      {canManage && (
        <AssetChangeSheet
          key={`change-${changeForm.seq}`}
          open={changeForm.open}
          onClose={changeForm.hide}
          kind={changeForm.target ?? "location"}
          asset={asset}
          onSaved={(_saved, value) => {
            changeForm.hide();
            toast.success(fill(t.assets.change[changeForm.target ?? "location"].done, { number, value }));
          }}
        />
      )}

      {canManage && (
        <AssetFormSheet
          key={`edit-${editForm.seq}`}
          open={editForm.open}
          onClose={editForm.hide}
          existing={asset}
          onSaved={(saved) => {
            editForm.hide();
            toast.success(fill(t.assets.form.saved, { number: saved.assetNumber }));
          }}
        />
      )}

      {canManage && (
        <DisposeSheet
          key={`dispose-${disposeForm.seq}`}
          open={disposeForm.open}
          onClose={disposeForm.hide}
          asset={asset}
          onSaved={() => {
            disposeForm.hide();
            toast.success(fill(t.assets.dispose.done, { number }));
          }}
        />
      )}

      {mayReport && (
        <CaseFormSheet
          key={`report-${reportForm.seq}`}
          open={reportForm.open}
          onClose={reportForm.hide}
          existing={null}
          about={{ id: asset.id, assetNumber: number, description: asset.description }}
          onSaved={(saved) => {
            reportForm.hide();
            // The case now belongs to the story of this equipment.
            void queryClient.invalidateQueries({ queryKey: queryKeys.assetStory(institutionId, asset.id) });
            toast.success(fill(text.reported, { number: saved.caseNumber }));
            router.push(routes.case(institutionId, saved.id));
          }}
        />
      )}

      {mayBuy && (
        <RequestFormSheet
          key={`buy-${buyForm.seq}`}
          open={buyForm.open}
          onClose={buyForm.hide}
          existing={null}
          forAsset={{ id: asset.id, assetNumber: number, description: asset.description }}
          onSaved={(saved) => {
            buyForm.hide();
            toast.success(fill(t.procurement.form.drafted, { number: saved.requestNumber }));
            router.push(routes.procurementRequest(institutionId, saved.id));
          }}
        />
      )}

      {mayTransfer && (
        <TransferFormSheet
          key={`transfer-${transferForm.seq}`}
          open={transferForm.open}
          onClose={transferForm.hide}
          existing={null}
          forAsset={{
            equipment: { id: asset.id, assetNumber: number, description: asset.description },
            start: {
              assetId: asset.id,
              itemDescription: asset.description,
              // With an asset the register's own number is used.
              itemIdentifier: null,
              fromLocationId: asset.location?.id,
            },
          }}
          onSaved={(saved) => {
            transferForm.hide();
            void queryClient.invalidateQueries({ queryKey: queryKeys.records(institutionId, "assets") });
            toast.success(fill(text.transferRequested, { number: saved.transferNumber }));
            router.push(routes.transfer(institutionId, saved.id));
          }}
        />
      )}

      <ConfirmDialog
        open={withdrawing}
        onClose={() => setWithdrawing(false)}
        title={fill(t.assets.withdraw.title, { number })}
        confirmLabel={t.assets.withdraw.confirm}
        busyLabel={t.assets.withdraw.working}
        destructive
        pending={withdraw.isPending}
        error={withdraw.error ? describeError(withdraw.error, t) : null}
        reason={{ label: t.assets.withdraw.reason, hint: t.assets.withdraw.reasonHint, max: REASON_MAX }}
        onConfirm={(reason) =>
          withdraw.mutate(reason, {
            onSuccess: () => {
              setWithdrawing(false);
              toast.success(fill(t.assets.withdraw.done, { number }));
            },
          })
        }
      >
        {t.assets.withdraw.body}
      </ConfirmDialog>
    </>
  );
}
