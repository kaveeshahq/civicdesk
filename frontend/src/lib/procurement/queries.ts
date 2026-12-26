"use client";

import {
  keepPreviousData,
  useInfiniteQuery,
  useMutation,
  useQuery,
  useQueryClient,
  type QueryClient,
} from "@tanstack/react-query";

import { api } from "@/lib/api/client";
import type {
  ActivityEntry,
  Page,
  ProcurementKind,
  ProcurementRequest,
  ProcurementStatus,
  Quotation,
  RegisteredAsset,
} from "@/lib/api/types";
import { viewQuery, viewTakesStage, type ProcurementView } from "@/lib/procurement/rules";
import type {
  OrderDetails,
  QuotationDetails,
  ReceiptDetails,
  RegisterDetails,
  RequestDetails,
} from "@/lib/procurement/schema";
import { queryKeys } from "@/lib/query-keys";

const base = (institutionId: string) => `/institutions/${institutionId}/procurement-requests`;

export const PAGE_SIZE = 20;

export interface ProcurementFilters {
  view: ProcurementView;
  q: string;
  kind: ProcurementKind | null;
  departmentId: string | null;
  /** Only looked at in the views that leave the stage open. */
  status: ProcurementStatus | null;
  /** Starts at 1, as people count. */
  page: number;
}

export function useProcurementList(institutionId: string, filters: ProcurementFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.procurementList(institutionId, filters),
    queryFn: () =>
      api.get<Page<ProcurementRequest>>(base(institutionId), {
        query: {
          ...(viewTakesStage(filters.view) ? { status: filters.status } : {}),
          ...viewQuery(filters.view),
          kind: filters.kind,
          departmentId: filters.departmentId,
          q: filters.q,
          page: filters.page - 1,
          size: PAGE_SIZE,
        },
      }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useProcurementRequest(institutionId: string, requestId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.procurementRequest(institutionId, requestId),
    queryFn: () => api.get<ProcurementRequest>(`${base(institutionId)}/${requestId}`),
    enabled,
  });
}

/** One request as it is right now, for when a form has to start over. */
export function fetchProcurementRequest(institutionId: string, requestId: string) {
  return api.get<ProcurementRequest>(`${base(institutionId)}/${requestId}`);
}

/** The most the backend gives in one page. A longer timeline is read a page at a time. */
export const TIMELINE_PAGE = 100;

/** Everything that happened to a request, oldest first. */
export function useProcurementTimeline(institutionId: string, requestId: string) {
  return useInfiniteQuery({
    queryKey: queryKeys.procurementTimeline(institutionId, requestId),
    queryFn: ({ pageParam }) =>
      api.get<Page<ActivityEntry>>(`${base(institutionId)}/${requestId}/timeline`, {
        query: { page: pageParam, size: TIMELINE_PAGE },
      }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.page.number + 1 < last.page.totalPages ? last.page.number + 1 : undefined),
  });
}

/** The quotations of a request, in the order they were added, withdrawn ones included. */
export function useQuotations(institutionId: string, requestId: string) {
  return useQuery({
    queryKey: queryKeys.quotations(institutionId, requestId),
    queryFn: () => api.get<Quotation[]>(`${base(institutionId)}/${requestId}/quotations`),
  });
}

/** How many requests of one case are shown on its page. A case rarely has more than one or two. */
const CASE_REQUESTS = 20;

/** The requests that came from a case, as far as the reader may see them, the oldest first. */
export function useCaseProcurement(institutionId: string, caseId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.caseProcurement(institutionId, caseId),
    queryFn: async () =>
      (
        await api.get<Page<ProcurementRequest>>(base(institutionId), {
          query: { caseId, page: 0, size: CASE_REQUESTS, sort: "createdAt,asc" },
        })
      ).content,
    enabled,
  });
}

/**
 * After anything changed on a request: put the answer on screen at once, then fetch again
 * whatever was listed or counted from it. The case it came from is told of every move, the
 * asset it is about shows it in its story, what arrived becomes assets, and the home page
 * counts what waits.
 */
function procurementChanged(queryClient: QueryClient, institutionId: string, saved?: ProcurementRequest) {
  if (saved) {
    queryClient.setQueryData(queryKeys.procurementRequest(institutionId, saved.id), saved);
  }
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: queryKeys.procurement(institutionId) }),
    queryClient.invalidateQueries({ queryKey: queryKeys.cases(institutionId) }),
    queryClient.invalidateQueries({ queryKey: queryKeys.records(institutionId, "assets") }),
    queryClient.invalidateQueries({ queryKey: queryKeys.overview(institutionId) }),
  ]);
}

