"use client";

import Link from "next/link";
import {
  ArrowLeftRight,
  ClipboardList,
  HeartPulse,
  SearchCheck,
  ShoppingCart,
  UserRound,
  Wrench,
  type LucideIcon,
} from "lucide-react";

import { DetailCard } from "@/components/detail";
import { ErrorState } from "@/components/states/error-state";
import { StatusBadge } from "@/components/status-badge";
import { Skeleton } from "@/components/ui/skeleton";
import type { AssetStoryEntry, AssetStoryKind } from "@/lib/api/types";
import { storyHref, storyStatus } from "@/lib/assets/rules";
import { formatDay, withFriendlyDays } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";

const ICONS: Record<AssetStoryKind, LucideIcon> = {
  ASSIGNMENT: UserRound,
  MAINTENANCE: Wrench,
  CASE: ClipboardList,
  TRANSFER: ArrowLeftRight,
  INCIDENT: HeartPulse,
  PROBLEM: SearchCheck,
  PROCUREMENT: ShoppingCart,
};

/**
 * Everything that was done with an asset, the latest first: who held it, the work done on
 * it, and the cases, transfers and other records that name it. Each line leads to its
 * record for those who may open it.
 */
export function AssetStory({
  entries,
  pending,
  error,
  onRetry,
  retrying,
}: {
  entries: readonly AssetStoryEntry[];
  pending: boolean;
  /** Set only when there is nothing to show because loading failed. */
  error: unknown;
  onRetry: () => void;
  retrying: boolean;
}) {
  const t = useT();
  const text = t.assets.story;
  const { institutionId, can } = useWorkspace();
  const labels = { caseStatus: t.caseStatus, transferStatus: t.transferStatus, holdsNow: text.holdsNow };

  return (
    <DetailCard title={text.title}>
      {pending ? (
        <div role="status" aria-label={t.app.loading} className="space-y-4">
          <Skeleton className="h-4 w-2/3" />
          <Skeleton className="h-4 w-1/2" />
        </div>
      ) : error ? (
        <ErrorState className="border-0 py-6" title={text.loadFailed} error={error} onRetry={onRetry} retrying={retrying} />
      ) : entries.length === 0 ? (
        <p className="text-sm text-muted-foreground">{text.empty}</p>
      ) : (
        <ol className="space-y-5" data-testid="asset-story">
          {entries.map((entry) => {
            const Icon = ICONS[entry.kind] ?? ClipboardList;
            const href = storyHref(entry, institutionId, can);
            const status = storyStatus(entry, labels);
            return (
              <li key={`${entry.kind}-${entry.id}`} className="flex gap-3" data-kind={entry.kind}>
                <span
                  aria-hidden="true"
                  className="mt-0.5 flex size-7 shrink-0 items-center justify-center rounded-full bg-muted text-muted-foreground"
                >
                  <Icon className="size-3.5" />
                </span>
                <div className="min-w-0 flex-1 space-y-1">
                  <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-muted-foreground">
                    <span className="font-medium text-foreground/80">{text.kinds[entry.kind] ?? entry.kind}</span>
                    <span aria-hidden="true">·</span>
                    <time dateTime={entry.date}>{formatDay(entry.date)}</time>
                    {entry.reference && (
                      <>
                        <span aria-hidden="true">·</span>
                        {href ? (
                          <Link
                            href={href}
                            className="rounded-sm font-mono font-medium text-foreground underline underline-offset-4 outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
                          >
                            {entry.reference}
                          </Link>
                        ) : (
                          <span className="font-mono">{entry.reference}</span>
                        )}
                      </>
                    )}
                    {status && <StatusBadge>{status}</StatusBadge>}
                  </p>
                  <p className="text-sm leading-relaxed break-words">{withFriendlyDays(entry.summary)}</p>
                </div>
              </li>
            );
          })}
        </ol>
      )}
    </DetailCard>
  );
}
