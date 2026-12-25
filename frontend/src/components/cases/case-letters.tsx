"use client";

import { useState } from "react";
import Link from "next/link";
import { Link2, MailOpen, Plus, Send, Unlink } from "lucide-react";
import { toast } from "sonner";

import { ConfirmDialog } from "@/components/confirm-dialog";
import { DetailCard } from "@/components/detail";
import { LetterFormSheet } from "@/components/letters/letter-form-sheet";
import { LetterPicker } from "@/components/letters/letter-picker";
import { LetterStatusBadge } from "@/components/letters/letter-row";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { describeError } from "@/lib/api/error-messages";
import type { Case, CaseLetter } from "@/lib/api/types";
import { formatDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useLinkLetter, useUnlinkLetter } from "@/lib/letters/queries";
import { keyDay } from "@/lib/letters/rules";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { usePanel } from "@/lib/use-panel";

/**
 * The letters a case is about. Everyone who sees the case sees the basic facts of each;
 * those who keep the register can open them, link another, or enter a new one right here.
 */
export function CaseLetters({
  item,
  letters,
  pending,
  failed,
  onRetry,
}: {
  item: Pick<Case, "id" | "caseNumber">;
  letters: readonly CaseLetter[];
  pending: boolean;
  failed: boolean;
  onRetry: () => void;
}) {
  const t = useT();
  const text = t.cases.letters;
  const words = t.letters.cases;
  const { institutionId, can } = useWorkspace();
  const mayOpen = can("institution.correspondence.view");
  const mayManage = can("institution.correspondence.manage");

  const link = useLinkLetter(institutionId);
  const unlink = useUnlinkLetter(institutionId);
  const enterForm = usePanel<null>();
  const [picking, setPicking] = useState(false);
  const [unlinking, setUnlinking] = useState<CaseLetter | null>(null);
  useCloseOnLeave(() => {
    setPicking(false);
    setUnlinking(null);
  });

  // Somebody who only follows the case is not shown an empty box about letters.
  if (!mayManage && letters.length === 0 && !failed) {
    return null;
  }

  return (
    <>
      <DetailCard
        title={text.title}
        count={letters.length}
        testId="case-letters"
        actions={
          mayManage ? (
            <>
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
                {text.link}
              </Button>
              <Button size="sm" variant="outline" className="h-8" onClick={() => enterForm.show(null)}>
                <Plus aria-hidden="true" />
                {text.enter}
              </Button>
            </>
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
        ) : letters.length === 0 ? (
          <p className="text-sm text-muted-foreground">{text.empty}</p>
        ) : (
          <ul className="space-y-4">
            {letters.map((letter) => {
              const incoming = letter.direction === "INCOMING";
              const Icon = incoming ? MailOpen : Send;
              const day = keyDay(letter);
              const subject = <span className="text-sm font-medium break-words">{letter.subject}</span>;
              return (
                <li key={letter.id} className="flex items-start gap-3" data-testid="case-letter">
                  <Icon aria-hidden="true" className="mt-0.5 size-4 shrink-0 text-muted-foreground" />
                  <div className="min-w-0 flex-1 space-y-1">
                    <p className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
                      {mayOpen ? (
                        <Link
                          href={routes.letter(institutionId, letter.id)}
                          className="min-w-0 rounded-sm underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50"
                        >
                          {subject}
                        </Link>
                      ) : (
                        subject
                      )}
                      <LetterStatusBadge status={letter.status} />
                    </p>
                    <p className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
                      <span className="font-mono">{letter.registerNumber}</span>
                      <span aria-hidden="true">·</span>
                      <span>{t.letterKinds[letter.direction] ?? letter.direction}</span>
                      <span aria-hidden="true">·</span>
                      <span className="break-words">
                        {fill(incoming ? t.letters.row.from : t.letters.row.to, { name: letter.correspondent })}
                      </span>
                      <span aria-hidden="true">·</span>
                      <span>
                        {day
                          ? fill(day.kind === "received" ? t.letters.row.received : t.letters.row.sent, {
                              date: formatDay(day.day),
                            })
                          : fill(t.letters.row.dated, { date: formatDay(letter.letterDate) })}
                      </span>
                    </p>
                  </div>
                  {mayManage && letter.status !== "WITHDRAWN" && (
                    <Button
                      size="sm"
                      variant="ghost"
                      className="h-8 shrink-0"
                      aria-label={fill(t.cases.letters.unlinkNamed, { number: letter.registerNumber })}
                      onClick={() => {
                        unlink.reset();
                        setUnlinking(letter);
                      }}
                    >
                      <Unlink aria-hidden="true" />
                      <span className="hidden sm:inline">{words.unlink}</span>
                    </Button>
                  )}
                </li>
              );
            })}
          </ul>
        )}
      </DetailCard>

      {mayManage && (
        <>
          <LetterFormSheet
            key={enterForm.seq}
            open={enterForm.open}
            onClose={enterForm.hide}
            existing={null}
            forCase={{ id: item.id, caseNumber: item.caseNumber }}
            onSaved={(saved, how) => {
              enterForm.hide();
              const said = { number: saved.registerNumber, case: item.caseNumber };
              if (how === "not-linked") {
                toast.warning(fill(t.letters.form.enteredNotLinked, said));
              } else {
                toast.success(fill(t.letters.form.enteredAndLinked, said));
              }
            }}
          />

          <LetterPicker
            open={picking}
            onClose={() => setPicking(false)}
            title={fill(text.pickTitle, { number: item.caseNumber })}
            body={text.pickBody}
            taken={(candidate) => (letters.some((linked) => linked.id === candidate.id) ? words.already : undefined)}
            busy={link.isPending}
            error={link.error ? describeError(link.error, t) : null}
            onPick={(picked) =>
              link.mutate(
                { letterId: picked.id, caseId: item.id },
                {
                  onSuccess: () => {
                    setPicking(false);
                    toast.success(fill(words.linked, { letter: picked.registerNumber, case: item.caseNumber }));
                  },
                },
              )
            }
          />

          <ConfirmDialog
            open={unlinking !== null}
            onClose={() => setUnlinking(null)}
            title={fill(words.unlinkTitle, { letter: unlinking?.registerNumber ?? "", case: item.caseNumber })}
            confirmLabel={words.unlinkConfirm}
            busyLabel={words.unlinking}
            pending={unlink.isPending}
            error={unlink.error ? describeError(unlink.error, t) : null}
            onConfirm={() => {
              const target = unlinking;
              if (!target) {
                return;
              }
              unlink.mutate(
                { letterId: target.id, caseId: item.id },
                {
                  onSuccess: () => {
                    setUnlinking(null);
                    toast.success(fill(words.unlinked, { letter: target.registerNumber, case: item.caseNumber }));
                  },
                },
              );
            }}
          >
            {words.unlinkBody}
          </ConfirmDialog>
        </>
      )}
    </>
  );
}
