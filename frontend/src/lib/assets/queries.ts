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
  Asset,
  AssetCategory,
  AssetCondition,
  AssetStatus,
  AssetStoryEntry,
  AssetWork,
  HeldAsset,
  Member,
  Page,
  WarrantyState,
} from "@/lib/api/types";
import type { AssetChange, AssetDetails, Disposing, Giving, WorkDone } from "@/lib/assets/asset-schema";
import { assetSortParam, assetViewQuery, type AssetSort, type AssetView } from "@/lib/assets/rules";
import { queryKeys } from "@/lib/query-keys";

const base = (institutionId: string) => `/institutions/${institutionId}/assets`;

export const PAGE_SIZE = 20;

export interface AssetFilters {
  view: AssetView;
  q: string;
  /** Only looked at in the view that shows everything. */
  status: AssetStatus | null;
  category: AssetCategory | null;
  condition: AssetCondition | null;
  locationId: string | null;
  departmentId: string | null;
  warranty: WarrantyState | null;
  sort: AssetSort;
  /** Starts at 1, as people count. */
  page: number;
}

export function useAssetList(institutionId: string, filters: AssetFilters, enabled = true) {
  return useQuery({
    queryKey: queryKeys.recordList(institutionId, "assets", filters),
    queryFn: () =>
      api.get<Page<Asset>>(base(institutionId), {
        query: {
          status: filters.view === "all" ? filters.status : undefined,
          ...assetViewQuery(filters.view),
          q: filters.q,
          category: filters.category,
          condition: filters.condition,
          locationId: filters.locationId,
          departmentId: filters.departmentId,
          warranty: filters.warranty,
          page: filters.page - 1,
          size: PAGE_SIZE,
          sort: assetSortParam(filters.sort),
        },
      }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export function useAsset(institutionId: string, assetId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.record(institutionId, "assets", assetId),
    queryFn: () => api.get<Asset>(`${base(institutionId)}/${assetId}`),
    enabled,
  });
}

/** One asset as it is right now, for when a form has to start over. */
export function fetchAsset(institutionId: string, assetId: string) {
  return api.get<Asset>(`${base(institutionId)}/${assetId}`);
}

/** The equipment the person holds now. Open to every member; says nothing about what a piece cost. */
export function useHeldEquipment(institutionId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.myEquipment(institutionId),
    queryFn: () => api.get<HeldAsset[]>(`${base(institutionId)}/mine`),
    staleTime: 60_000,
    enabled,
  });
}

