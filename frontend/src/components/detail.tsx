"use client";

import { useId, type ReactNode } from "react";
import Link from "next/link";
import { ArrowLeft } from "lucide-react";
import { cn } from "cn";

import { Skeleton } from "@/components/ui/skeleton";
import { useT } from "@/lib/messages";

/** The pieces the page of one record is made of: a case, a letter, a transfer. */

/** The way back to the list the record came from, above its title. */
export function BackLink({ href, children }: { href: string; children: ReactNode }) {
  return (
    <Link
      href={href}
      className="mb-4 inline-flex items-center gap-1.5 rounded-md text-sm font-medium text-muted-foreground outline-none hover:text-foreground focus-visible:ring-3 focus-visible:ring-ring/50"
    >
      <ArrowLeft aria-hidden="true" className="size-4" />
      {children}
    </Link>
  );
}

/** Grey bars in the shape of a record's page, shown while the real one loads. */
export function DetailSkeleton() {
  const t = useT();
  return (
    <div role="status" aria-label={t.app.loading} className="space-y-4">
      <Skeleton className="h-4 w-1/4" />
      <Skeleton className="h-8 w-2/3" />
      <Skeleton className="mt-6 h-16 w-full rounded-xl" />
      <Skeleton className="h-56 w-full rounded-xl" />
    </div>
  );
}

/** A titled box. `actions` sit at the right of the title: what can be done to what is in it. */
export function DetailCard({
  title,
  count,
  accent = false,
  actions,
  flush = false,
  testId,
  children,
}: {
  title: string;
  /** A number after the title, such as how many files there are. */
  count?: number;
  accent?: boolean;
  actions?: ReactNode;
  /** The content brings its own padding, such as a list of rows. */
  flush?: boolean;
  testId?: string;
  children: ReactNode;
}) {
  const id = useId();
  return (
    <section
      aria-labelledby={id}
      data-testid={testId}
      className={cn("overflow-hidden rounded-xl border bg-card", accent && "border-emerald-300 dark:border-emerald-900")}
    >
      <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 border-b px-4 py-3 sm:px-5">
        <h2 id={id} className="flex items-center gap-2 text-base font-semibold">
          {title}
          {count !== undefined && count > 0 && (
            <span className="rounded-full border border-primary/25 bg-primary/10 px-2 py-0.5 text-xs font-medium text-primary tabular-nums">
              {count}
            </span>
          )}
        </h2>
        {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
      </div>
      <div className={flush ? undefined : "p-4 sm:p-5"}>{children}</div>
    </section>
  );
}

/** One fact about a record: what it is called, and what it is. Goes inside a `<dl>`. */
export function Fact({
  label,
  wide = false,
  children,
}: {
  label: string;
  /** In a list of two columns, this one takes the whole width. */
  wide?: boolean;
  children: ReactNode;
}) {
  return (
    // A list of facts may hold only such pairs, each in at most one box: no further wrapping.
    <div className={cn("space-y-0.5", wide && "sm:col-span-2")}>
      <dt className="text-xs font-medium text-muted-foreground">{label}</dt>
      <dd className="text-sm break-words">{children}</dd>
    </div>
  );
}
