"use client";

import Link from "next/link";
import { MailOpen, Paperclip, Send } from "lucide-react";

import { StatusBadge } from "@/components/status-badge";
import type { Letter, LetterStatus } from "@/lib/api/types";
import { formatDay } from "@/lib/format";
import { keyDay, letterStatusTone } from "@/lib/letters/rules";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";

/** Where an entry stands, in a word. */
export function LetterStatusBadge({ status }: { status: LetterStatus }) {
  const t = useT();
  return <StatusBadge tone={letterStatusTone(status)}>{t.letterStatus[status] ?? status}</StatusBadge>;
}

/**
 * One letter in the register: its subject, who it is from or to, its numbers, and where it
 * stands. The whole row is a link to the entry.
 */
export function LetterRow({ institutionId, item }: { institutionId: string; item: Letter }) {
  const t = useT();
  const text = t.letters.row;
  const incoming = item.direction === "INCOMING";
  const Icon = incoming ? MailOpen : Send;
  const day = keyDay(item);

  const facts: string[] = [fill(incoming ? text.from : text.to, { name: item.correspondent })];
  if (item.referenceNumber) {
    facts.push(fill(text.reference, { number: item.referenceNumber }));
  }
  facts.push(
    day
      ? fill(day.kind === "received" ? text.received : text.sent, { date: formatDay(day.day) })
      : fill(text.dated, { date: formatDay(item.letterDate) }),
  );

  return (
    <Link
      href={routes.letter(institutionId, item.id)}
      data-testid="letter-row"
      className="flex items-start gap-3 px-4 py-3.5 outline-none hover:bg-muted/70 focus-visible:bg-muted/70 focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:ring-inset"
    >
      <span
        aria-hidden="true"
        title={t.letterKinds[item.direction]}
        className="mt-0.5 flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
      >
        <Icon className="size-[1.15rem]" />
      </span>
      <span className="min-w-0 flex-1 space-y-1">
        <span className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
          <span className="min-w-0 text-sm font-semibold break-words text-pretty">{item.subject}</span>
          <LetterStatusBadge status={item.status} />
        </span>
        <span className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
          <span className="font-mono">{item.registerNumber}</span>
          <span className="sr-only">{t.letterKinds[item.direction]}</span>
          {facts.map((fact) => (
            <span key={fact} className="contents">
              <span aria-hidden="true">·</span>
              <span className="break-words">{fact}</span>
            </span>
          ))}
          {item.fileCount > 0 && (
            <>
              <span aria-hidden="true">·</span>
              <span className="inline-flex items-center gap-1">
                <Paperclip aria-hidden="true" className="size-3" />
                {item.fileCount === 1 ? text.oneFile : fill(text.files, { count: item.fileCount })}
              </span>
            </>
          )}
        </span>
      </span>
    </Link>
  );
}
