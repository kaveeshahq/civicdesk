"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api } from "@/lib/api/client";
import type { Department, Location, LocationType, Page } from "@/lib/api/types";
import { queryKeys } from "@/lib/query-keys";

/**
 * Departments and locations work the same way in the backend, so one set of functions
 * serves both. `kind` says which of the two is meant.
 */
export type UnitKind = "departments" | "locations";
export type Unit<K extends UnitKind> = K extends "locations" ? Location : Department;

const base = (institutionId: string, kind: UnitKind) => `/institutions/${institutionId}/${kind}`;

export const PAGE_SIZE = 20;

export interface UnitFilters {
  q: string;
  /** true: only those in use; false: only those no longer in use; null: all. */
  active: boolean | null;
  /** Starts at 1, as people count. */
  page: number;
}

export function useUnitList<K extends UnitKind>(institutionId: string, kind: K, filters: UnitFilters) {
  return useQuery({
    queryKey: queryKeys.unitList(institutionId, kind, filters),
    queryFn: () =>
      api.get<Page<Unit<K>>>(base(institutionId, kind), {
        query: { q: filters.q, active: filters.active, page: filters.page - 1, size: PAGE_SIZE, sort: "name,asc" },
      }),
    placeholderData: keepPreviousData,
  });
}

/** The most the backend gives in one page. An institution with more must narrow by typing. */
export const CHOICES_LIMIT = 100;

/** Those still in use, by name: what a person can be placed in. */
export function useUnitChoices<K extends UnitKind>(institutionId: string, kind: K, enabled = true) {
  return useQuery({
    queryKey: queryKeys.unitChoices(institutionId, kind),
    queryFn: () =>
      api.get<Page<Unit<K>>>(base(institutionId, kind), {
        query: { active: true, page: 0, size: CHOICES_LIMIT, sort: "name,asc" },
      }),
    staleTime: 60_000,
    enabled,
  });
}

/** One department or location as it is right now, for when a form has to start over. */
export function fetchUnit<K extends UnitKind>(institutionId: string, kind: K, id: string) {
  return api.get<Unit<K>>(`${base(institutionId, kind)}/${id}`);
}

export interface DepartmentDetails {
  code: string;
  name: string;
  nameSi: string;
  nameTa: string;
}

export interface LocationDetails extends DepartmentDetails {
  type: LocationType;
  address: string;
  district: string;
  contactPhone: string;
}

export type UnitDetails<K extends UnitKind> = K extends "locations" ? LocationDetails : DepartmentDetails;

export function useCreateUnit<K extends UnitKind>(institutionId: string, kind: K) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (details: UnitDetails<K>) => api.post<Unit<K>>(base(institutionId, kind), details),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: queryKeys.units(institutionId, kind) }),
  });
}

export function useUpdateUnit<K extends UnitKind>(institutionId: string, kind: K) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, ...details }: UnitDetails<K> & { id: string; version: number }) =>
      api.put<Unit<K>>(`${base(institutionId, kind)}/${id}`, details),
    // Also after a refusal: "someone else changed this" is followed by showing their change.
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.units(institutionId, kind) }),
        // People are shown with the names of their department and location.
        queryClient.invalidateQueries({ queryKey: queryKeys.members(institutionId) }),
      ]),
  });
}

export function useSetUnitActive<K extends UnitKind>(institutionId: string, kind: K) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, active }: { id: string; active: boolean }) =>
      api.post<Unit<K>>(`${base(institutionId, kind)}/${id}/${active ? "reactivate" : "deactivate"}`),
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.units(institutionId, kind) }),
        // People are shown with their department and location, and whether those are in use.
        queryClient.invalidateQueries({ queryKey: queryKeys.members(institutionId) }),
      ]),
  });
}
