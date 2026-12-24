"use client";

import { useId } from "react";
import Link from "next/link";
import { ArrowRight, BellOff } from "lucide-react";

import { NotificationRow, NotificationRowSkeleton } from "@/components/notifications/notification-row";
import { EmptyState } from "@/components/states/empty-state";
import { StatusBadge } from "@/components/status-badge";
import { Button } from "@/components/ui/button";
import type { Notification } from "@/lib/api/types";
import { useSessionUser } from "@/lib/auth/session-context";
import { firstName, partOfDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { institutionNav, navSections } from "@/lib/navigation";
import { useMarkRead, useNotifications } from "@/lib/notifications/queries";
import { routes } from "@/lib/routes";
import { useNow } from "@/lib/use-now";

/**
 * The first screen inside an institution: a greeting, what is new for this person, and
 * the places their role lets them go.
 */
export function HomeScreen() {
  const t = useT();
  const user = useSessionUser();
  const { institutionId, institution, membership, roles } = useWorkspace();
  const now = useNow();
  const id = useId();
  const unread = useNotifications(institutionId, "unread", 5);
  const markRead = useMarkRead(institutionId);
  const sections = navSections(institutionNav(institutionId, membership.permissions, t));
  const waiting = unread.data?.pages[0]?.content ?? [];

  const greeting = now > 0 ? t.home[partOfDay(new Date(now).getHours())] : t.home.morning;

  function follow(notification: Notification) {
    markRead.mutate(notification.id);
  }

  return (
    <div className="space-y-8">
      <header className="space-y-2">
        <h1 className="text-2xl font-semibold tracking-tight text-balance sm:text-3xl">
          {fill(greeting, { name: firstName(user.displayName) })}
        </h1>
        <p className="text-sm leading-relaxed text-muted-foreground">
          {fill(t.home.subtitle, { institution: institution?.name ?? t.app.name })}
        </p>
        <ul className="flex flex-wrap gap-1.5 pt-1" aria-label={t.userMenu.roles}>
          {roles.map((role) => (
            <li key={role}>
              <StatusBadge tone="info">{t.roles[role] ?? role}</StatusBadge>
            </li>
          ))}
        </ul>
      </header>

      <section aria-labelledby={`${id}-new`} className="overflow-hidden rounded-xl border bg-card">
        <div className="flex items-center justify-between gap-3 border-b px-4 py-3">
          <h2 id={`${id}-new`} className="text-base font-semibold">
            {t.home.newForYou}
          </h2>
          <Button asChild variant="ghost" size="sm">
            <Link href={routes.notifications(institutionId)}>
              {t.home.seeAll}
              <ArrowRight aria-hidden="true" />
            </Link>
          </Button>
        </div>
        {unread.isPending ? (
          <div role="status" aria-label={t.app.loading} className="divide-y">
            <NotificationRowSkeleton />
            <NotificationRowSkeleton />
          </div>
        ) : waiting.length === 0 ? (
          <EmptyState icon={BellOff} title={t.home.nothingNew} className="py-10">
            {t.home.nothingNewBody}
          </EmptyState>
        ) : (
          <ul className="divide-y">
            {waiting.map((notification) => (
              <li key={notification.id}>
                <NotificationRow institutionId={institutionId} notification={notification} onOpen={follow} />
              </li>
            ))}
          </ul>
        )}
      </section>

      {sections.length > 0 && (
        <section aria-labelledby={`${id}-shortcuts`} className="space-y-3">
          <div className="space-y-1">
            <h2 id={`${id}-shortcuts`} className="text-base font-semibold">
              {t.home.shortcuts}
            </h2>
            <p className="text-sm text-muted-foreground">{t.home.shortcutsBody}</p>
          </div>
          <ul className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
            {sections.map((section) => {
              const Icon = section.icon;
              return (
                <li key={section.key}>
                  <Link
                    href={section.href}
                    className="group flex h-full gap-3 rounded-xl border bg-card p-4 transition-colors outline-none hover:border-primary/40 hover:bg-accent/40 focus-visible:ring-3 focus-visible:ring-ring/50"
                  >
                    <span
                      aria-hidden="true"
                      className="flex size-10 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
                    >
                      <Icon className="size-5" />
                    </span>
                    <span className="min-w-0 space-y-1">
                      <span className="block text-sm font-semibold">{section.label}</span>
                      {section.description && (
                        <span className="block text-sm leading-relaxed text-muted-foreground">
                          {section.description}
                        </span>
                      )}
                    </span>
                  </Link>
                </li>
              );
            })}
          </ul>
        </section>
      )}
    </div>
  );
}
