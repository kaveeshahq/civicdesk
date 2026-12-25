"use client";

import type { ReactNode } from "react";
import { cn } from "cn";

import { ErrorState } from "@/components/states/error-state";
import { Skeleton } from "@/components/ui/skeleton";
import { useT } from "@/lib/messages";

/**
 * The box a list sits in. It takes care of the three moments a list is not a list: while it
 * loads (placeholders in the shape of rows), when it could not be loaded (why, and a way to
 * try again), and when there is nothing in it (said by the caller, who knows why).
 */
export function ListFrame({
  label,
  pending,
  error,
  loadFailedTitle,
  onRetry,
  retrying,
  updating,
  empty,
  children,
}: {
  /** Names the list for screen readers. */
  label: string;
  pending: boolean;
  /** Set only when there is nothing to show because loading failed. */
  error: unknown;
  loadFailedTitle: string;
  onRetry: () => void;
  retrying: boolean;
  /** An older result is on screen while a newer one is fetched. */
  updating: boolean;
  /** What to show in place of the rows when there are none; null when there are rows. */
  empty: ReactNode | null;
  children: ReactNode;
}) {
  const t = useT();
  return (
    <section aria-label={label} aria-busy={pending || updating} className="overflow-hidden rounded-xl border bg-card">
      {pending ? (
        <div role="status" aria-label={t.app.loading} className="divide-y">
          {Array.from({ length: 5 }, (_, index) => (
            <div key={index} className="flex items-center gap-3 px-4 py-3.5">
              <Skeleton className="size-9 shrink-0 rounded-lg" />
              <div className="flex-1 space-y-2">
                <Skeleton className="h-4 w-2/5" />
                <Skeleton className="h-3 w-1/4" />
              </div>
              <Skeleton className="hidden h-5 w-20 rounded-full sm:block" />
            </div>
          ))}
        </div>
      ) : error ? (
        <ErrorState className="border-0" title={loadFailedTitle} error={error} onRetry={onRetry} retrying={retrying} />
      ) : (
        (empty ?? (
          <div className={cn("transition-opacity", updating && "opacity-60")}>
            {updating && <p className="sr-only" role="status">{t.common.updating}</p>}
            {children}
          </div>
        ))
      )}
    </section>
  );
}
