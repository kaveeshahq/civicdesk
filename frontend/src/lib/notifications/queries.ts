"use client";

import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { personIsActive } from "@/lib/activity";
import { api } from "@/lib/api/client";
import type { Notification, Page } from "@/lib/api/types";
import { queryKeys } from "@/lib/query-keys";

const base = (institutionId: string) => `/institutions/${institutionId}/notifications`;

/** How often the bell asks whether there is anything new. */
export const UNREAD_POLL_MS = 60_000;

/**
 * How many notifications wait to be read. Asked again every minute, but only while the
 * person is actually using the app: see `lib/activity.ts` for why.
 */
export function useUnreadCount(institutionId: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.unreadCount(institutionId),
    queryFn: async () => (await api.get<{ unread: number }>(`${base(institutionId)}/unread-count`)).unread,
    enabled,
    staleTime: UNREAD_POLL_MS / 2,
    refetchInterval: () => (personIsActive() ? UNREAD_POLL_MS : false),
    refetchIntervalInBackground: false,
  });
}

export type NotificationFilter = "all" | "unread";

/** The inbox, newest first, a page at a time. */
export function useNotifications(institutionId: string, filter: NotificationFilter, size = 20, enabled = true) {
  return useInfiniteQuery({
    queryKey: queryKeys.notificationList(institutionId, filter, size),
    queryFn: ({ pageParam }) =>
      api.get<Page<Notification>>(base(institutionId), {
        query: { page: pageParam, size, read: filter === "unread" ? false : undefined },
      }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.page.number + 1 < last.page.totalPages ? last.page.number + 1 : undefined),
    enabled,
  });
}

export function useMarkRead(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (notificationId: string) => api.post<Notification>(`${base(institutionId)}/${notificationId}/read`),
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.notifications(institutionId) }),
  });
}

export function useMarkAllRead(institutionId: string) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => api.post<{ marked: number }>(`${base(institutionId)}/read-all`),
    onSuccess: () => queryClient.setQueryData(queryKeys.unreadCount(institutionId), 0),
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.notifications(institutionId) }),
  });
}
