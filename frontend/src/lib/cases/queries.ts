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
  Case,
  CaseCategory,
  CasePriority,
  CaseStatus,
  CaseTimelineEntry,
  CaseType,
  EquipmentChoice,
  Member,
  Overview,
  Page,
} from "@/lib/api/types";
import { sortParam, viewQuery, type CaseSort, type CaseView } from "@/lib/cases/rules";
import { queryKeys } from "@/lib/query-keys";

const base = (institutionId: string) => `/institutions/${institutionId}/cases`;

export const PAGE_SIZE = 20;

export interface CaseFilters {
  view: CaseView;
  q: string;
  type: CaseType | null;
  category: CaseCategory | null;
  priority: CasePriority | null;
  /** Only looked at in the "all" view; the other views decide the stage themselves. */
  status: CaseStatus | null;
  departmentId: string | null;
  locationId: string | null;
  sort: CaseSort;
  /** Starts at 1, as people count. */
  page: number;
}

export function useCaseList(institutionId: string, membershipId: string, filters: CaseFilters) {
  return useQuery({
    queryKey: queryKeys.caseList(institutionId, filters),
    queryFn: () =>
      api.get<Page<Case>>(base(institutionId), {
        query: {
          status: filters.view === "all" ? filters.status : undefined,
          ...viewQuery(filters.view, membershipId),
          q: filters.q,
          type: filters.type,
          category: filters.category,
          priority: filters.priority,
          departmentId: filters.departmentId,
          locationId: filters.locationId,
          page: filters.page - 1,
          size: PAGE_SIZE,
          sort: sortParam(filters.sort),
        },
      }),
    placeholderData: keepPreviousData,
  });
}

export const PREVIEW_SIZE = 5;

/** The first few cases of a quick view, for the home page. */
export function useCasePreview(institutionId: string, membershipId: string, view: CaseView, enabled = true) {
  return useQuery({
    queryKey: queryKeys.casePreview(institutionId, view),
    queryFn: () =>
      api.get<Page<Case>>(base(institutionId), {
        query: {
          ...viewQuery(view, membershipId),
          page: 0,
          size: PREVIEW_SIZE,
          // Work waiting for someone is a queue: the longest wait first. One’s own reports
          // read better with the latest on top.
          sort: view === "mine" ? "createdAt,desc" : "createdAt,asc",
        },
      }),
    enabled,
  });
}

export function useCase(institutionId: string, caseId: string) {
  return useQuery({
    queryKey: queryKeys.case(institutionId, caseId),
    queryFn: () => api.get<Case>(`${base(institutionId)}/${caseId}`),
  });
}

/** One case as it is right now, for when a form has to start over. */
export function fetchCase(institutionId: string, caseId: string) {
  return api.get<Case>(`${base(institutionId)}/${caseId}`);
}

/** The most the backend gives in one page. A longer history is read a page at a time. */
export const TIMELINE_PAGE = 100;

/** Everything that happened to a case, oldest first. */
export function useCaseTimeline(institutionId: string, caseId: string) {
  return useInfiniteQuery({
    queryKey: queryKeys.caseTimeline(institutionId, caseId),
    queryFn: ({ pageParam }) =>
      api.get<Page<CaseTimelineEntry>>(`${base(institutionId)}/${caseId}/timeline`, {
        query: { page: pageParam, size: TIMELINE_PAGE },
      }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.page.number + 1 < last.page.totalPages ? last.page.number + 1 : undefined),
  });
}

/** What a report or a correction sends. Empty text and "nothing chosen" go as null. */
export interface CaseDetails {
  category: CaseCategory;
  priority: CasePriority;
  title: string;
  description: string;
  equipmentDescription: string | null;
  equipmentIdentifier: string | null;
  departmentId: string | null;
  locationId: string | null;
  assetId: string | null;
}

/**
 * After anything changed on a case: put the answer on screen at once, then fetch again
 * whatever was counted or listed from it.
 */
function caseChanged(queryClient: QueryClient, institutionId: string, saved?: Case) {
  if (saved) {
    queryClient.setQueryData(queryKeys.case(institutionId, saved.id), saved);
  }
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: queryKeys.cases(institutionId) }),
    queryClient.invalidateQueries({ queryKey: queryKeys.overview(institutionId) }),
  ]);
}

export function useReportCase(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (report: CaseDetails & { type: CaseType }) => api.post<Case>(base(institutionId), report),
    onSuccess: (saved) => caseChanged(queryClient, institutionId, saved),
  });
}

export function useCorrectCase(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, ...details }: CaseDetails & { id: string; version: number }) =>
      api.put<Case>(`${base(institutionId)}/${id}`, details),
    onSuccess: (saved) => caseChanged(queryClient, institutionId, saved),
    // Also after a refusal: "someone else changed this" is followed by showing their change.
    onError: () => caseChanged(queryClient, institutionId),
  });
}

