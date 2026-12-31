"use client";

import { useState, type ReactNode } from "react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import {
  Ban,
  CalendarClock,
  CircleX,
  Link2,
  MapPin,
  PackageCheck,
  Pencil,
  Truck,
  Undo2,
  Unlink,
  UserCheck,
  type LucideIcon,
} from "lucide-react";
import { toast } from "sonner";

import { AssetNumber } from "@/components/assets/asset-number";
import { CasePicker } from "@/components/cases/case-picker";
import { CaseRefRow } from "@/components/cases/case-ref-row";
import { ConfirmDialog } from "@/components/confirm-dialog";
import { BackLink, DetailCard, DetailSkeleton, Fact } from "@/components/detail";
import { FilesCard } from "@/components/files/files-card";
import { RowActions, type RowAction } from "@/components/lists/row-actions";
import { Notice } from "@/components/notice";
import { RecordHistory } from "@/components/record-history";
import { ErrorState } from "@/components/states/error-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { ArriveSheet } from "@/components/transfers/arrive-sheet";
import { LeaveSheet } from "@/components/transfers/leave-sheet";
import { SendBackSheet } from "@/components/transfers/send-back-sheet";
import { TransferFormSheet } from "@/components/transfers/transfer-form-sheet";
import { TransferProgress } from "@/components/transfers/transfer-progress";
import { TransferStatusBadge } from "@/components/transfers/transfer-row";
import { Button } from "@/components/ui/button";
import { isApiError } from "@/lib/api/client";
import { describeError } from "@/lib/api/error-messages";
import type { Transfer, TransferPlace, TransferRef } from "@/lib/api/types";
import { formatDateTime, formatDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import {
  useCancelTransfer,
  useLinkTransfer,
  useTransfer,
  useUnlinkTransfer,
  useWithdrawTransfer,
} from "@/lib/transfers/queries";
import { isClosed, transferActions, whereabouts } from "@/lib/transfers/rules";
import { CLOSE_REASON_MAX } from "@/lib/transfers/transfer-schema";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { usePanel } from "@/lib/use-panel";

/** One transfer: where the item is now, its journey, its papers and its history. */
export function TransferDetailScreen() {
  const t = useT();
  const text = t.transfers.detail;
  const { transferId } = useParams<{ transferId: string }>();
  const { institutionId, can } = useWorkspace();
  const allowed = can("institution.transfer.view");
  const found = useTransfer(institutionId, transferId, allowed);

  if (!allowed) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }

  const back = <BackLink href={routes.transfers(institutionId)}>{text.back}</BackLink>;

  if (found.isPending) {
    return (
      <>
        {back}
        <DetailSkeleton />
      </>
    );
  }
  if (!found.data) {
    // A transfer of another institution is answered exactly like one that does not exist.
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

type Closing = "cancel" | "withdraw";

function Loaded({ item }: { item: Transfer }) {
  const t = useT();
  const text = t.transfers.detail;
  const router = useRouter();
  const { institutionId, can } = useWorkspace();
  const mayManage = can("institution.transfer.manage");
  const may = transferActions(item, mayManage);
  const number = item.transferNumber;
  const closed = isClosed(item.status);

  const cancel = useCancelTransfer(institutionId, item.id);
  const withdraw = useWithdrawTransfer(institutionId, item.id);
  const link = useLinkTransfer(institutionId, item.id);
  const unlink = useUnlinkTransfer(institutionId, item.id);
  const editForm = usePanel<null>();
  const leaveForm = usePanel<null>();
  const arriveForm = usePanel<null>();
  const backForm = usePanel<null>();
  const [closing, setClosing] = useState<Closing | null>(null);
  const [picking, setPicking] = useState(false);
  const [unlinking, setUnlinking] = useState(false);
  useCloseOnLeave(() => {
    setClosing(null);
    setPicking(false);
    setUnlinking(false);
  });

  /** Says what was done, and that the case moved along with its equipment when it did. */
  function done(message: string, saved: Transfer) {
    const before = item.linkedCase;
    const after = saved.linkedCase;
    toast.success(
      message,
      before && after && before.status !== after.status
        ? {
            description: fill(text.caseFollowed, {
              number: after.caseNumber,
              status: t.caseStatus[after.status] ?? after.status,
            }),
          }
        : undefined,
    );
  }

  // --- the buttons at the top: the one next step, and the rest in a menu
  const next: { label: string; icon: LucideIcon; onClick: () => void } | null = may.leave
    ? { label: t.transfers.leave.action, icon: Truck, onClick: () => leaveForm.show(null) }
    : may.arrive
      ? { label: t.transfers.arrive.action, icon: PackageCheck, onClick: () => arriveForm.show(null) }
      : may.handBack
        ? { label: t.transfers.arrive.handBack, icon: UserCheck, onClick: () => arriveForm.show(null) }
        : may.sendBack
          ? { label: t.transfers.back.action, icon: Undo2, onClick: () => backForm.show(null) }
          : null;

  const more: RowAction[] = [
    ...(may.correct ? [{ key: "edit", label: text.edit, icon: Pencil as LucideIcon, onSelect: () => editForm.show(null) }] : []),
    ...(may.correctLeaving
      ? [
          {
            key: "leaving",
            label: t.transfers.leave.correct,
            icon: CalendarClock as LucideIcon,
            onSelect: () => leaveForm.show(null),
          },
        ]
      : []),
    ...(may.correctArriving
      ? [
          {
            key: "arriving",
            label: t.transfers.arrive.correct,
            icon: CalendarClock as LucideIcon,
            onSelect: () => arriveForm.show(null),
          },
        ]
      : []),
    ...(may.cancel
      ? [
          {
            key: "cancel",
            label: t.transfers.cancel.action,
            icon: CircleX as LucideIcon,
            destructive: true,
            onSelect: () => {
              cancel.reset();
              setClosing("cancel");
            },
          },
        ]
      : []),
    ...(may.withdraw || may.withdrawBlockedBy
      ? [
          {
            key: "withdraw",
            label: t.transfers.withdraw.action,
            icon: Ban as LucideIcon,
            destructive: true,
            blockedReason: may.withdrawBlockedBy
              ? fill(t.transfers.withdraw.blockedByReturn, { number: may.withdrawBlockedBy.transferNumber })
              : undefined,
            onSelect: () => {
              withdraw.reset();
              setClosing("withdraw");
            },
          },
        ]
      : []),
  ];

  const closingWords = closing === "cancel" ? t.transfers.cancel : t.transfers.withdraw;
  const closer = closing === "cancel" ? cancel : withdraw;
  const back = item.returnTransfer && !isClosed(item.returnTransfer.status) ? item.returnTransfer : null;

  return (
    <>
      <div className="mb-5 flex flex-wrap items-start justify-between gap-x-6 gap-y-4">
        <div className="min-w-0 space-y-2">
          <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm text-muted-foreground">
            <span className="font-mono">{number}</span>
            {item.returnOf && (
              <>
                <span aria-hidden="true">·</span>
                <span>{fill(t.transfers.returnOf, { number: item.returnOf.transferNumber })}</span>
              </>
            )}
          </p>
          <h1 className="text-2xl font-semibold tracking-tight break-words text-balance">{item.itemDescription}</h1>
          <p className="flex flex-wrap items-center gap-1.5" data-testid="transfer-state">
            <TransferStatusBadge status={item.status} />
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
            <RowActions name={number} label={text.more} actions={more} />
          </div>
        )}
      </div>

      <div className="space-y-5">
        {item.status === "CANCELLED" && (
          <Notice title={text.cancelled}>{fill(text.cancelledBody, { reason: item.closedReason ?? "" })}</Notice>
        )}
        {item.status === "WITHDRAWN" && (
          <Notice title={text.withdrawn}>{fill(text.withdrawnBody, { reason: item.closedReason ?? "" })}</Notice>
        )}

        <section
          aria-labelledby="where-title"
          className="rounded-xl border bg-card p-4 sm:p-5"
          data-testid="whereabouts"
          data-state={item.whereabouts?.state ?? "NONE"}
        >
          <h2 id="where-title" className="flex items-center gap-2 text-sm font-medium text-muted-foreground">
            <MapPin aria-hidden="true" className="size-4" />
            {t.transfers.where.title}
          </h2>
          <p className="mt-1.5 text-lg leading-snug font-semibold break-words text-pretty">
            {whereabouts(item, t.transfers.where, formatDay)}
          </p>
          {item.returnOf && (
            <p className="mt-2 text-sm text-muted-foreground">
              <WithLink template={text.isReturn} target={item.returnOf} institutionId={institutionId} />
            </p>
          )}
          {back && (
            <p className="mt-2 text-sm text-muted-foreground">
              <WithLink
                template={back.status === "RECEIVED" ? text.hadReturn : text.hasReturn}
                target={back}
                institutionId={institutionId}
              />
            </p>
          )}
          {!closed && (
            <div className="mt-5">
              <TransferProgress item={item} />
            </div>
          )}
        </section>

        <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_20rem]">
          <div className="min-w-0 space-y-5">
            <DetailCard title={text.journey} testId="transfer-journey">
              <dl className="grid gap-4 sm:grid-cols-2">
                <Fact label={text.from}>
                  <Place place={item.from} outside={text.outside} />
                </Fact>
                <Fact label={text.to}>
                  <Place place={item.to} outside={text.outside} />
                </Fact>
              </dl>
              {item.status !== "CANCELLED" && (item.status !== "WITHDRAWN" || item.dispatch) && (
                <div className="mt-5 grid gap-5 border-t pt-5 sm:grid-cols-2">
                  <div className="space-y-3">
                    <h3 className="text-sm font-semibold">{text.leaving}</h3>
                    {item.dispatch ? (
                      <dl className="space-y-3">
                        <Fact label={text.leftOn}>{formatDay(item.dispatch.dispatchedOn)}</Fact>
                        <Fact label={text.handedOverBy}>{item.dispatch.handedOverBy}</Fact>
                        {item.dispatch.carriedBy && <Fact label={text.carriedBy}>{item.dispatch.carriedBy}</Fact>}
                        {item.dispatch.note && (
                          <Fact label={text.note}>
                            <span className="whitespace-pre-wrap">{item.dispatch.note}</span>
                          </Fact>
                        )}
                      </dl>
                    ) : (
                      <p className="text-sm text-muted-foreground">{text.notLeftYet}</p>
                    )}
                  </div>
                  <div className="space-y-3">
                    <h3 className="text-sm font-semibold">{text.arriving}</h3>
                    {item.receipt ? (
                      <dl className="space-y-3">
                        <Fact label={text.arrivedOn}>{formatDay(item.receipt.receivedOn)}</Fact>
                        <Fact label={text.receivedBy}>{item.receipt.receivedBy}</Fact>
                        {item.receipt.handedBackTo && (
                          <Fact label={text.handedBackTo}>{item.receipt.handedBackTo}</Fact>
                        )}
                        {item.receipt.note && (
                          <Fact label={text.note}>
                            <span className="whitespace-pre-wrap">{item.receipt.note}</span>
                          </Fact>
                        )}
                      </dl>
                    ) : (
                      <p className="text-sm text-muted-foreground">{text.notArrivedYet}</p>
                    )}
                  </div>
                </div>
              )}
            </DetailCard>

            <DetailCard title={text.item} testId="transfer-item">
              <dl className="grid gap-4 sm:grid-cols-2">
                <Fact label={text.itemDescription}>{item.itemDescription}</Fact>
                {item.itemIdentifier && (
                  <Fact label={text.identifier}>
                    <span className="font-mono break-all">{item.itemIdentifier}</span>
                  </Fact>
                )}
                {item.asset && (
                  <Fact label={text.assetNumber}>
                    <AssetNumber asset={item.asset} />
                  </Fact>
                )}
                {item.accessories && <Fact label={text.accessories}>{item.accessories}</Fact>}
                <Fact label={text.reason} wide>
                  <span className="whitespace-pre-wrap">{item.reason}</span>
                </Fact>
              </dl>
            </DetailCard>

            <DetailCard
              title={text.case}
              testId="transfer-case"
              actions={
                may.link && !item.linkedCase ? (
                  <Button
                    size="sm"
                    variant="outline"
                    className="h-8"
                    onClick={() => {
                      link.reset();
                      setPicking(true);
                    }}
                  >
                    <Link2 aria-hidden="true" />
                    {text.linkCase}
                  </Button>
                ) : undefined
              }
            >
              {item.linkedCase ? (
                <CaseRefRow
                  item={item.linkedCase}
                  action={
                    may.link ? (
                      <Button
                        size="sm"
                        variant="ghost"
                        className="h-8"
                        aria-label={fill(text.unlinkCaseNamed, { number: item.linkedCase.caseNumber })}
                        onClick={() => {
                          unlink.reset();
                          setUnlinking(true);
                        }}
                      >
                        <Unlink aria-hidden="true" />
                        {text.unlinkCase}
                      </Button>
                    ) : undefined
                  }
                />
              ) : (
                <p className="text-sm text-muted-foreground">{text.noCase}</p>
              )}
            </DetailCard>

            <FilesCard
              owner={{ kind: "transfers", id: item.id }}
              title={text.files}
              empty={may.files ? text.filesEmpty : text.filesEmptyReader}
              // Whoever looks after transfers is told why nothing can be added to a closed one.
              canManage={mayManage}
              locked={closed ? text.filesLocked : null}
            />

            <RecordHistory kind="transfers" id={item.id} words={t.transfers.history} />
          </div>

          <DetailCard title={text.facts}>
            <dl className="space-y-4" data-testid="transfer-facts">
              <Fact label={text.requestedBy}>{item.requestedBy?.displayName ?? text.formerMember}</Fact>
              <Fact label={text.requestedOn}>{formatDateTime(item.createdAt)}</Fact>
              <Fact label={text.updated}>{formatDateTime(item.updatedAt)}</Fact>
            </dl>
          </DetailCard>
        </div>
      </div>

      {may.correct && (
        <TransferFormSheet
          key={`edit-${editForm.seq}`}
          open={editForm.open}
          onClose={editForm.hide}
          existing={item}
          onSaved={(saved) => {
            editForm.hide();
            toast.success(fill(t.transfers.form.saved, { number: saved.transferNumber }));
          }}
        />
      )}

      {(may.leave || may.correctLeaving) && (
        <LeaveSheet
          key={`leave-${leaveForm.seq}`}
          open={leaveForm.open}
          onClose={leaveForm.hide}
          transfer={item}
          onSaved={(saved, corrected) => {
            leaveForm.hide();
            done(fill(corrected ? t.transfers.leave.corrected : t.transfers.leave.done, { number }), saved);
          }}
        />
      )}

      {(may.arrive || may.correctArriving) && (
        <ArriveSheet
          key={`arrive-${arriveForm.seq}`}
          open={arriveForm.open}
          onClose={arriveForm.hide}
          transfer={item}
          onSaved={(saved, corrected) => {
            arriveForm.hide();
            done(fill(corrected ? t.transfers.arrive.corrected : t.transfers.arrive.done, { number }), saved);
          }}
        />
      )}

      {may.sendBack && (
        <SendBackSheet
          key={`back-${backForm.seq}`}
          open={backForm.open}
          onClose={backForm.hide}
          transfer={item}
          onSaved={(returned) => {
            backForm.hide();
            toast.success(fill(t.transfers.back.done, { number: returned.transferNumber, original: number }));
            router.push(routes.transfer(institutionId, returned.id));
          }}
        />
      )}

      <ConfirmDialog
        open={closing !== null}
        onClose={() => setClosing(null)}
        title={fill(closingWords.title, { number })}
        confirmLabel={closingWords.confirm}
        dismissLabel={closing === "cancel" ? t.transfers.cancel.keep : undefined}
        busyLabel={closingWords.working}
        destructive
        pending={closer.isPending}
        error={closer.error ? describeError(closer.error, t) : null}
        reason={{ label: closingWords.reason, hint: closingWords.reasonHint, max: CLOSE_REASON_MAX }}
        onConfirm={(reason) =>
          closer.mutate(reason, {
            onSuccess: () => {
              setClosing(null);
              toast.success(fill(closingWords.done, { number }));
            },
          })
        }
      >
        {closingWords.body}
      </ConfirmDialog>

      <CasePicker
        open={picking}
        onClose={() => setPicking(false)}
        title={fill(text.pickTitle, { number })}
        body={text.pickBody}
        busy={link.isPending}
        error={link.error ? describeError(link.error, t) : null}
        onPick={(picked) =>
          link.mutate(picked.id, {
            onSuccess: () => {
              setPicking(false);
              toast.success(fill(text.linked, { transfer: number, case: picked.caseNumber }));
            },
          })
        }
      />

      <ConfirmDialog
        open={unlinking}
        onClose={() => setUnlinking(false)}
        title={fill(text.unlinkTitle, { transfer: number, case: item.linkedCase?.caseNumber ?? "" })}
        confirmLabel={text.unlinkConfirm}
        busyLabel={text.unlinking}
        pending={unlink.isPending}
        error={unlink.error ? describeError(unlink.error, t) : null}
        onConfirm={() => {
          const was = item.linkedCase?.caseNumber ?? "";
          unlink.mutate(undefined, {
            onSuccess: () => {
              setUnlinking(false);
              toast.success(fill(text.unlinked, { transfer: number, case: was }));
            },
          });
        }}
      >
        {text.unlinkBody}
      </ConfirmDialog>
    </>
  );
}

/** One end of the journey; an outside place says that it is one. */
function Place({ place, outside }: { place: TransferPlace; outside: string }) {
  return (
    <>
      {place.name}
      {place.outside && <span className="text-muted-foreground"> ({outside})</span>}
    </>
  );
}

/** A sentence that names another transfer, with the number as a link to it. */
function WithLink({
  template,
  target,
  institutionId,
}: {
  template: string;
  target: TransferRef;
  institutionId: string;
}): ReactNode {
  const [before, after = ""] = template.split("{number}");
  return (
    <>
      {before}
      <Link
        href={routes.transfer(institutionId, target.id)}
        className="rounded-sm font-mono font-medium text-foreground underline underline-offset-4 outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
      >
        {target.transferNumber}
      </Link>
      {after}
    </>
  );
}
