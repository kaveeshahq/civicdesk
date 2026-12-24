"use client";

import { useState } from "react";
import { BellOff, CheckCheck, PartyPopper } from "lucide-react";
import { toast } from "sonner";
import { cn } from "cn";

import { NotificationRow, NotificationRowSkeleton } from "@/components/notifications/notification-row";
import { PageHeader } from "@/components/page-header";
import { EmptyState } from "@/components/states/empty-state";
import { ErrorState } from "@/components/states/error-state";
import { Button } from "@/components/ui/button";
import { Spinner } from "@/components/ui/spinner";
import { describeError } from "@/lib/api/error-messages";
import type { Notification } from "@/lib/api/types";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import {
  useMarkAllRead,
  useMarkRead,
  useNotifications,
  useUnreadCount,
  type NotificationFilter,
} from "@/lib/notifications/queries";

/** The whole inbox: everything, or only what is unread. */
export function NotificationsScreen() {
  const t = useT();
  const { institutionId } = useWorkspace();
  const [filter, setFilter] = useState<NotificationFilter>("all");
  const list = useNotifications(institutionId, filter);
  const unread = useUnreadCount(institutionId).data ?? 0;
  const markRead = useMarkRead(institutionId);
  const markAllRead = useMarkAllRead(institutionId);
  const notifications = list.data?.pages.flatMap((page) => page.content) ?? [];

  function follow(notification: Notification) {
    if (!notification.read) {
      markRead.mutate(notification.id);
    }
  }

  const filters: { value: NotificationFilter; label: string }[] = [
    { value: "all", label: t.notifications.all },
    { value: "unread", label: unread > 0 ? `${t.notifications.unread} (${unread})` : t.notifications.unread },
  ];

  return (
    <>
      <PageHeader
        title={t.notifications.title}
        description={t.notifications.subtitle}
        actions={
          <Button
            variant="outline"
            disabled={unread === 0 || markAllRead.isPending}
            onClick={() =>
              markAllRead.mutate(undefined, {
                onSuccess: () => toast.success(t.notifications.markedAll),
                onError: (error) => toast.error(describeError(error, t)),
              })
            }
          >
            {markAllRead.isPending ? <Spinner aria-hidden="true" /> : <CheckCheck aria-hidden="true" />}
            {t.notifications.markAllRead}
          </Button>
        }
      />

      <div role="group" aria-label={t.notifications.filter} className="mb-4 inline-flex rounded-lg border bg-muted/50 p-1">
        {filters.map((option) => (
          <button
            key={option.value}
            type="button"
            aria-pressed={filter === option.value}
            onClick={() => setFilter(option.value)}
            className={cn(
              "min-h-8 rounded-md px-3 text-sm font-medium outline-none focus-visible:ring-3 focus-visible:ring-ring/50",
              filter === option.value
                ? "bg-card text-foreground shadow-sm"
                : "text-muted-foreground hover:text-foreground",
            )}
          >
            {option.label}
          </button>
        ))}
      </div>

      <section aria-label={t.notifications.title} className="overflow-hidden rounded-xl border bg-card">
        {list.isPending ? (
          <div role="status" aria-label={t.app.loading} className="divide-y">
            {Array.from({ length: 5 }, (_, index) => (
              <NotificationRowSkeleton key={index} />
            ))}
          </div>
        ) : list.isError && notifications.length === 0 ? (
          <ErrorState
            className="border-0"
            title={t.notifications.loadFailed}
            error={list.error}
            onRetry={() => void list.refetch()}
            retrying={list.isFetching}
          />
        ) : notifications.length === 0 ? (
          filter === "unread" ? (
            <EmptyState icon={PartyPopper} title={t.notifications.emptyUnreadTitle}>
              {t.notifications.emptyUnreadBody}
            </EmptyState>
          ) : (
            <EmptyState icon={BellOff} title={t.notifications.emptyTitle}>
              {t.notifications.emptyBody}
            </EmptyState>
          )
        ) : (
          <ul className="divide-y">
            {notifications.map((notification) => (
              <li key={notification.id}>
                <NotificationRow institutionId={institutionId} notification={notification} onOpen={follow} />
              </li>
            ))}
          </ul>
        )}
      </section>

      {list.hasNextPage && (
        <div className="mt-4 flex justify-center">
          <Button variant="outline" onClick={() => void list.fetchNextPage()} disabled={list.isFetchingNextPage}>
            {list.isFetchingNextPage && <Spinner aria-hidden="true" />}
            {list.isFetchingNextPage ? t.common.loadingMore : t.common.showMore}
          </Button>
        </div>
      )}
    </>
  );
}
