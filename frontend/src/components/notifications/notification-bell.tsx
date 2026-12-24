"use client";

import { useLayoutEffect, useState } from "react";
import Link from "next/link";
import { Bell, BellOff, CheckCheck } from "lucide-react";

import { NotificationRow, NotificationRowSkeleton } from "@/components/notifications/notification-row";
import { EmptyState } from "@/components/states/empty-state";
import { Button } from "@/components/ui/button";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { describeError } from "@/lib/api/error-messages";
import type { Notification } from "@/lib/api/types";
import { badgeCount } from "@/lib/format";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useMarkAllRead, useMarkRead, useNotifications, useUnreadCount } from "@/lib/notifications/queries";
import { routes } from "@/lib/routes";

const PREVIEW_SIZE = 6;

/**
 * The bell in the top bar. Its number says how much is unread; it is checked every minute.
 * Opening it shows the latest few, without leaving the page.
 */
export function NotificationBell({ institutionId }: { institutionId: string }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const unread = useUnreadCount(institutionId).data ?? 0;
  const list = useNotifications(institutionId, "all", PREVIEW_SIZE, open);
  const markRead = useMarkRead(institutionId);
  const markAllRead = useMarkAllRead(institutionId);
  const count = badgeCount(unread);
  const latest = list.data?.pages[0]?.content ?? [];

  // Next.js keeps a page alive when you leave it. A popup left open would still be open
  // on coming back, so it is closed on the way out.
  useLayoutEffect(() => () => setOpen(false), []);

  function follow(notification: Notification) {
    setOpen(false);
    if (!notification.read) {
      markRead.mutate(notification.id);
    }
  }

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger asChild>
        <Button
          variant="ghost"
          size="icon"
          className="relative"
          data-testid="notification-bell"
          aria-label={count ? fill(t.notifications.bellUnread, { count: unread }) : t.notifications.bell}
        >
          <Bell aria-hidden="true" />
          {count && (
            <span
              aria-hidden="true"
              data-testid="unread-count"
              className="absolute -top-0.5 -right-0.5 flex h-[1.15rem] min-w-[1.15rem] items-center justify-center rounded-full bg-destructive px-1 text-[0.65rem] leading-none font-semibold text-white ring-2 ring-background"
            >
              {count}
            </span>
          )}
        </Button>
      </PopoverTrigger>
      <PopoverContent align="end" collisionPadding={12} className="w-[min(24rem,calc(100vw-1.5rem))] gap-0 overflow-hidden p-0">
        <div className="flex items-center justify-between gap-2 border-b px-3 py-2">
          <h2 className="text-sm font-semibold">{t.notifications.title}</h2>
          <Button
            variant="ghost"
            size="sm"
            disabled={unread === 0 || markAllRead.isPending}
            onClick={() => markAllRead.mutate()}
          >
            <CheckCheck aria-hidden="true" />
            {t.notifications.markAllRead}
          </Button>
        </div>

        <div className="max-h-[min(26rem,60svh)] overflow-y-auto">
          {list.isPending ? (
            <div role="status" aria-label={t.app.loading}>
              <NotificationRowSkeleton compact />
              <NotificationRowSkeleton compact />
              <NotificationRowSkeleton compact />
            </div>
          ) : list.isError ? (
            <div className="space-y-3 p-4 text-center text-sm" role="alert">
              <p className="text-muted-foreground">{describeError(list.error, t)}</p>
              <Button variant="outline" size="sm" onClick={() => void list.refetch()}>
                {t.common.tryAgain}
              </Button>
            </div>
          ) : latest.length === 0 ? (
            <EmptyState icon={BellOff} title={t.notifications.emptyTitle} className="py-8">
              {t.notifications.emptyBody}
            </EmptyState>
          ) : (
            <ul className="divide-y">
              {latest.map((notification) => (
                <li key={notification.id}>
                  <NotificationRow institutionId={institutionId} notification={notification} onOpen={follow} compact />
                </li>
              ))}
            </ul>
          )}
        </div>

        <div className="border-t p-1.5">
          <Button asChild variant="ghost" size="sm" className="w-full">
            <Link href={routes.notifications(institutionId)} onClick={() => setOpen(false)}>
              {t.notifications.seeAll}
            </Link>
          </Button>
        </div>
      </PopoverContent>
    </Popover>
  );
}
