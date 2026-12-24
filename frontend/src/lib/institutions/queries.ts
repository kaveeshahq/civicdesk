"use client";

import { useQuery } from "@tanstack/react-query";

import { api } from "@/lib/api/client";
import type { Membership, MyInstitution } from "@/lib/api/types";
import { queryKeys } from "@/lib/query-keys";

/** The institutions the signed-in person is an active member of. */
export function useMyInstitutions(enabled = true) {
  return useQuery({
    queryKey: queryKeys.myInstitutions,
    queryFn: () => api.get<MyInstitution[]>("/me/institutions"),
    staleTime: 60_000,
    enabled,
  });
}

/** The person's roles and permissions in one institution. */
export function useMembership(institutionId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.membership(institutionId),
    queryFn: () => api.get<Membership>(`/institutions/${institutionId}/membership`),
    staleTime: 60_000,
    enabled,
  });
}
