"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";

import { api } from "@/lib/api/client";
import type { CaseTransfer, Page, Transfer, TransferStatus } from "@/lib/api/types";
import { queryKeys } from "@/lib/query-keys";
import { transferViewStatus, type TransferView } from "@/lib/transfers/rules";
import type { TransferDetails } from "@/lib/transfers/transfer-schema";

const base = (institutionId: string) => `/institutions/${institutionId}/transfers`;

export const PAGE_SIZE = 20;

export interface TransferFilters {
  view: TransferView;
  q: string;
  /** Only looked at in the view that shows everything. */
  status: TransferStatus | null;
  /** Transfers that start or end at this location. */
  locationId: string | null;
  /** Starts at 1, as people count. */
  page: number;
}

export function useTransferList(institutionId: string, filters: TransferFilters) {
  return useQuery({
    queryKey: queryKeys.recordList(institutionId, "transfers", filters),
    queryFn: () =>
      api.get<Page<Transfer>>(base(institutionId), {
        query: {
          status: transferViewStatus(filters.view) ?? filters.status,
          locationId: filters.locationId,
          q: filters.q,
          page: filters.page - 1,
          size: PAGE_SIZE,
          sort: "createdAt,desc",
        },
      }),
    placeholderData: keepPreviousData,
  });
}

export function useTransfer(institutionId: string, transferId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.record(institutionId, "transfers", transferId),
    queryFn: () => api.get<Transfer>(`${base(institutionId)}/${transferId}`),
    enabled,
  });
}

/** One transfer as it is right now, for when a form has to start over. */
export function fetchTransfer(institutionId: string, transferId: string) {
  return api.get<Transfer>(`${base(institutionId)}/${transferId}`);
}

/** The transfers of a case, for anyone who may see the case: the basic facts of each, oldest first. */
export function useCaseTransfers(institutionId: string, caseId: string) {
  return useQuery({
    queryKey: queryKeys.caseTransfers(institutionId, caseId),
    queryFn: () => api.get<CaseTransfer[]>(`/institutions/${institutionId}/cases/${caseId}/transfers`),
  });
}

/**
 * After anything changed on a transfer: put the answer on screen at once, then fetch again
 * whatever was listed from it. Its case was told and may have moved along, and the numbers
 * on the home page count transfers, so those are fetched again too.
 */
function transferChanged(queryClient: QueryClient, institutionId: string, saved?: Transfer) {
  if (saved) {
    queryClient.setQueryData(queryKeys.record(institutionId, "transfers", saved.id), saved);
  }
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: queryKeys.records(institutionId, "transfers") }),
    queryClient.invalidateQueries({ queryKey: queryKeys.cases(institutionId) }),
    queryClient.invalidateQueries({ queryKey: queryKeys.overview(institutionId) }),
  ]);
}

function useChange<V>(institutionId: string, change: (input: V) => Promise<Transfer>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: change,
    onSuccess: (saved) => transferChanged(queryClient, institutionId, saved),
    // Also after a refusal: "someone else changed this" is followed by showing their change.
    onError: () => transferChanged(queryClient, institutionId),
  });
}

export function useRequestTransfer(institutionId: string) {
  return useChange(institutionId, (transfer: TransferDetails & { caseId: string | null }) =>
    api.post<Transfer>(base(institutionId), transfer),
  );
}

export function useCorrectTransfer(institutionId: string) {
  return useChange(institutionId, ({ id, ...details }: TransferDetails & { id: string; version: number }) =>
    api.put<Transfer>(`${base(institutionId)}/${id}`, details),
  );
}

export interface Leaving {
  dispatchedOn: string;
  handedOverBy: string;
  carriedBy: string | null;
  note: string | null;
}

/** Records that the item left; sent again later, it corrects what was recorded. */
export function useRecordLeaving(institutionId: string, transferId: string) {
  return useChange(institutionId, (leaving: Leaving) =>
    api.put<Transfer>(`${base(institutionId)}/${transferId}/dispatch`, leaving),
  );
}

export interface Arriving {
  receivedOn: string;
  receivedBy: string;
  handedBackTo: string | null;
  note: string | null;
}

/** Records that the item arrived; sent again later, it corrects what was recorded. */
export function useRecordArriving(institutionId: string, transferId: string) {
  return useChange(institutionId, (arriving: Arriving) =>
    api.put<Transfer>(`${base(institutionId)}/${transferId}/receipt`, arriving),
  );
}

/** Asks for the item to go back the way it came. The answer is a new transfer: the return. */
export function useSendBack(institutionId: string, transferId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (back: { reason: string; accessories: string | null }) =>
      api.post<Transfer>(`${base(institutionId)}/${transferId}/return`, back),
    // Not put in place of the transfer on screen: the answer is another transfer.
    onSettled: () => transferChanged(queryClient, institutionId),
  });
}

export function useCancelTransfer(institutionId: string, transferId: string) {
  return useChange(institutionId, (reason: string) =>
    api.post<Transfer>(`${base(institutionId)}/${transferId}/cancel`, { reason }),
  );
}

export function useWithdrawTransfer(institutionId: string, transferId: string) {
  return useChange(institutionId, (reason: string) =>
    api.post<Transfer>(`${base(institutionId)}/${transferId}/withdraw`, { reason }),
  );
}

/** Says that a transfer belongs to a case. Doing it twice changes nothing. */
export function useLinkTransfer(institutionId: string, transferId: string) {
  return useChange(institutionId, (caseId: string) =>
    api.put<Transfer>(`${base(institutionId)}/${transferId}/case/${caseId}`),
  );
}

export function useUnlinkTransfer(institutionId: string, transferId: string) {
  return useChange(institutionId, () => api.delete<Transfer>(`${base(institutionId)}/${transferId}/case`));
}
