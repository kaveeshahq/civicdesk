"use client";

import { DetailCard } from "@/components/detail";
import { ErrorState } from "@/components/states/error-state";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { Spinner } from "@/components/ui/spinner";
import { formatDateTime, withFriendlyDays } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import type { RecordKind } from "@/lib/query-keys";
import { describeHistoryEntry, useRecordHistory, type HistoryWords } from "@/lib/record-history";

/**
 * Everything that happened to a letter, a transfer or an asset's entry, oldest first, each entry a sentence:
 * who did what, and when, with what was noted along with it.
 */
export function RecordHistory({
  kind,
  id,
  words,
  friendlyDays = false,
}: {
  kind: RecordKind;
  id: string;
  words: HistoryWords & { title: string; loadFailed: string; showMore: string };
  /**
   * The notes were partly written by the backend, with days as `2026-12-19`: show those
   * the way the rest of the app writes days.
   */
  friendlyDays?: boolean;
}) {
  const t = useT();
  const { institutionId } = useWorkspace();
  const history = useRecordHistory(institutionId, kind, id);
  const entries = history.data?.pages.flatMap((page) => page.content) ?? [];

  return (
    <DetailCard title={words.title}>
      {history.isPending ? (
        <div role="status" aria-label={t.app.loading} className="space-y-4">
          <Skeleton className="h-4 w-2/3" />
          <Skeleton className="h-4 w-1/2" />
        </div>
      ) : history.isError && entries.length === 0 ? (
        <ErrorState
          className="border-0 py-6"
          title={words.loadFailed}
          error={history.error}
          onRetry={() => void history.refetch()}
          retrying={history.isFetching}
        />
      ) : (
        <>
          <ol className="space-y-5" data-testid="record-history">
            {entries.map((entry) => {
              const line = describeHistoryEntry(entry, words);
              return (
                <li key={entry.id} className="flex gap-3">
                  <span aria-hidden="true" className="flex w-4 shrink-0 justify-center pt-1.5">
                    <span className="size-2 rounded-full bg-primary/50" />
                  </span>
                  <div className="min-w-0 flex-1 space-y-1">
                    <p className="flex flex-wrap items-baseline gap-x-2 gap-y-0.5">
                      <span className="text-sm">{line.sentence}</span>
                      <time dateTime={entry.occurredAt} className="text-xs text-muted-foreground">
                        {formatDateTime(entry.occurredAt)}
                      </time>
                    </p>
                    {line.note && (
                      <p className="border-l-2 border-border pl-3 text-sm leading-relaxed break-words whitespace-pre-wrap text-muted-foreground">
                        {friendlyDays ? withFriendlyDays(line.note) : line.note}
                      </p>
                    )}
                  </div>
                </li>
              );
            })}
          </ol>
          {history.hasNextPage && (
            <Button
              variant="outline"
              className="mt-5"
              disabled={history.isFetchingNextPage}
              onClick={() => void history.fetchNextPage()}
            >
              {history.isFetchingNextPage && <Spinner aria-hidden="true" />}
              {history.isFetchingNextPage ? t.common.loadingMore : words.showMore}
            </Button>
          )}
        </>
      )}
    </DetailCard>
  );
}
