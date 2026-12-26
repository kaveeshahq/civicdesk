"use client";

import { useInfiniteQuery } from "@tanstack/react-query";

import { api } from "@/lib/api/client";
import type { Page, RecordHistoryEntry } from "@/lib/api/types";
import { fill } from "@/lib/messages/fill";
import { queryKeys, type RecordKind } from "@/lib/query-keys";

/** The most the backend gives in one page. A longer history is read a page at a time. */
export const HISTORY_PAGE = 100;

/** Everything that happened to a letter, a transfer or an asset's entry, oldest first. */
export function useRecordHistory(institutionId: string, kind: RecordKind, id: string) {
  return useInfiniteQuery({
    queryKey: queryKeys.recordHistory(institutionId, kind, id),
    queryFn: ({ pageParam }) =>
      api.get<Page<RecordHistoryEntry>>(`/institutions/${institutionId}/${kind}/${id}/history`, {
        query: { page: pageParam, size: HISTORY_PAGE },
      }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.page.number + 1 < last.page.totalPages ? last.page.number + 1 : undefined),
  });
}

export interface HistoryWords {
  someone: string;
  types: Record<string, string>;
  unknown: string;
}

/** One entry as a sentence ("Nimal Silva recorded that it was sent"), and what was written along with it. */
export function describeHistoryEntry(entry: RecordHistoryEntry, words: HistoryWords): { sentence: string; note: string | null } {
  const actor = entry.actor?.displayName ?? words.someone;
  const note = entry.note?.trim() ? entry.note.trim() : null;
  return { sentence: fill(words.types[entry.type] ?? words.unknown, { actor }), note };
}
