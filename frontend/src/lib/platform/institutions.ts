"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api } from "@/lib/api/client";
import type {
  Institution,
  InstitutionStatus,
  InstitutionStatusChange,
  InstitutionType,
  IssuedInvitation,
  Page,
} from "@/lib/api/types";
import { queryKeys } from "@/lib/query-keys";

const BASE = "/platform/institutions";

export const PAGE_SIZE = 20;

export interface InstitutionFilters {
  q: string;
  status: InstitutionStatus | null;
  /** Starts at 1, as people count. */
  page: number;
}

export function useInstitutionList(filters: InstitutionFilters) {
  return useQuery({
    queryKey: queryKeys.platformInstitutionList(filters),
    queryFn: () =>
      api.get<Page<Institution>>(BASE, {
        query: { q: filters.q, status: filters.status, page: filters.page - 1, size: PAGE_SIZE, sort: "name,asc" },
      }),
    // The list stays on screen while the next page or a new search is fetched.
    placeholderData: keepPreviousData,
  });
}

export function useInstitution(institutionId: string) {
  return useQuery({
    queryKey: queryKeys.platformInstitution(institutionId),
    queryFn: () => api.get<Institution>(`${BASE}/${institutionId}`),
  });
}

export function useInstitutionHistory(institutionId: string) {
  return useQuery({
    queryKey: queryKeys.platformInstitutionHistory(institutionId),
    queryFn: () => api.get<InstitutionStatusChange[]>(`${BASE}/${institutionId}/status-history`),
  });
}

/** What the create and edit forms send. Empty optional fields are stored as absent. */
export interface InstitutionDetails {
  code: string;
  name: string;
  nameSi: string;
  nameTa: string;
  type: InstitutionType;
  contactEmail: string;
  contactPhone: string;
  address: string;
}

export function useCreateInstitution() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (details: InstitutionDetails) => api.post<Institution>(BASE, details),
    onSuccess: (created) => {
      queryClient.setQueryData(queryKeys.platformInstitution(created.id), created);
      return queryClient.invalidateQueries({ queryKey: queryKeys.platformInstitutions });
    },
  });
}

export function useUpdateInstitution(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (details: InstitutionDetails & { version: number }) =>
      api.put<Institution>(`${BASE}/${institutionId}`, details),
    onSuccess: (updated) => remember(queryClient, updated),
  });
}

export type InstitutionStatusAction = "activate" | "suspend" | "reinstate" | "deactivate";

/** Switching on, suspending, reinstating and closing. Suspending and closing need a reason. */
export function useChangeInstitutionStatus(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ action, reason }: { action: InstitutionStatusAction; reason?: string }) =>
      api.post<Institution>(`${BASE}/${institutionId}/${action}`, reason === undefined ? undefined : { reason }),
    onSuccess: (updated) => remember(queryClient, updated),
    // If it was refused because someone else changed the status first, show what is true now.
    onError: () => queryClient.invalidateQueries({ queryKey: queryKeys.platformInstitution(institutionId) }),
  });
}

export function useInviteAdministrator(institutionId: string) {
  return useMutation({
    mutationFn: (person: { email: string; displayName: string }) =>
      api.post<IssuedInvitation>(`${BASE}/${institutionId}/administrators`, person),
  });
}

function remember(queryClient: ReturnType<typeof useQueryClient>, institution: Institution) {
  queryClient.setQueryData(queryKeys.platformInstitution(institution.id), institution);
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: queryKeys.platformInstitutionHistory(institution.id) }),
    queryClient.invalidateQueries({ queryKey: ["platform", "institutions", "list"] }),
  ]);
}

/** What can be done to an institution in each status. The backend allows exactly these. */
export function institutionActions(status: InstitutionStatus): InstitutionStatusAction[] {
  switch (status) {
    case "PENDING":
      return ["activate", "deactivate"];
    case "ACTIVE":
      return ["suspend", "deactivate"];
    case "SUSPENDED":
      return ["reinstate", "deactivate"];
    default:
      return [];
  }
}

/** People can be invited while an institution is being set up or in use, not after. */
export function canInviteAdministrator(status: InstitutionStatus): boolean {
  return status === "PENDING" || status === "ACTIVE";
}

/** A closed institution is kept as a record and cannot be edited any more. */
export function canEditInstitution(status: InstitutionStatus): boolean {
  return status !== "DEACTIVATED";
}
