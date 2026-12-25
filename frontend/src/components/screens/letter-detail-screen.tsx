"use client";

import { useState } from "react";
import { useParams } from "next/navigation";
import { Ban, CalendarClock, Link2, Pencil, Send, Unlink, type LucideIcon } from "lucide-react";
import { toast } from "sonner";

import { CasePicker } from "@/components/cases/case-picker";
import { CaseRefRow } from "@/components/cases/case-ref-row";
import { ConfirmDialog } from "@/components/confirm-dialog";
import { BackLink, DetailCard, DetailSkeleton, Fact } from "@/components/detail";
import { FilesCard } from "@/components/files/files-card";
import { LetterFormSheet } from "@/components/letters/letter-form-sheet";
import { LetterStatusBadge } from "@/components/letters/letter-row";
import { SendLetterSheet } from "@/components/letters/send-letter-sheet";
import { RowActions, type RowAction } from "@/components/lists/row-actions";
import { Notice } from "@/components/notice";
import { RecordHistory } from "@/components/record-history";
import { ErrorState } from "@/components/states/error-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { Button } from "@/components/ui/button";
import { isApiError } from "@/lib/api/client";
import { describeError } from "@/lib/api/error-messages";
import type { CaseRef, Letter } from "@/lib/api/types";
import { formatDateTime, formatDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { WITHDRAW_REASON_MAX } from "@/lib/letters/letter-schema";
import { useLetter, useLinkLetter, useUnlinkLetter, useWithdrawLetter } from "@/lib/letters/queries";
import { letterActions } from "@/lib/letters/rules";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { usePanel } from "@/lib/use-panel";

/** One entry of the correspondence register: the letter, its scanned copies, its cases, its history. */
export function LetterDetailScreen() {
  const t = useT();
  const text = t.letters.detail;
  const { letterId } = useParams<{ letterId: string }>();
  const { institutionId, can } = useWorkspace();
  const allowed = can("institution.correspondence.view");
  const found = useLetter(institutionId, letterId, allowed);

  if (!allowed) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }

  const back = <BackLink href={routes.letters(institutionId)}>{text.back}</BackLink>;

  if (found.isPending) {
    return (
      <>
        {back}
        <DetailSkeleton />
      </>
    );
  }
  if (!found.data) {
    // An entry of another institution is answered exactly like one that does not exist.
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

function Loaded({ item }: { item: Letter }) {
  const t = useT();
  const text = t.letters.detail;
  const { institutionId, can } = useWorkspace();
  const mayManage = can("institution.correspondence.manage");
  const may = letterActions(item, mayManage);
  const number = item.registerNumber;
  const incoming = item.direction === "INCOMING";
  const withdrawn = item.status === "WITHDRAWN";

  const withdraw = useWithdrawLetter(institutionId, item.id);
  const link = useLinkLetter(institutionId);
  const unlink = useUnlinkLetter(institutionId);
  const editForm = usePanel<null>();
  const sendForm = usePanel<null>();
  const [withdrawing, setWithdrawing] = useState(false);
  const [picking, setPicking] = useState(false);
  const [unlinking, setUnlinking] = useState<CaseRef | null>(null);
  useCloseOnLeave(() => {
    setWithdrawing(false);
    setPicking(false);
    setUnlinking(null);
  });

  const openSend = () => sendForm.show(null);
  const more: RowAction[] = [
    ...(may.correct ? [{ key: "edit", label: text.edit, icon: Pencil as LucideIcon, onSelect: () => editForm.show(null) }] : []),
    ...(may.correctSending
      ? [{ key: "sending", label: t.letters.send.correct, icon: CalendarClock as LucideIcon, onSelect: openSend }]
      : []),
    ...(may.withdraw
      ? [
          {
            key: "withdraw",
            label: t.letters.withdraw.action,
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

  return (
    <>
      <div className="mb-5 flex flex-wrap items-start justify-between gap-x-6 gap-y-4">
        <div className="min-w-0 space-y-2">
          <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm text-muted-foreground">
            <span className="font-mono">{number}</span>
            <span aria-hidden="true">·</span>
            <span>{t.letterKinds[item.direction] ?? item.direction}</span>
          </p>
          <h1 className="text-2xl font-semibold tracking-tight break-words text-balance">{item.subject}</h1>
          <p className="flex flex-wrap items-center gap-1.5" data-testid="letter-state">
            <LetterStatusBadge status={item.status} />
          </p>
        </div>
        {(may.send || more.length > 0) && (
          <div className="flex flex-wrap items-center gap-2">
            {may.send && (
              <Button onClick={openSend}>
                <Send aria-hidden="true" />
                {t.letters.send.action}
              </Button>
            )}
            <RowActions name={number} label={text.more} actions={more} />
          </div>
        )}
      </div>

      <div className="space-y-5">
        {withdrawn && (
          <Notice title={text.withdrawn}>{fill(text.withdrawnBody, { reason: item.withdrawnReason ?? "" })}</Notice>
        )}
        {item.status === "PREPARED" && (
          <Notice tone="warning" title={text.toSendTitle}>
            {may.send ? text.toSendBody : null}
          </Notice>
        )}

        <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1fr)_20rem]">
          <div className="min-w-0 space-y-5">
            {item.summary && (
              <DetailCard title={text.summary}>
                <p className="text-sm leading-relaxed break-words whitespace-pre-wrap">{item.summary}</p>
              </DetailCard>
            )}

            <FilesCard
              owner={{ kind: "letters", id: item.id }}
              title={text.files}
              empty={may.files ? text.filesEmpty : text.filesEmptyReader}
              // Whoever keeps the register is told why nothing can be added to a withdrawn entry.
              canManage={mayManage}
              locked={withdrawn ? text.filesLocked : null}
            />

            <DetailCard
              title={t.letters.cases.title}
              count={item.cases.length}
              testId="letter-cases"
              actions={
                may.link ? (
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
                    {t.letters.cases.link}
                  </Button>
                ) : undefined
              }
            >
              {item.cases.length === 0 ? (
                <p className="text-sm text-muted-foreground">{t.letters.cases.empty}</p>
              ) : (
                <ul className="space-y-4">
                  {item.cases.map((linked) => (
                    <li key={linked.id}>
                      <CaseRefRow
                        item={linked}
                        action={
                          may.link ? (
                            <Button
                              size="sm"
                              variant="ghost"
                              className="h-8"
                              aria-label={fill(t.letters.cases.unlinkNamed, { number: linked.caseNumber })}
                              onClick={() => {
                                unlink.reset();
                                setUnlinking(linked);
                              }}
                            >
                              <Unlink aria-hidden="true" />
                              {t.letters.cases.unlink}
                            </Button>
                          ) : undefined
                        }
                      />
                    </li>
                  ))}
                </ul>
              )}
            </DetailCard>

            <RecordHistory kind="letters" id={item.id} words={t.letters.history} />
          </div>

          <DetailCard title={text.facts}>
            <dl className="space-y-4" data-testid="letter-facts">
              <Fact label={incoming ? text.from : text.to}>{item.correspondent}</Fact>
              <Fact label={text.referenceNumber}>
                {item.referenceNumber ? (
                  <span className="font-mono break-all">{item.referenceNumber}</span>
                ) : (
                  <span className="text-muted-foreground">{text.noReference}</span>
                )}
              </Fact>
              <Fact label={text.letterDate}>{formatDay(item.letterDate)}</Fact>
              {incoming ? (
                <>
                  {item.receivedOn && <Fact label={text.receivedOn}>{formatDay(item.receivedOn)}</Fact>}
                  <Fact label={text.methodIn}>
                    {item.deliveryMethod ? (
                      (t.deliveryMethods[item.deliveryMethod] ?? item.deliveryMethod)
                    ) : (
                      <span className="text-muted-foreground">{text.notRecorded}</span>
                    )}
                  </Fact>
                </>
              ) : (
                <>
                  <Fact label={text.sentOn}>
                    {item.sentOn ? formatDay(item.sentOn) : <span className="text-muted-foreground">{text.notSentYet}</span>}
                  </Fact>
                  {item.sentOn && item.deliveryMethod && (
                    <Fact label={text.methodOut}>{t.deliveryMethods[item.deliveryMethod] ?? item.deliveryMethod}</Fact>
                  )}
                </>
              )}
              <Fact label={text.recordedBy}>{item.recordedBy?.displayName ?? text.formerMember}</Fact>
              <Fact label={text.recordedOn}>{formatDateTime(item.createdAt)}</Fact>
              <Fact label={text.updated}>{formatDateTime(item.updatedAt)}</Fact>
            </dl>
          </DetailCard>
        </div>
      </div>

      {may.correct && (
        <LetterFormSheet
          key={`edit-${editForm.seq}`}
          open={editForm.open}
          onClose={editForm.hide}
          existing={item}
          onSaved={(saved) => {
            editForm.hide();
            toast.success(fill(t.letters.form.saved, { number: saved.registerNumber }));
          }}
        />
      )}

      {(may.send || may.correctSending) && (
        <SendLetterSheet
          key={`send-${sendForm.seq}`}
          open={sendForm.open}
          onClose={sendForm.hide}
          letter={item}
          onSaved={(saved, corrected) => {
            sendForm.hide();
            toast.success(fill(corrected ? t.letters.send.corrected : t.letters.send.done, { number: saved.registerNumber }));
          }}
        />
      )}

      <ConfirmDialog
        open={withdrawing}
        onClose={() => setWithdrawing(false)}
        title={fill(t.letters.withdraw.title, { number })}
        confirmLabel={t.letters.withdraw.confirm}
        busyLabel={t.letters.withdraw.working}
        destructive
        pending={withdraw.isPending}
        error={withdraw.error ? describeError(withdraw.error, t) : null}
        reason={{ label: t.letters.withdraw.reason, hint: t.letters.withdraw.reasonHint, max: WITHDRAW_REASON_MAX }}
        onConfirm={(reason) =>
          withdraw.mutate(reason, {
            onSuccess: () => {
              setWithdrawing(false);
              toast.success(fill(t.letters.withdraw.done, { number }));
            },
          })
        }
      >
        {t.letters.withdraw.body}
      </ConfirmDialog>

      <CasePicker
        open={picking}
        onClose={() => setPicking(false)}
        title={fill(t.letters.cases.pickTitle, { number })}
        body={t.letters.cases.pickBody}
        taken={(candidate) => (item.cases.some((linked) => linked.id === candidate.id) ? t.letters.cases.already : undefined)}
        busy={link.isPending}
        error={link.error ? describeError(link.error, t) : null}
        onPick={(picked) =>
          link.mutate(
            { letterId: item.id, caseId: picked.id },
            {
              onSuccess: () => {
                setPicking(false);
                toast.success(fill(t.letters.cases.linked, { letter: number, case: picked.caseNumber }));
              },
            },
          )
        }
      />

      <ConfirmDialog
        open={unlinking !== null}
        onClose={() => setUnlinking(null)}
        title={fill(t.letters.cases.unlinkTitle, { letter: number, case: unlinking?.caseNumber ?? "" })}
        confirmLabel={t.letters.cases.unlinkConfirm}
        busyLabel={t.letters.cases.unlinking}
        pending={unlink.isPending}
        error={unlink.error ? describeError(unlink.error, t) : null}
        onConfirm={() => {
          const target = unlinking;
          if (!target) {
            return;
          }
          unlink.mutate(
            { letterId: item.id, caseId: target.id },
            {
              onSuccess: () => {
                setUnlinking(null);
                toast.success(fill(t.letters.cases.unlinked, { letter: number, case: target.caseNumber }));
              },
            },
          );
        }}
      >
        {t.letters.cases.unlinkBody}
      </ConfirmDialog>
    </>
  );
}
