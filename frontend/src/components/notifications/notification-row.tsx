"use client";

import Link from "next/link";
import {
  AlarmClock,
  ArrowLeftRight,
  Boxes,
  ClipboardList,
  HeartPulse,
  SearchCheck,
  ShoppingCart,
  type LucideIcon,
} from "lucide-react";
import { cn } from "cn";

import type { Notification, NotificationSubjectType } from "@/lib/api/types";
import { formatDateTime, timeAgo } from "@/lib/format";
import { useT } from "@/lib/messages";
import { notificationHref } from "@/lib/notifications/links";
import { useNow } from "@/lib/use-now";

const icons: Record<NotificationSubjectType, LucideIcon> = {
  CASE: ClipboardList,
  TRANSFER: ArrowLeftRight,
  INCIDENT: HeartPulse,
  PROBLEM: SearchCheck,
  PROCUREMENT_REQUEST: ShoppingCart,
  ASSET: Boxes,
};

/**
 * One notification: what happened, about which record, and when. The whole row is a link
 * to that record.
 */
export function NotificationRow({
  institutionId,
  notification,
  onOpen,
  compact = false,
}: {
  institutionId: string;
  notification: Notification;
  /** Called when the person follows the link. */
  onOpen?: (notification: Notification) => void;
  compact?: boolean;
}) {
  const t = useT();
  const now = useNow();
  const { subject, reminder, read } = notification;
  const Icon = reminder ? AlarmClock : (icons[subject.type] ?? ClipboardList);

  return (
    <Link
      href={notificationHref(institutionId, subject)}
      onClick={() => onOpen?.(notification)}
      data-unread={!read || undefined}
      className={cn(
        "group flex gap-3 outline-none hover:bg-muted/70 focus-visible:bg-muted/70 focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:ring-inset",
        compact ? "px-3 py-2.5" : "px-4 py-3.5",
      )}
    >
      <span
        aria-hidden="true"
        className={cn(
          "mt-0.5 flex size-8 shrink-0 items-center justify-center rounded-full",
          reminder
            ? "bg-amber-100 text-amber-800 dark:bg-amber-950/60 dark:text-amber-200"
            : "bg-primary/10 text-primary",
        )}
      >
        <Icon className="size-4" />
      </span>
      <span className="min-w-0 flex-1 space-y-1">
        <span className={cn("block text-sm leading-snug text-pretty", !read && "font-medium")}>
          {notification.message}
        </span>
        <span className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-xs text-muted-foreground">
          {reminder && <span className="font-medium text-amber-800 dark:text-amber-200">{t.notifications.reminder}</span>}
          {reminder && <span aria-hidden="true">·</span>}
          <span>
            {t.notifications.subject[subject.type] ?? subject.type} {subject.reference}
          </span>
          {now > 0 && (
            <>
              <span aria-hidden="true">·</span>
              <time dateTime={notification.occurredAt} title={formatDateTime(notification.occurredAt)}>
                {timeAgo(notification.occurredAt, new Date(now), t.time.justNow)}
              </time>
            </>
          )}
        </span>
      </span>
      {!read && (
        <span className="mt-2 flex shrink-0 items-start">
          <span aria-hidden="true" className="size-2 rounded-full bg-primary" />
          <span className="sr-only">{t.notifications.unreadMark}</span>
        </span>
      )}
    </Link>
  );
}

/** Grey bars in the shape of a notification, shown while the real ones load. */
export function NotificationRowSkeleton({ compact = false }: { compact?: boolean }) {
  return (
    <div className={cn("flex gap-3", compact ? "px-3 py-2.5" : "px-4 py-3.5")} aria-hidden="true">
      <span className="size-8 shrink-0 animate-pulse rounded-full bg-muted" />
      <span className="flex-1 space-y-2 py-1">
        <span className="block h-3.5 w-11/12 animate-pulse rounded bg-muted" />
        <span className="block h-3 w-1/3 animate-pulse rounded bg-muted" />
      </span>
    </div>
  );
}
