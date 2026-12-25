"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";

import { api } from "@/lib/api/client";
import type { CaseLetter, DeliveryMethod, Letter, LetterDirection, LetterStatus, Page } from "@/lib/api/types";
import type { LetterDetails } from "@/lib/letters/letter-schema";
import { letterSortParam, letterViewQuery, type LetterSort, type LetterView } from "@/lib/letters/rules";
import { queryKeys } from "@/lib/query-keys";

const base = (institutionId: string) => `/institutions/${institutionId}/letters`;

export const PAGE_SIZE = 20;

export interface LetterFilters {
  view: LetterView;
  q: string;
  /** Only looked at where the view leaves the status open. */
  status: LetterStatus | null;
  datedFrom: string | null;
  datedTo: string | null;
  sort: LetterSort;
  /** Starts at 1, as people count. */
  page: number;
}

export function useLetterList(institutionId: string, filters: LetterFilters) {
  return useQuery({
    queryKey: queryKeys.recordList(institutionId, "letters", filters),
    queryFn: () =>
      api.get<Page<Letter>>(base(institutionId), {
        query: {
          status: filters.status,
          ...letterViewQuery(filters.view),
          q: filters.q,
          datedFrom: filters.datedFrom,
          datedTo: filters.datedTo,
          page: filters.page - 1,
          size: PAGE_SIZE,
          sort: letterSortParam(filters.sort),
        },
      }),
    placeholderData: keepPreviousData,
  });
}

export function useLetter(institutionId: string, letterId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.record(institutionId, "letters", letterId),
    queryFn: () => api.get<Letter>(`${base(institutionId)}/${letterId}`),
    enabled,
  });
}

/** One entry as it is right now, for when a form has to start over. */
export function fetchLetter(institutionId: string, letterId: string) {
  return api.get<Letter>(`${base(institutionId)}/${letterId}`);
}

export const LETTER_SEARCH_MIN = 2;

/** Looks letters up in the register, to link one to a case. Withdrawn entries are left out. */
export function useLetterSearch(institutionId: string, text: string, enabled = true) {
  const wanted = text.trim();
  return useQuery({
    queryKey: queryKeys.recordSearch(institutionId, "letters", wanted),
    queryFn: async () => {
      const found = await api.get<Page<Letter>>(base(institutionId), { query: { q: wanted, page: 0, size: 8 } });
      return found.content.filter((letter) => letter.status !== "WITHDRAWN");
    },
    enabled: enabled && wanted.length >= LETTER_SEARCH_MIN,
    staleTime: 30_000,
    placeholderData: keepPreviousData,
  });
}

/** The letters linked to a case, for anyone who may see the case: the basic facts of each. */
export function useCaseLetters(institutionId: string, caseId: string) {
  return useQuery({
    queryKey: queryKeys.caseLetters(institutionId, caseId),
    queryFn: () => api.get<CaseLetter[]>(`/institutions/${institutionId}/cases/${caseId}/letters`),
  });
}

/**
 * After anything changed on a letter: put the answer on screen at once, then fetch again
 * whatever was listed from it. The cases it is linked to were told, so those are fetched
 * again too.
 */
function letterChanged(queryClient: QueryClient, institutionId: string, saved?: Letter) {
  if (saved) {
    queryClient.setQueryData(queryKeys.record(institutionId, "letters", saved.id), saved);
  }
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: queryKeys.records(institutionId, "letters") }),
    queryClient.invalidateQueries({ queryKey: queryKeys.cases(institutionId) }),
  ]);
}

export function useEnterLetter(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (letter: LetterDetails & { direction: LetterDirection }) => api.post<Letter>(base(institutionId), letter),
    onSuccess: (saved) => letterChanged(queryClient, institutionId, saved),
  });
}

export function useCorrectLetter(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, ...details }: LetterDetails & { id: string; version: number }) =>
      api.put<Letter>(`${base(institutionId)}/${id}`, details),
    onSuccess: (saved) => letterChanged(queryClient, institutionId, saved),
    // Also after a refusal: "someone else changed this" is followed by showing their change.
    onError: () => letterChanged(queryClient, institutionId),
  });
}

/** Records how and when an outgoing letter left; sent again later, it corrects what was recorded. */
export function useSendLetter(institutionId: string, letterId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (sending: { sentOn: string; deliveryMethod: DeliveryMethod }) =>
      api.put<Letter>(`${base(institutionId)}/${letterId}/dispatch`, sending),
    onSuccess: (saved) => letterChanged(queryClient, institutionId, saved),
    onError: () => letterChanged(queryClient, institutionId),
  });
}

export function useWithdrawLetter(institutionId: string, letterId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (reason: string) => api.post<Letter>(`${base(institutionId)}/${letterId}/withdraw`, { reason }),
    onSuccess: (saved) => letterChanged(queryClient, institutionId, saved),
    onError: () => letterChanged(queryClient, institutionId),
  });
}

/** Says that a letter concerns a case. Doing it twice changes nothing. */
export function useLinkLetter(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ letterId, caseId }: { letterId: string; caseId: string }) =>
      api.put<Letter>(`${base(institutionId)}/${letterId}/cases/${caseId}`),
    onSuccess: (saved) => letterChanged(queryClient, institutionId, saved),
    onError: () => letterChanged(queryClient, institutionId),
  });
}

export function useUnlinkLetter(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ letterId, caseId }: { letterId: string; caseId: string }) =>
      api.delete<Letter>(`${base(institutionId)}/${letterId}/cases/${caseId}`),
    onSuccess: (saved) => letterChanged(queryClient, institutionId, saved),
    onError: () => letterChanged(queryClient, institutionId),
  });
}
