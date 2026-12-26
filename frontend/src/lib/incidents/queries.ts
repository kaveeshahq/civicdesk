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
  CurrentIncident,
  Incident,
  IncidentCategory,
  IncidentSeverity,
  IncidentStatus,
  LinkedCase,
  Page,
} from "@/lib/api/types";
import { incidentViewOpen, type IncidentView } from "@/lib/incidents/rules";
import type { IncidentDetails } from "@/lib/incidents/schema";
import { queryKeys } from "@/lib/query-keys";

const base = (institutionId: string) => `/institutions/${institutionId}/incidents`;

export const PAGE_SIZE = 20;

export interface IncidentFilters {
  view: IncidentView;
  q: string;
  category: IncidentCategory | null;
  severity: IncidentSeverity | null;
  /** Only looked at in the view that shows everything. */
  status: IncidentStatus | null;
  majorOnly: boolean;
  locationId: string | null;
  /** Starts at 1, as people count. */
  page: number;
}

export function useIncidentList(institutionId: string, filters: IncidentFilters) {
  return useQuery({
    queryKey: queryKeys.incidentList(institutionId, filters),
    queryFn: () =>
      api.get<Page<Incident>>(base(institutionId), {
        query: {
          open: incidentViewOpen(filters.view),
          status: filters.view === "all" ? filters.status : undefined,
          category: filters.category,
          severity: filters.severity,
          major: filters.majorOnly ? true : undefined,
          locationId: filters.locationId,
          q: filters.q,
          page: filters.page - 1,
          size: PAGE_SIZE,
          // What began last is what people ask about first.
          sort: "startedAt,desc",
        },
      }),
    placeholderData: keepPreviousData,
  });
}

/** How long "what is disrupted right now" is believed before it is asked for again. */
const CURRENT_FRESH_MS = 30_000;

/** What is disrupted right now, in short: major ones first. Every member may ask for this. */
export function useCurrentIncidents(institutionId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.currentIncidents(institutionId),
    queryFn: () => api.get<CurrentIncident[]>(`${base(institutionId)}/current`),
    staleTime: CURRENT_FRESH_MS,
    // A page left open keeps telling the truth.
    refetchInterval: 2 * 60_000,
    enabled,
  });
}

export function useIncident(institutionId: string, incidentId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.incident(institutionId, incidentId),
    queryFn: () => api.get<Incident>(`${base(institutionId)}/${incidentId}`),
    enabled,
  });
}

/** One incident as it is right now, for when a form has to start over. */
export function fetchIncident(institutionId: string, incidentId: string) {
  return api.get<Incident>(`${base(institutionId)}/${incidentId}`);
}

/** The most the backend gives in one page. A longer timeline is read a page at a time. */
export const TIMELINE_PAGE = 100;

/** Everything that happened to an incident, oldest first. */
export function useIncidentTimeline(institutionId: string, incidentId: string) {
  return useInfiniteQuery({
    queryKey: queryKeys.incidentTimeline(institutionId, incidentId),
    queryFn: ({ pageParam }) =>
      api.get<Page<ActivityEntry>>(`${base(institutionId)}/${incidentId}/timeline`, {
        query: { page: pageParam, size: TIMELINE_PAGE },
      }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.page.number + 1 < last.page.totalPages ? last.page.number + 1 : undefined),
  });
}

/** The cases that are part of an incident, in the order they were made part of it. */
export function useIncidentCases(institutionId: string, incidentId: string) {
  return useQuery({
    queryKey: queryKeys.incidentCases(institutionId, incidentId),
    queryFn: () => api.get<LinkedCase[]>(`${base(institutionId)}/${incidentId}/cases`),
  });
}

/**
 * The incident a case is part of, in short, for anyone who may see the case; nothing when
 * it is part of none.
 */
export function useCaseIncident(institutionId: string, caseId: string) {
  return useQuery({
    queryKey: queryKeys.caseIncident(institutionId, caseId),
    queryFn: async () =>
      (await api.get<CurrentIncident | undefined>(`/institutions/${institutionId}/cases/${caseId}/incident`)) ?? null,
  });
}

export const INCIDENT_SEARCH_MIN = 2;

