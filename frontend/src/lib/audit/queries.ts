"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { api } from "@/lib/api/client";
import type { AuditEntry, Member, Page, PlatformAuditEntry } from "@/lib/api/types";
import {
  AUDIT_PAGE_SIZE,
  auditQuery,
  platformAuditQuery,
  type AuditFilters,
  type PlatformAuditFilters,
} from "@/lib/audit/rules";
import { queryKeys } from "@/lib/query-keys";

const base = (institutionId: string) => `/institutions/${institutionId}/audit-log`;

/** A page of an institution's audit log, the newest line first. */
export function useAuditLog(institutionId: string, filters: AuditFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.auditLog(institutionId, filters),
    queryFn: () =>
      api.get<Page<AuditEntry>>(base(institutionId), {
        query: { ...auditQuery(filters), page: filters.page - 1, size: AUDIT_PAGE_SIZE },
      }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** The same search as a file for a spreadsheet. The backend writes down that it was taken. */
export function downloadAuditLog(institutionId: string, filters: AuditFilters) {
  return api.download(`${base(institutionId)}.csv`, { query: auditQuery(filters) });
}

/** The most people the "who" filter offers. A bigger institution reaches the rest from a line. */
export const ACTOR_CHOICES_LIMIT = 100;

/**
 * The people whose doings can be asked for, by name. The backend cannot sort by name or
 * search by it, so one page is fetched and put in order here.
 */
export function useAuditActors(institutionId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.auditActors(institutionId),
    queryFn: async () => {
      const members = await api.get<Page<Member>>(`/institutions/${institutionId}/members`, {
        query: { page: 0, size: ACTOR_CHOICES_LIMIT, sort: "createdAt,asc" },
      });
      return [...members.content].sort((a, b) => a.displayName.localeCompare(b.displayName));
    },
    staleTime: 60_000,
    enabled,
  });
}

/** A page of the platform's audit log: sign-ins, and what was done to institutions. */
export function usePlatformAuditLog(filters: PlatformAuditFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.platformAuditLog(filters),
    queryFn: () =>
      api.get<Page<PlatformAuditEntry>>("/platform/audit-log", {
        query: { ...platformAuditQuery(filters), page: filters.page - 1, size: AUDIT_PAGE_SIZE },
      }),
    placeholderData: keepPreviousData,
    enabled,
  });
}