function useChange<V>(institutionId: string, change: (input: V) => Promise<ProcurementRequest>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: change,
    onSuccess: (saved) => procurementChanged(queryClient, institutionId, saved),
    // Also after a refusal: "someone else changed this" is followed by showing their change.
    onError: () => procurementChanged(queryClient, institutionId),
  });
}

/** Something that changes a request without answering with the request itself. */
function useSideChange<V, R>(institutionId: string, change: (input: V) => Promise<R>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: change,
    onSuccess: () => procurementChanged(queryClient, institutionId),
    onError: () => procurementChanged(queryClient, institutionId),
  });
}

export function useDraftRequest(institutionId: string) {
  return useChange(institutionId, (details: RequestDetails) => api.post<ProcurementRequest>(base(institutionId), details));
}

export function useChangeRequest(institutionId: string) {
  return useChange(institutionId, ({ id, ...details }: RequestDetails & { id: string; version: number }) =>
    api.put<ProcurementRequest>(`${base(institutionId)}/${id}`, details),
  );
}

export interface ProcurementMove {
  /** Hand in, send back, cancel or close. The other stages have requests of their own. */
  status: "SUBMITTED" | "DRAFT" | "CANCELLED" | "CLOSED";
  note?: string;
}

export function useMoveRequest(institutionId: string, requestId: string) {
  return useChange(institutionId, (move: ProcurementMove) =>
    api.post<ProcurementRequest>(`${base(institutionId)}/${requestId}/status`, move),
  );
}

export function useApproveRequest(institutionId: string, requestId: string) {
  return useChange(institutionId, (note: string) =>
    api.post<ProcurementRequest>(`${base(institutionId)}/${requestId}/approve`, note ? { note } : {}),
  );
}

export function useRejectRequest(institutionId: string, requestId: string) {
  return useChange(institutionId, (reason: string) =>
    api.post<ProcurementRequest>(`${base(institutionId)}/${requestId}/reject`, { reason }),
  );
}

export function useRecordOrder(institutionId: string, requestId: string) {
  return useChange(institutionId, (order: OrderDetails) =>
    api.post<ProcurementRequest>(`${base(institutionId)}/${requestId}/order`, order),
  );
}

export function useRecordReceipt(institutionId: string, requestId: string) {
  return useChange(institutionId, (receipt: ReceiptDetails) =>
    api.post<ProcurementRequest>(`${base(institutionId)}/${requestId}/receipt`, receipt),
  );
}

/** Enters one piece of what arrived in the asset register. */
export function useRegisterArrived(institutionId: string, requestId: string) {
  return useSideChange(institutionId, (piece: RegisterDetails) =>
    api.post<RegisteredAsset>(`${base(institutionId)}/${requestId}/assets`, piece),
  );
}

// --- quotations --------------------------------------------------------------------------

const quotationsOf = (institutionId: string, requestId: string) => `${base(institutionId)}/${requestId}/quotations`;

export function useAddQuotation(institutionId: string, requestId: string) {
  return useSideChange(institutionId, (details: QuotationDetails) =>
    api.post<Quotation>(quotationsOf(institutionId, requestId), details),
  );
}

export function useCorrectQuotation(institutionId: string, requestId: string) {
  return useSideChange(institutionId, ({ id, ...details }: QuotationDetails & { id: string; version: number }) =>
    api.put<Quotation>(`${quotationsOf(institutionId, requestId)}/${id}`, details),
  );
}

export function useWithdrawQuotation(institutionId: string, requestId: string) {
  return useSideChange(institutionId, ({ quotationId, reason }: { quotationId: string; reason: string }) =>
    api.post<Quotation>(`${quotationsOf(institutionId, requestId)}/${quotationId}/withdraw`, { reason }),
  );
}

/** Marks a quotation as the one to go with, in place of whichever was. */
export function useRecommendQuotation(institutionId: string, requestId: string) {
  return useSideChange(institutionId, ({ quotationId, reason }: { quotationId: string; reason: string }) =>
    api.put<Quotation>(
      `${quotationsOf(institutionId, requestId)}/${quotationId}/recommendation`,
      reason ? { reason } : {},
    ),
  );
}

export function useUnrecommendQuotation(institutionId: string, requestId: string) {
  return useSideChange(institutionId, (quotationId: string) =>
    api.delete<Quotation>(`${quotationsOf(institutionId, requestId)}/${quotationId}/recommendation`),
  );
}