/** The equipment given out to the person's own department, most recently given first. */
export function useDepartmentEquipment(institutionId: string, page: number, enabled = true) {
  return useQuery({
    queryKey: queryKeys.departmentEquipment(institutionId, page),
    queryFn: () =>
      api.get<Page<HeldAsset>>(`${base(institutionId)}/department`, { query: { page: page - 1, size: PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** The most the backend gives in one page. A longer list is read a page at a time. */
export const WORK_PAGE = 20;

/** The work written down for an asset, the latest first. Withdrawn records are included and marked. */
export function useAssetWork(institutionId: string, assetId: string) {
  return useInfiniteQuery({
    queryKey: queryKeys.assetWork(institutionId, assetId),
    queryFn: ({ pageParam }) =>
      api.get<Page<AssetWork>>(`${base(institutionId)}/${assetId}/maintenance`, {
        query: { page: pageParam, size: WORK_PAGE },
      }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.page.number + 1 < last.page.totalPages ? last.page.number + 1 : undefined),
  });
}

/** Everything that was done with an asset, the latest first: holders, work, and the records that name it. */
export function useAssetStory(institutionId: string, assetId: string) {
  return useQuery({
    queryKey: queryKeys.assetStory(institutionId, assetId),
    queryFn: () => api.get<AssetStoryEntry[]>(`${base(institutionId)}/${assetId}/service-history`),
  });
}

/** The most people offered in one list. A bigger institution narrows by department first. */
export const HOLDER_CHOICES_LIMIT = 100;

/** The active members an asset can be given to, by name; those of one department if one is named. */
export function useHolderChoices(institutionId: string, departmentId: string | null, enabled = true) {
  return useQuery({
    queryKey: queryKeys.holderChoices(institutionId, departmentId),
    queryFn: async () => {
      const found = await api.get<Page<Member>>(`/institutions/${institutionId}/members`, {
        query: { status: "ACTIVE", departmentId, page: 0, size: HOLDER_CHOICES_LIMIT, sort: "createdAt,asc" },
      });
      return {
        members: [...found.content].sort((a, b) => a.displayName.localeCompare(b.displayName)),
        /** There are more than were fetched: the list is not everyone. */
        more: found.page.totalElements > found.content.length,
      };
    },
    staleTime: 60_000,
    enabled,
  });
}

/**
 * After anything changed in the register: put the answer on screen at once, then fetch again
 * whatever was listed or counted from it. That covers the asset's history, work and story,
 * the equipment people hold, and the numbers on the home page.
 */
function assetChanged(queryClient: QueryClient, institutionId: string, saved?: Asset) {
  if (saved) {
    queryClient.setQueryData(queryKeys.record(institutionId, "assets", saved.id), saved);
  }
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: queryKeys.records(institutionId, "assets") }),
    queryClient.invalidateQueries({ queryKey: queryKeys.overview(institutionId) }),
  ]);
}

function useChange<V>(institutionId: string, change: (input: V) => Promise<Asset>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: change,
    onSuccess: (saved) => assetChanged(queryClient, institutionId, saved),
    // Also after a refusal: "someone else changed this" is followed by showing their change.
    onError: () => assetChanged(queryClient, institutionId),
  });
}

export function useRegisterAsset(institutionId: string) {
  return useChange(institutionId, (asset: AssetDetails & { locationId: string; condition: AssetCondition }) =>
    api.post<Asset>(base(institutionId), asset),
  );
}

export function useCorrectAsset(institutionId: string) {
  return useChange(institutionId, ({ id, ...details }: AssetDetails & { id: string; version: number }) =>
    api.put<Asset>(`${base(institutionId)}/${id}`, details),
  );
}

export function useWithdrawAsset(institutionId: string, assetId: string) {
  return useChange(institutionId, (reason: string) =>
    api.post<Asset>(`${base(institutionId)}/${assetId}/withdraw`, { reason }),
  );
}

/** Gives the asset to a person, a department or both. Whoever held it before no longer does. */
export function useGiveAsset(institutionId: string, assetId: string) {
  return useChange(institutionId, (giving: Giving) =>
    api.put<Asset>(`${base(institutionId)}/${assetId}/assignment`, giving),
  );
}

export function useTakeBackAsset(institutionId: string, assetId: string) {
  return useChange(institutionId, (back: { endedOn: string; note: string | null }) =>
    api.post<Asset>(`${base(institutionId)}/${assetId}/unassign`, back),
  );
}

/** Where it is kept, what it is used for, or the state it is in: each has its own address. */
export function useChangeAsset(institutionId: string, assetId: string) {
  return useChange(institutionId, ({ kind, ...change }: AssetChange) =>
    api.put<Asset>(`${base(institutionId)}/${assetId}/${kind}`, change),
  );
}

export function useDisposeAsset(institutionId: string, assetId: string) {
  return useChange(institutionId, (disposal: Disposing) =>
    api.post<Asset>(`${base(institutionId)}/${assetId}/dispose`, disposal),
  );
}

/** Work is not part of the asset's entry, so the answer is the record, not the asset. */
export function useRecordWork(institutionId: string, assetId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (work: WorkDone) => api.post<AssetWork>(`${base(institutionId)}/${assetId}/maintenance`, work),
    onSettled: () => assetChanged(queryClient, institutionId),
  });
}

export function useWithdrawWork(institutionId: string, assetId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ recordId, reason }: { recordId: string; reason: string }) =>
      api.post<AssetWork>(`${base(institutionId)}/${assetId}/maintenance/${recordId}/withdraw`, { reason }),
    onSettled: () => assetChanged(queryClient, institutionId),
  });
}
