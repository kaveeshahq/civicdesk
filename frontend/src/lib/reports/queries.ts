"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";

import { api } from "@/lib/api/client";
import { queryKeys } from "@/lib/query-keys";
import type { ReportName } from "@/lib/reports/rules";

/** What a report is narrowed to. What a report does not take is simply left out. */
export interface ReportQuery {
  from?: string;
  to?: string;
  departmentId?: string | null;
  locationId?: string | null;
}

const base = (institutionId: string) => `/institutions/${institutionId}/reports`;

/**
 * One report, counted by the backend at the moment it is asked for. While the period or a
 * filter changes, the numbers already on screen stay until the new ones are there.
 */
export function useReport<T>(institutionId: string, report: ReportName, query: ReportQuery, enabled = true) {
  return useQuery({
    queryKey: queryKeys.report(institutionId, report, query),
    queryFn: () => api.get<T>(`${base(institutionId)}/${report}`, { query: { ...query } }),
    placeholderData: keepPreviousData,
    // Counted live: a minute old is fresh enough to switch between tabs without waiting.
    staleTime: 60_000,
    enabled,
  });
}

/** The same report as a file for a spreadsheet, with the same narrowing and the same numbers. */
export function downloadReport(institutionId: string, report: ReportName, query: ReportQuery) {
  return api.download(`${base(institutionId)}/${report}.csv`, { query: { ...query } });
}
