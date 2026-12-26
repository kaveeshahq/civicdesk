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
  LinkedCase,
  LinkedIncident,
  OpenAction,
  Page,
  Problem,
  ProblemAction,
  ProblemCandidates,
  ProblemCategory,
  ProblemStatus,
} from "@/lib/api/types";
import { problemViewQuery, type ProblemView } from "@/lib/problems/rules";
import type { ProblemDetails } from "@/lib/problems/schema";
import { queryKeys } from "@/lib/query-keys";

const base = (institutionId: string) => `/institutions/${institutionId}/problems`;

export const PAGE_SIZE = 20;

export interface ProblemFilters {
  view: ProblemView;
  q: string;
  category: ProblemCategory | null;
  /** Only looked at in the view that shows everything. */
  status: ProblemStatus | null;
  /** Starts at 1, as people count. */
  page: number;
}

export function useProblemList(institutionId: string, filters: ProblemFilters) {
  return useQuery({
    queryKey: queryKeys.problemList(institutionId, filters),
    queryFn: () =>
      api.get<Page<Problem>>(base(institutionId), {
        query: {
          ...problemViewQuery(filters.view),
          status: filters.view === "all" ? filters.status : undefined,
          category: filters.category,
          q: filters.q,
          page: filters.page - 1,
          size: PAGE_SIZE,
          sort: "createdAt,desc",
        },
      }),
    placeholderData: keepPreviousData,
  });
}

export function useProblem(institutionId: string, problemId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.problem(institutionId, problemId),
    queryFn: () => api.get<Problem>(`${base(institutionId)}/${problemId}`),
    enabled,
  });
}

/** One problem as it is right now, for when a form has to start over. */
export function fetchProblem(institutionId: string, problemId: string) {
  return api.get<Problem>(`${base(institutionId)}/${problemId}`);
}

/** The most the backend gives in one page. A longer timeline is read a page at a time. */
export const TIMELINE_PAGE = 100;

/** Everything that happened to a problem, oldest first. */
export function useProblemTimeline(institutionId: string, problemId: string) {
  return useInfiniteQuery({
    queryKey: queryKeys.problemTimeline(institutionId, problemId),
    queryFn: ({ pageParam }) =>
      api.get<Page<ActivityEntry>>(`${base(institutionId)}/${problemId}/timeline`, {
        query: { page: pageParam, size: TIMELINE_PAGE },
      }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.page.number + 1 < last.page.totalPages ? last.page.number + 1 : undefined),
  });
}

/** The incidents a problem is behind, in the order they were linked. */
export function useProblemIncidents(institutionId: string, problemId: string) {
  return useQuery({
    queryKey: queryKeys.problemIncidents(institutionId, problemId),
    queryFn: () => api.get<LinkedIncident[]>(`${base(institutionId)}/${problemId}/incidents`),
  });
}

/** The cases a problem is behind, in the order they were linked. */
export function useProblemCases(institutionId: string, problemId: string) {
  return useQuery({
    queryKey: queryKeys.problemCases(institutionId, problemId),
    queryFn: () => api.get<LinkedCase[]>(`${base(institutionId)}/${problemId}/cases`),
  });
}

/** The corrective actions of a problem, open or not. */
export function useProblemActions(institutionId: string, problemId: string) {
  return useQuery({
    queryKey: queryKeys.problemActions(institutionId, problemId),
    queryFn: () => api.get<ProblemAction[]>(`${base(institutionId)}/${problemId}/actions`),
  });
}

/** Where trouble repeats. Worked out by the backend each time it is asked for. */
export function useProblemCandidates(institutionId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.problemCandidates(institutionId),
    queryFn: () => api.get<ProblemCandidates>(`${base(institutionId)}/candidates`),
    enabled,
  });
}

/** Every corrective action still to be done, across all problems: those due soonest first. */
export function useOpenActions(institutionId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.openActions(institutionId),
    queryFn: () => api.get<OpenAction[]>(`${base(institutionId)}/open-actions`),
    enabled,
  });
}

/** How many problems one incident or one case is asked about at most. */
const BEHIND_SIZE = 20;

/** The problems behind one incident or one case, for those who may see problems. */
export function useProblemsBehind(institutionId: string, kind: "incident" | "case", id: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.problemsBehind(institutionId, kind, id),
    queryFn: async () =>
      (
        await api.get<Page<Problem>>(base(institutionId), {
          query: { [kind === "incident" ? "incidentId" : "caseId"]: id, page: 0, size: BEHIND_SIZE, sort: "createdAt,asc" },
        })
      ).content,
    enabled,
  });
}

/**
 * After anything changed on a problem: put the answer on screen at once, then fetch again
 * whatever was listed or counted from it. That covers its timeline, links and actions, the
 * lists across problems, and the story of the asset it is about.
 */
