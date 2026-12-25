"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api } from "@/lib/api/client";
import type { InstitutionRole, IssuedInvitation, Member, MembershipStatus, Page } from "@/lib/api/types";
import { queryKeys } from "@/lib/query-keys";

const base = (institutionId: string) => `/institutions/${institutionId}/members`;

export const PAGE_SIZE = 20;

export interface MemberFilters {
  status: MembershipStatus | null;
  role: InstitutionRole | null;
  departmentId: string | null;
  locationId: string | null;
  /** Starts at 1, as people count. */
  page: number;
}

export function useMemberList(institutionId: string, filters: MemberFilters) {
  return useQuery({
    queryKey: queryKeys.memberList(institutionId, filters),
    queryFn: () =>
      api.get<Page<Member>>(base(institutionId), {
        query: {
          status: filters.status,
          role: filters.role,
          departmentId: filters.departmentId,
          locationId: filters.locationId,
          page: filters.page - 1,
          size: PAGE_SIZE,
          sort: "createdAt,asc",
        },
      }),
    placeholderData: keepPreviousData,
  });
}

export interface MemberAccess {
  roles: InstitutionRole[];
  departmentId: string | null;
  locationId: string | null;
}

export interface NewMember extends MemberAccess {
  email: string;
  displayName: string;
}

/**
 * Invites a person, or invites them again. The answer carries the link's token, which the
 * backend gives only this once.
 */
export function useInviteMember(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (person: NewMember) => api.post<IssuedInvitation>(`${base(institutionId)}/invitations`, person),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queryKeys.members(institutionId) }),
  });
}

/** Sets exactly these roles and this placement. Whatever is left out is cleared. */
export function useUpdateMember(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ memberId, ...access }: MemberAccess & { memberId: string }) =>
      api.put<Member>(`${base(institutionId)}/${memberId}`, access),
    onSettled: (_data, _error, { memberId }) => refresh(queryClient, institutionId, memberId),
  });
}

export type MemberStatusAction = "suspend" | "reinstate" | "remove";

export function useChangeMemberStatus(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ memberId, action }: { memberId: string; action: MemberStatusAction }) =>
      api.post<Member>(`${base(institutionId)}/${memberId}/${action}`),
    onSettled: (_data, _error, { memberId }) => refresh(queryClient, institutionId, memberId),
  });
}

function refresh(queryClient: ReturnType<typeof useQueryClient>, institutionId: string, memberId: string) {
  return queryClient.invalidateQueries({ queryKey: queryKeys.members(institutionId) }).then(() => memberId);
}