/** Looks incidents up by number or title, to say which ones a problem is behind. */
export function useIncidentSearch(institutionId: string, text: string, enabled = true) {
  const wanted = text.trim();
  return useQuery({
    queryKey: queryKeys.incidentSearch(institutionId, wanted),
    queryFn: async () =>
      (await api.get<Page<Incident>>(base(institutionId), { query: { q: wanted, page: 0, size: 8, sort: "startedAt,desc" } }))
        .content,
    enabled: enabled && wanted.length >= INCIDENT_SEARCH_MIN,
    staleTime: 30_000,
    placeholderData: keepPreviousData,
  });
}

/**
 * After anything changed on an incident: put the answer on screen at once, then fetch again
 * whatever was listed or counted from it. Its cases are told of every move, a problem lists
 * the incidents it is behind, an asset's story names the incidents it was at fault in, and
 * the home page counts what is disrupted.
 */
function incidentChanged(queryClient: QueryClient, institutionId: string, saved?: Incident) {
  if (saved) {
    queryClient.setQueryData(queryKeys.incident(institutionId, saved.id), saved);
  }
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: queryKeys.incidents(institutionId) }),
    queryClient.invalidateQueries({ queryKey: queryKeys.cases(institutionId) }),
    queryClient.invalidateQueries({ queryKey: queryKeys.problems(institutionId) }),
    queryClient.invalidateQueries({ queryKey: queryKeys.records(institutionId, "assets") }),
    queryClient.invalidateQueries({ queryKey: queryKeys.overview(institutionId) }),
  ]);
}

function useChange<V>(institutionId: string, change: (input: V) => Promise<Incident>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: change,
    onSuccess: (saved) => incidentChanged(queryClient, institutionId, saved),
    // Also after a refusal: "someone else changed this" is followed by showing their change.
    onError: () => incidentChanged(queryClient, institutionId),
  });
}

export function useRecordIncident(institutionId: string) {
  return useChange(institutionId, (details: IncidentDetails) => api.post<Incident>(base(institutionId), details));
}

export function useCorrectIncident(institutionId: string) {
  return useChange(institutionId, ({ id, ...details }: IncidentDetails & { id: string; version: number }) =>
    api.put<Incident>(`${base(institutionId)}/${id}`, details),
  );
}

export interface IncidentMoveRequest {
  status: IncidentStatus;
  /** The workaround, or why it is being looked into again. */
  note?: string;
  resolution?: string;
  /** When things worked again; left out, that is now. */
  restoredAt?: string;
}

export function useMoveIncident(institutionId: string, incidentId: string) {
  return useChange(institutionId, (move: IncidentMoveRequest) =>
    api.post<Incident>(`${base(institutionId)}/${incidentId}/status`, move),
  );
}

/** Makes someone responsible. An incident is never given to nobody. */
export function useAssignIncident(institutionId: string, incidentId: string) {
  return useChange(institutionId, (membershipId: string) =>
    api.put<Incident>(`${base(institutionId)}/${incidentId}/assignee`, { membershipId }),
  );
}

export function useWithdrawIncident(institutionId: string, incidentId: string) {
  return useChange(institutionId, (reason: string) =>
    api.post<Incident>(`${base(institutionId)}/${incidentId}/withdraw`, { reason }),
  );
}

/** A progress update says something about the incident; it does not change the incident itself. */
export function useAddIncidentUpdate(institutionId: string, incidentId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (text: string) => api.post<ActivityEntry>(`${base(institutionId)}/${incidentId}/updates`, { text }),
    onSuccess: () =>
      queryClient.invalidateQueries({ queryKey: queryKeys.incidentTimeline(institutionId, incidentId) }),
  });
}

/**
 * Makes a case part of an incident. The incident is named at the call, not here, so the
 * same hook serves the incident's page and the page of a case.
 */
export function useLinkCase(institutionId: string) {
  return useChange(institutionId, ({ incidentId, caseId }: { incidentId: string; caseId: string }) =>
    api.put<Incident>(`${base(institutionId)}/${incidentId}/cases/${caseId}`),
  );
}

export function useUnlinkCase(institutionId: string) {
  return useChange(institutionId, ({ incidentId, caseId }: { incidentId: string; caseId: string }) =>
    api.delete<Incident>(`${base(institutionId)}/${incidentId}/cases/${caseId}`),
  );
}
