"use client";

import Link from "next/link";
import { Paperclip, Truck, Undo2 } from "lucide-react";

import { StatusBadge } from "@/components/status-badge";
import type { Transfer, TransferStatus } from "@/lib/api/types";
import { formatDay } from "@/lib/format";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { transferStatusTone, whereabouts } from "@/lib/transfers/rules";

/** How far a transfer is, in a word. */
export function TransferStatusBadge({ status }: { status: TransferStatus }) {
  const t = useT();
  return <StatusBadge tone={transferStatusTone(status)}>{t.transferStatus[status] ?? status}</StatusBadge>;
}

/**
 * One transfer in the list: the item, its journey, and where it is now. The whole row is a
 * link to the transfer.
 */
export function TransferRow({ institutionId, item }: { institutionId: string; item: Transfer }) {
  const t = useT();
  const text = t.transfers;
  const Icon = item.returnOf ? Undo2 : Truck;

  return (
    <Link
      href={routes.transfer(institutionId, item.id)}
      data-testid="transfer-row"
      className="flex items-start gap-3 px-4 py-3.5 outline-none hover:bg-muted/70 focus-visible:bg-muted/70 focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:ring-inset"
    >
      <span
        aria-hidden="true"
        className="mt-0.5 flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
      >
        <Icon className="size-[1.15rem]" />
      </span>
      <span className="min-w-0 flex-1 space-y-1">
        <span className="flex flex-wrap items-start justify-between gap-x-3 gap-y-1.5">
          <span className="min-w-0 text-sm font-semibold break-words text-pretty">{item.itemDescription}</span>
          <TransferStatusBadge status={item.status} />
        </span>
        <span className="block text-sm break-words text-muted-foreground">
          {item.status === "WITHDRAWN"
            ? fill(text.route, { from: item.from.name, to: item.to.name })
            : whereabouts(item, text.where, formatDay)}
        </span>
        <span className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
          <span className="font-mono">{item.transferNumber}</span>
          {item.returnOf && (
            <>
              <span aria-hidden="true">·</span>
              <span>{fill(text.returnOf, { number: item.returnOf.transferNumber })}</span>
            </>
          )}
          {item.status !== "WITHDRAWN" && (
            <>
              <span aria-hidden="true">·</span>
              <span className="break-words">{fill(text.route, { from: item.from.name, to: item.to.name })}</span>
            </>
          )}
          {item.linkedCase && (
            <>
              <span aria-hidden="true">·</span>
              <span className="font-mono">{item.linkedCase.caseNumber}</span>
            </>
          )}
          {item.fileCount > 0 && (
            <>
              <span aria-hidden="true">·</span>
              <span className="inline-flex items-center gap-1">
                <Paperclip aria-hidden="true" className="size-3" />
                {item.fileCount === 1 ? t.letters.row.oneFile : fill(t.letters.row.files, { count: item.fileCount })}
              </span>
            </>
          )}
        </span>
      </span>
    </Link>
  );
}
