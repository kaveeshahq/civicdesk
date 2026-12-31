"use client";

import { useId, useState } from "react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { Ban, Pencil, Undo2, type LucideIcon } from "lucide-react";
import { toast } from "sonner";
import { cn } from "cn";

import { AssetNumber } from "@/components/assets/asset-number";
import { ConfirmDialog, type ConfirmWords } from "@/components/confirm-dialog";
import { BackLink, DetailCard, DetailSkeleton, Fact } from "@/components/detail";
import { RowActions, type RowAction } from "@/components/lists/row-actions";
import { Notice } from "@/components/notice";
import { DecisionBox } from "@/components/procurement/decision-box";
import { ItemsCard } from "@/components/procurement/items-card";
import { OrderSheet } from "@/components/procurement/order-sheet";
import { ProcurementIcon, ProcurementStatusBadge, YourTurnBadge } from "@/components/procurement/procurement-badges";
import { ProcurementProgress } from "@/components/procurement/procurement-progress";
import { QuotationsCard } from "@/components/procurement/quotations-card";
import { ReceiptSheet } from "@/components/procurement/receipt-sheet";
import { RegisterAssetSheet } from "@/components/procurement/register-asset-sheet";
import { RequestFormSheet } from "@/components/procurement/request-form-sheet";
import { ErrorState } from "@/components/states/error-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { StatusBadge } from "@/components/status-badge";
import { Timeline } from "@/components/timeline";
import { Button } from "@/components/ui/button";
import { isApiError } from "@/lib/api/client";
import { describeError } from "@/lib/api/error-messages";
import type { ProcurementItem, ProcurementRequest } from "@/lib/api/types";
import { formatDateTime, formatDay, formatRupees, todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import {
  useMoveRequest,
  useProcurementRequest,
  useProcurementTimeline,
  useQuotations,
} from "@/lib/procurement/queries";
import {
  awaitsDecision,
  handInBlocker,
  isApproved,
  isLate,
  pieces,
  procurementReader,
  requestActions,
  seesProcurement,
  standing,
  wroteIt,
} from "@/lib/procurement/rules";
import { NOTE_MAX } from "@/lib/procurement/schema";
import { routes } from "@/lib/routes";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { useNow } from "@/lib/use-now";
import { usePanel } from "@/lib/use-panel";

/** One request to buy something: how far it is, whose turn it is, its quotations, and the next step. */
export function ProcurementDetailScreen() {
  const t = useT();
  const text = t.procurement.detail;
  const { requestId } = useParams<{ requestId: string }>();
  const { institutionId, can } = useWorkspace();
  const allowed = seesProcurement(can);
  const found = useProcurementRequest(institutionId, requestId, allowed);

  if (!allowed) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }

  const back = <BackLink href={routes.procurement(institutionId)}>{text.back}</BackLink>;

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

type Asking = "handIn" | "takeBack" | "cancel" | "close";

function Loaded({ item }: { item: ProcurementRequest }) {
  const t = useT();
  const text = t.procurement;
  const d = text.detail;
  const id = useId();
  const now = useNow();
  const today = now > 0 ? todayAsDay(new Date(now)) : "";
  const { institutionId, membership, can } = useWorkspace();
  const reader = procurementReader(membership.membershipId, can);
  const actions = requestActions(reader, item);
  const number = item.requestNumber;
  const department = item.department?.name ?? "";

  const timeline = useProcurementTimeline(institutionId, item.id);
  const quotations = useQuotations(institutionId, item.id);
  const move = useMoveRequest(institutionId, item.id);
  const editForm = usePanel<null>();
  const orderForm = usePanel<null>();
  const receiptForm = usePanel<null>();
  const registerForm = usePanel<ProcurementItem>();
  const [asking, setAsking] = useState<Asking | null>(null);
  useCloseOnLeave(() => setAsking(null));

  // The assets an entry names lead to them, for those who may open the register.
  const links = new Map<string, string>();
  if (can("institution.asset.view")) {
    for (const asset of item.registeredAssets) {
      if (asset.assetNumber) {
        links.set(asset.assetNumber, routes.asset(institutionId, asset.id));
      }
    }
  }

  const blocker = actions.handIn ? handInBlocker(item) : null;
  const mine = wroteIt(reader, item);
  const waiting = awaitsDecision(item.status);
  const late = isLate(item, today);
  const { asked, entered } = pieces(item);

  function ask(what: Asking) {
    move.reset();
    setAsking(what);
  }

  const extra: RowAction[] = [
    // Whoever is to decide sends it back from the box where they decide.
    ...(actions.sendBack && !actions.decide
      ? [{ key: "take-back", label: d.takeBack, icon: Undo2 as LucideIcon, onSelect: () => ask("takeBack") }]
      : []),
    ...(actions.cancel
      ? [{ key: "cancel", label: d.cancel, icon: Ban as LucideIcon, destructive: true, onSelect: () => ask("cancel") }]
      : []),
  ];

  const closeQuestion = () => setAsking(null);
  const question = describeQuestion();

  function describeQuestion(): {
    title: string;
    body: string;
    words: ConfirmWords;
    confirmLabel: string;
    dismissLabel?: string;
    destructive: boolean;
    status: "SUBMITTED" | "DRAFT" | "CANCELLED" | "CLOSED";
    done: string;
  } | null {
    switch (asking) {
      case "handIn":
        return {
          title: fill(text.handIn.title, { number }),
          body: fill(text.handIn.body, { department }),
          words: { label: text.handIn.note, hint: text.handIn.noteHint, max: NOTE_MAX, optional: true },
          confirmLabel: text.handIn.confirm,
          destructive: false,
          status: "SUBMITTED",
          done: fill(text.handIn.done, { number, department }),
        };
      case "takeBack":
        return {
          title: fill(text.takeBack.title, { number }),
          body: text.takeBack.body,
          words: { label: text.takeBack.reason, hint: text.takeBack.hint, max: NOTE_MAX },
          confirmLabel: text.takeBack.confirm,
          destructive: false,
          status: "DRAFT",
          done: fill(text.takeBack.done, { number }),
        };
      case "cancel":
        return {
          title: fill(text.cancel.title, { number }),
          body: isApproved(item.status) ? text.cancel.bodyOrdered : text.cancel.body,
          words: { label: text.cancel.reason, hint: text.cancel.hint, max: NOTE_MAX },
          confirmLabel: text.cancel.confirm,
          dismissLabel: text.cancel.keep,
          destructive: true,
          status: "CANCELLED",
          done: fill(text.cancel.done, { number }),
        };
      case "close":
        return {
          title: fill(text.close.title, { number }),
          body: entered >= asked ? text.close.body : fill(text.close.bodyLeft, { left: asked - entered, asked }),
          words: { label: text.close.note, hint: text.close.hint, max: NOTE_MAX, requiredMessage: text.close.required },
          confirmLabel: text.close.confirm,
          destructive: false,
          status: "CLOSED",
          done: fill(text.close.done, { number }),
        };
      default:
        return null;
    }
  }

  const tone =
    item.status === "DRAFT"
      ? "border-border bg-muted/50"
      : waiting
        ? "border-amber-300 bg-amber-50 text-amber-950 dark:border-amber-900 dark:bg-amber-950/40 dark:text-amber-100"
        : item.status === "RECEIVED"
          ? "border-emerald-200 bg-emerald-50 text-emerald-950 dark:border-emerald-900 dark:bg-emerald-950/40 dark:text-emerald-100"
          : "border-blue-200 bg-blue-50 text-blue-950 dark:border-blue-900 dark:bg-blue-950/40 dark:text-blue-100";

  return (
    <>
      <div className="mb-5 flex flex-wrap items-start justify-between gap-x-6 gap-y-4">
        <div className="min-w-0 space-y-2">
          <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm text-muted-foreground">
            <span className="font-mono">{number}</span>
            <span aria-hidden="true">·</span>
            <span>{t.procurementKinds[item.kind] ?? item.kind}</span>
          </p>
          <h1 className="text-2xl font-semibold tracking-tight break-words text-balance">{item.title}</h1>
          <p className="flex flex-wrap items-center gap-1.5" data-testid="procurement-state">
            <ProcurementStatusBadge status={item.status} />
            {item.canDecide && <YourTurnBadge />}
            {late && <StatusBadge tone="warning">{text.late}</StatusBadge>}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {actions.handIn && (
            <Button
              disabled={blocker !== null || move.isPending}
              aria-describedby={blocker ? `${id}-hand-in-blocked` : undefined}
              onClick={() => ask("handIn")}
            >
              {d.handIn}
            </Button>
          )}
          {actions.change && (
            <Button variant="outline" onClick={() => editForm.show(null)}>
              <Pencil aria-hidden="true" />
              {d.edit}
            </Button>
          )}
          {actions.order && <Button onClick={() => orderForm.show(null)}>{d.order}</Button>}
          {actions.receive && <Button onClick={() => receiptForm.show(null)}>{d.receive}</Button>}
          {actions.close && (
            <Button variant={entered >= asked ? "default" : "outline"} onClick={() => ask("close")}>
              {d.close}
            </Button>
          )}
          <RowActions name={number} label={d.more} actions={extra} />
        </div>
      </div>

      <div className="space-y-5">
        {item.status === "REJECTED" ? (
          <Notice tone="warning" title={d.rejectedTitle}>
            <span data-testid="procurement-ended">
              {item.rejection?.note}
              {item.rejection && (
                <span className="mt-1 block text-xs">
                  {fill(d.rejectedBy, {
                    name: item.rejection.by?.displayName ?? d.formerMember,
                    when: formatDateTime(item.rejection.at),
                  })}
                </span>
              )}
            </span>
          </Notice>
        ) : item.status === "CANCELLED" ? (
          <Notice tone="warning" title={d.cancelledTitle}>
            <span data-testid="procurement-ended">{item.cancelledReason}</span>
          </Notice>
        ) : item.status === "CLOSED" ? (
          <Notice title={d.closedTitle}>
            <span data-testid="procurement-ended">{item.closingNote}</span>
          </Notice>
        ) : (
          <section
            aria-label={t.procurementStatus[item.status] ?? item.status}
            data-testid="procurement-standing"
            className={cn("flex items-start gap-3 rounded-xl border p-4 sm:p-5", tone)}
          >
            <ProcurementIcon kind={item.kind} className="mt-1 size-5 shrink-0" />
            <div className="min-w-0 space-y-0.5">
              <p className="text-lg font-semibold text-balance">
                {standing(item, today, text.standing, (day) => formatDay(day))}
              </p>
              {waiting && mine && reader.decides && <p className="text-sm leading-relaxed">{d.ownRequest}</p>}
              {late && <p className="text-sm leading-relaxed">{d.lateNote}</p>}
            </div>
          </section>
        )}

        {blocker && (
          <Notice tone="warning">
            <span id={`${id}-hand-in-blocked`} data-testid="hand-in-blocked">
              {d.handInBlocked[blocker]}
            </span>
          </Notice>
        )}

        <ProcurementProgress status={item.status} />

        {/* It stays for whoever decides after they have answered: only then can it say how it went. */}
        {reader.decides && (
          <DecisionBox
            item={item}
            quotations={quotations.data ?? null}
            visible={actions.decide}
            canSendBack={actions.sendBack}
          />
        )}

        <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_20rem]">
          <div className="min-w-0 space-y-5">
            <DetailCard title={d.why}>
              <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{item.justification}</p>
            </DetailCard>

            <ItemsCard
              item={item}
              mayChange={actions.change}
              onRegister={actions.register ? (line) => registerForm.show(line) : null}
            />

            <QuotationsCard item={item} canManage={actions.quotations} />

            {item.order && (
              <DetailCard title={d.orderCard} testId="procurement-order">
                <dl className="grid gap-4 sm:grid-cols-2">
                  <Fact label={d.orderReference}>
                    <span className="font-mono">{item.order.reference}</span>
                  </Fact>
                  {item.approval?.supplier && <Fact label={d.supplier}>{item.approval.supplier}</Fact>}
                  <Fact label={d.orderedOn}>{formatDay(item.order.orderedOn)}</Fact>
                  {item.order.expectedOn && <Fact label={d.expectedOn}>{formatDay(item.order.expectedOn)}</Fact>}
                  {item.receipt && <Fact label={d.receivedOn}>{formatDay(item.receipt.receivedOn)}</Fact>}
                  {item.receipt?.reference && (
                    <Fact label={d.receiptReference}>
                      <span className="font-mono">{item.receipt.reference}</span>
                    </Fact>
                  )}
                </dl>
              </DetailCard>
            )}

            <Timeline timeline={timeline} words={text.history} links={links} />
          </div>

          <div className="space-y-5">
            <DetailCard title={d.facts}>
              <dl className="space-y-4" data-testid="procurement-facts">
                <Fact label={d.requestedBy}>
                  {item.requestedBy?.displayName ?? d.formerMember}
                  {mine && <span className="text-muted-foreground"> ({d.you})</span>}
                </Fact>
                <Fact label={d.department}>{department || t.common.notSet}</Fact>
                <Fact label={d.kind}>{t.procurementKinds[item.kind] ?? item.kind}</Fact>
                <Fact label={d.estimatedTotal}>
                  <span className="tabular-nums">{formatRupees(item.estimatedTotal)}</span>
                </Fact>
                <Fact label={d.neededBy}>
                  {item.neededBy ? formatDay(item.neededBy) : <span className="text-muted-foreground">{d.noDay}</span>}
                </Fact>
                {item.linkedCase && (
                  <Fact label={d.fromCase}>
                    {can("institution.case.view-all") ? (
                      <Link
                        href={routes.case(institutionId, item.linkedCase.id)}
                        className="rounded-sm font-mono font-medium text-foreground underline underline-offset-4 outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
                      >
                        {item.linkedCase.caseNumber}
                      </Link>
                    ) : (
                      <span className="font-mono">{item.linkedCase.caseNumber}</span>
                    )}
                    <span className="block break-words">{item.linkedCase.title}</span>
                    <span className="block text-xs text-muted-foreground">
                      {t.caseStatus[item.linkedCase.status] ?? item.linkedCase.status}
                    </span>
                  </Fact>
                )}
                {item.asset && (
                  <Fact label={d.asset}>
                    <AssetNumber asset={item.asset} />
                    {item.asset.description && <span className="block break-words">{item.asset.description}</span>}
                  </Fact>
                )}
                {item.submittedAt && <Fact label={d.handedIn}>{formatDateTime(item.submittedAt)}</Fact>}
                <Fact label={d.writtenOn}>{formatDateTime(item.createdAt)}</Fact>
                <Fact label={d.updated}>{formatDateTime(item.updatedAt)}</Fact>
              </dl>
            </DetailCard>

            {(item.departmentApproval || item.approval) && (
              <DetailCard title={d.decisions} testId="procurement-decisions">
                <dl className="space-y-4">
                  {item.departmentApproval && (
                    <Fact label={d.departmentApproval}>
                      {fill(d.byWhen, {
                        name: item.departmentApproval.by?.displayName ?? d.formerMember,
                        when: formatDateTime(item.departmentApproval.at),
                      })}
                      {item.departmentApproval.note && (
                        <span className="mt-1 block border-l-2 border-border pl-3 break-words whitespace-pre-wrap text-muted-foreground">
                          {item.departmentApproval.note}
                        </span>
                      )}
                    </Fact>
                  )}
                  {item.approval && (
                    <Fact label={d.finalApproval}>
                      {fill(d.byWhen, {
                        name: item.approval.by?.displayName ?? d.formerMember,
                        when: formatDateTime(item.approval.at),
                      })}
                      {item.approval.supplier && (
                        <span className="mt-1 block break-words">
                          {fill(d.approvedOn, {
                            supplier: item.approval.supplier,
                            amount: formatRupees(item.approval.amount),
                          })}
                        </span>
                      )}
                      {item.approval.note && (
                        <span className="mt-1 block border-l-2 border-border pl-3 break-words whitespace-pre-wrap text-muted-foreground">
                          {item.approval.note}
                        </span>
                      )}
                    </Fact>
                  )}
                </dl>
              </DetailCard>
            )}
          </div>
        </div>
      </div>

      {/* The forms stay mounted while this person works on the request, whatever stage it is at. */}
      {(reader.canManage || mine) && (
        <>
          <RequestFormSheet
            key={`edit-${editForm.seq}`}
            open={editForm.open}
            onClose={editForm.hide}
            existing={item}
            onSaved={(saved) => {
              editForm.hide();
              toast.success(fill(text.form.saved, { number: saved.requestNumber }));
            }}
          />
          <ConfirmDialog
            open={question !== null}
            onClose={closeQuestion}
            title={question?.title ?? ""}
            confirmLabel={question?.confirmLabel ?? ""}
            dismissLabel={question?.dismissLabel}
            busyLabel={text.working}
            destructive={question?.destructive ?? false}
            pending={move.isPending}
            error={move.error ? describeError(move.error, t) : null}
            reason={question?.words}
            onConfirm={(written) => {
              if (!question) {
                return;
              }
              const done = question.done;
              move.mutate(
                { status: question.status, ...(written ? { note: written } : {}) },
                {
                  onSuccess: () => {
                    closeQuestion();
                    toast.success(done);
                  },
                },
              );
            }}
          >
            {question?.body}
          </ConfirmDialog>
        </>
      )}
      {reader.canManage && (
        <>
          <OrderSheet
            key={`order-${orderForm.seq}`}
            open={orderForm.open}
            onClose={orderForm.hide}
            item={item}
            onSaved={() => {
              orderForm.hide();
              toast.success(fill(text.order.done, { number }));
            }}
          />
          <ReceiptSheet
            key={`receipt-${receiptForm.seq}`}
            open={receiptForm.open}
            onClose={receiptForm.hide}
            item={item}
            onSaved={() => {
              receiptForm.hide();
              toast.success(fill(text.receipt.done, { number }));
            }}
          />
          {registerForm.target && (
            <RegisterAssetSheet
              key={`register-${registerForm.seq}`}
              open={registerForm.open}
              onClose={registerForm.hide}
              item={item}
              line={registerForm.target}
              onSaved={(saved, another) => {
                if (!another) {
                  registerForm.hide();
                }
                toast.success(fill(text.register.done, { asset: saved.assetNumber ?? saved.description ?? "" }));
              }}
            />
          )}
        </>
      )}
    </>
  );
}