export interface CaseMoveRequest {
  status: CaseStatus;
  note?: string;
  resolution?: string;
}

export function useMoveCase(institutionId: string, caseId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (move: CaseMoveRequest) => api.post<Case>(`${base(institutionId)}/${caseId}/status`, move),
    onSuccess: (saved) => caseChanged(queryClient, institutionId, saved),
    onError: () => caseChanged(queryClient, institutionId),
  });
}

export function useDecideApproval(institutionId: string, caseId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (decision: { approved: boolean; note?: string }) =>
      api.post<Case>(`${base(institutionId)}/${caseId}/approval`, decision),
    onSuccess: (saved) => caseChanged(queryClient, institutionId, saved),
    onError: () => caseChanged(queryClient, institutionId),
  });
}

/** Gives the case to a member of IT staff, or to nobody. */
export function useAssignCase(institutionId: string, caseId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (membershipId: string | null) =>
      api.put<Case>(`${base(institutionId)}/${caseId}/assignee`, { membershipId }),
    onSuccess: (saved) => caseChanged(queryClient, institutionId, saved),
    onError: () => caseChanged(queryClient, institutionId),
  });
}

export function useSetNextAction(institutionId: string, caseId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (nextAction: string | null) =>
      api.put<Case>(`${base(institutionId)}/${caseId}/next-action`, { nextAction }),
    onSuccess: (saved) => caseChanged(queryClient, institutionId, saved),
    onError: () => caseChanged(queryClient, institutionId),
  });
}

export function useAddComment(institutionId: string, caseId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (text: string) => api.post<CaseTimelineEntry>(`${base(institutionId)}/${caseId}/comments`, { text }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queryKeys.caseTimeline(institutionId, caseId) }),
  });
}

/**
 * Who a case can be given to: the active IT Officers and Institution Administrators, by
 * name. The backend has no list of "people who may work on cases", so the two roles that
 * may are asked for one after the other.
 */
export function useCaseAssignees(institutionId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.caseAssignees(institutionId),
    queryFn: async () => {
      const ask = (role: string) =>
        api.get<Page<Member>>(`/institutions/${institutionId}/members`, {
          query: { role, status: "ACTIVE", page: 0, size: 100, sort: "createdAt,asc" },
        });
      const [officers, administrators] = await Promise.all([ask("IT_OFFICER"), ask("INSTITUTION_ADMIN")]);
      const byId = new Map<string, Member>();
      for (const member of [...officers.content, ...administrators.content]) {
        byId.set(member.id, member);
      }
      return [...byId.values()].sort((a, b) => a.displayName.localeCompare(b.displayName));
    },
    staleTime: 60_000,
    enabled,
  });
}

/** The equipment in the person's own care. Every member may ask for this. */
export function useMyEquipment(institutionId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.myEquipment(institutionId),
    queryFn: () => api.get<EquipmentChoice[]>(`/institutions/${institutionId}/assets/mine`),
    staleTime: 60_000,
    enabled,
  });
}

export const ASSET_SEARCH_MIN = 2;

/** Looks equipment up in the whole register, for those who may see all of it. */
export function useAssetSearch(institutionId: string, text: string, enabled = true) {
  const wanted = text.trim();
  return useQuery({
    queryKey: queryKeys.assetSearch(institutionId, wanted),
    queryFn: async () => {
      const found = await api.get<Page<EquipmentChoice>>(`/institutions/${institutionId}/assets`, {
        query: { q: wanted, page: 0, size: 8 },
      });
      // A case cannot name what the institution no longer has.
      return found.content.filter((asset) => asset.status !== "DISPOSED" && asset.status !== "WITHDRAWN");
    },
    enabled: enabled && wanted.length >= ASSET_SEARCH_MIN,
    staleTime: 30_000,
    placeholderData: keepPreviousData,
  });
}

export const CASE_SEARCH_MIN = 2;

/** Looks cases up by number or title, to link a letter or a transfer to one. */
export function useCaseSearch(institutionId: string, text: string, enabled = true) {
  const wanted = text.trim();
  return useQuery({
    queryKey: queryKeys.caseSearch(institutionId, wanted),
    queryFn: async () => (await api.get<Page<Case>>(base(institutionId), { query: { q: wanted, page: 0, size: 8 } })).content,
    enabled: enabled && wanted.length >= CASE_SEARCH_MIN,
    staleTime: 30_000,
    placeholderData: keepPreviousData,
  });
}

/** The headline numbers, for those who may open the reports. */
export function useOverview(institutionId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.overview(institutionId),
    queryFn: () => api.get<Overview>(`/institutions/${institutionId}/reports/overview`),
    enabled,
  });
}