function problemChanged(queryClient: QueryClient, institutionId: string, saved?: Problem) {
  if (saved) {
    queryClient.setQueryData(queryKeys.problem(institutionId, saved.id), saved);
  }
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: queryKeys.problems(institutionId) }),
    queryClient.invalidateQueries({ queryKey: queryKeys.records(institutionId, "assets") }),
  ]);
}

function useChange<V>(institutionId: string, change: (input: V) => Promise<Problem>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: change,
    onSuccess: (saved) => problemChanged(queryClient, institutionId, saved),
    // Also after a refusal: "someone else changed this" is followed by showing their change.
    onError: () => problemChanged(queryClient, institutionId),
  });
}

export function useRecordProblem(institutionId: string) {
  return useChange(institutionId, (details: ProblemDetails & { incidentIds?: string[]; caseIds?: string[] }) =>
    api.post<Problem>(base(institutionId), details),
  );
}

export function useCorrectProblem(institutionId: string) {
  return useChange(institutionId, ({ id, ...details }: ProblemDetails & { id: string; version: number }) =>
    api.put<Problem>(`${base(institutionId)}/${id}`, details),
  );
}

export interface ProblemMoveRequest {
  status: ProblemStatus;
  /** Why it goes back. */
  note?: string;
  rootCause?: string;
  resolution?: string;
}

export function useMoveProblem(institutionId: string, problemId: string) {
  return useChange(institutionId, (move: ProblemMoveRequest) =>
    api.post<Problem>(`${base(institutionId)}/${problemId}/status`, move),
  );
}

/** Makes someone responsible. A problem is never given to nobody. */
export function useAssignProblem(institutionId: string, problemId: string) {
  return useChange(institutionId, (membershipId: string) =>
    api.put<Problem>(`${base(institutionId)}/${problemId}/assignee`, { membershipId }),
  );
}

export function useWithdrawProblem(institutionId: string, problemId: string) {
  return useChange(institutionId, (reason: string) =>
    api.post<Problem>(`${base(institutionId)}/${problemId}/withdraw`, { reason }),
  );
}

/** A note on how the work is going. It does not change the problem itself. */
export function useAddProblemUpdate(institutionId: string, problemId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (text: string) => api.post<ActivityEntry>(`${base(institutionId)}/${problemId}/updates`, { text }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queryKeys.problemTimeline(institutionId, problemId) }),
  });
}

/** Says that the problem is behind an incident or a case, or takes that back. */
export function useLinkToProblem(institutionId: string, problemId: string) {
  return useChange(institutionId, ({ kind, id }: { kind: "incidents" | "cases"; id: string }) =>
    api.put<Problem>(`${base(institutionId)}/${problemId}/${kind}/${id}`),
  );
}

export function useUnlinkFromProblem(institutionId: string, problemId: string) {
  return useChange(institutionId, ({ kind, id }: { kind: "incidents" | "cases"; id: string }) =>
    api.delete<Problem>(`${base(institutionId)}/${problemId}/${kind}/${id}`),
  );
}

// --- corrective actions ---------------------------------------------------------------------

export interface ActionDetails {
  description: string;
  /** The membership of whoever is to do it. */
  assignedTo: string;
  dueOn: string;
}

/**
 * Anything done to an action changes what its problem counts, its timeline and the list of
 * actions across problems; the answer is the action, not the problem, so all are fetched again.
 */
function useActionChange<V>(institutionId: string, change: (input: V) => Promise<ProblemAction>) {
  const queryClient = useQueryClient();
  const refresh = () => queryClient.invalidateQueries({ queryKey: queryKeys.problems(institutionId) });
  return useMutation({ mutationFn: change, onSuccess: refresh, onError: refresh });
}

export function useAskAction(institutionId: string, problemId: string) {
  return useActionChange(institutionId, (details: ActionDetails) =>
    api.post<ProblemAction>(`${base(institutionId)}/${problemId}/actions`, details),
  );
}

export function useChangeAction(institutionId: string, problemId: string) {
  return useActionChange(institutionId, ({ id, ...details }: ActionDetails & { id: string; version: number }) =>
    api.put<ProblemAction>(`${base(institutionId)}/${problemId}/actions/${id}`, details),
  );
}

/** Says the action was done, with what came of it if there is anything to say. */
export function useCompleteAction(institutionId: string, problemId: string) {
  return useActionChange(institutionId, ({ id, note }: { id: string; note: string | null }) =>
    api.post<ProblemAction>(`${base(institutionId)}/${problemId}/actions/${id}/complete`, note ? { note } : {}),
  );
}

/** Gives the action up, with the reason. */
export function useDropAction(institutionId: string, problemId: string) {
  return useActionChange(institutionId, ({ id, reason }: { id: string; reason: string }) =>
    api.post<ProblemAction>(`${base(institutionId)}/${problemId}/actions/${id}/drop`, { reason }),
  );
}
