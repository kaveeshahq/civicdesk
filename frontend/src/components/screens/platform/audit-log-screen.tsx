"use client";

import { useEffect } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { ScrollText, SearchX } from "lucide-react";

import { PeriodFields } from "@/components/audit/period-fields";
import { FilterSelect } from "@/components/lists/filter-select";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { SearchBox } from "@/components/lists/search-box";
import { PageHeader } from "@/components/page-header";
import { EmptyState } from "@/components/states/empty-state";
import { StatusBadge } from "@/components/status-badge";
import { Button } from "@/components/ui/button";
import type { PlatformAuditEntry } from "@/lib/api/types";
import { usePlatformAuditLog } from "@/lib/audit/queries";
import {
  daysOutOfOrder,
  PLATFORM_ACTIONS,
  platformActionTone,
  platformSentence,
  platformSubjectHref,
  type PlatformAuditFilters,
} from "@/lib/audit/rules";
import { formatDateTime } from "@/lib/format";
import { readChoice, readDay, readPage, readText, withListParams } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useListParams } from "@/lib/use-list-params";

const linkClass =
  "rounded-sm font-medium text-primary underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50";

/**
 * What belongs to no institution: who signed in and out, who was turned away at the door,
 * and what was done to institutions. Nothing done inside an institution is here.
 */
export function PlatformAuditLogScreen() {
  const t = useT();
  const text = t.platformAudit;
  const pathname = usePathname();
  const { params, set } = useListParams();
  const filters: PlatformAuditFilters = {
    from: readDay(params.get("from")),
    to: readDay(params.get("to")),
    action: readChoice(params.get("action"), PLATFORM_ACTIONS),
    reference: readText(params.get("ref"), 320),
    page: readPage(params.get("page")),
  };
  const wrong = daysOutOfOrder(filters.from, filters.to);
  const log = usePlatformAuditLog(filters, !wrong);

  const rows = log.data?.content ?? [];
  const narrowed = Boolean(filters.from || filters.to || filters.action || filters.reference);

  const totalPages = log.data?.page.totalPages;
  useEffect(() => {
    if (!log.isPlaceholderData && totalPages !== undefined && totalPages > 0 && filters.page > totalPages) {
      set({ page: totalPages }, { replace: true });
    }
  }, [log.isPlaceholderData, totalPages, filters.page, set]);

  const clear = { from: null, to: null, action: null, ref: null };

  return (
    <>
      <PageHeader title={text.title} description={text.subtitle} />
      <p className="mb-4 max-w-3xl text-sm leading-relaxed text-muted-foreground">{text.readOnly}</p>

      <div role="group" aria-label={text.filters} className="mb-4 flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-end">
        <SearchBox
          value={filters.reference}
          onChange={(ref) => set({ ref }, { replace: true })}
          label={text.search}
          placeholder={text.searchPlaceholder}
        />
        <PeriodFields
          from={filters.from}
          to={filters.to}
          onChange={(days) => set(days)}
          words={{ from: text.from, to: text.to, wrong: text.periodWrong }}
          wrong={wrong}
        />
        <FilterSelect
          label={text.actionFilter}
          value={filters.action}
          onChange={(value) => set({ action: value })}
          anyLabel={text.anyAction}
          options={PLATFORM_ACTIONS.map((action) => ({ value: action, label: text.action[action] }))}
        />
        {narrowed && (
          <Button variant="ghost" className="h-10" onClick={() => set(clear)}>
            {t.common.clearFilters}
          </Button>
        )}
      </div>

      {!wrong && (
        <>
          <ListFrame
            label={text.title}
            pending={log.isPending}
            error={log.isError && !log.data ? log.error : null}
            loadFailedTitle={text.loadFailed}
            onRetry={() => void log.refetch()}
            retrying={log.isFetching}
            updating={log.isPlaceholderData}
            empty={
              rows.length > 0 ? null : narrowed ? (
                <EmptyState
                  icon={SearchX}
                  title={text.noMatchTitle}
                  action={
                    <Button variant="outline" onClick={() => set(clear)}>
                      {t.common.clearFilters}
                    </Button>
                  }
                >
                  {text.noMatchBody}
                </EmptyState>
              ) : (
                <EmptyState icon={ScrollText} title={text.emptyTitle}>
                  {text.emptyBody}
                </EmptyState>
              )
            }
          >
            <ol className="divide-y">
              {rows.map((entry) => (
                <PlatformLine
                  key={entry.id}
                  entry={entry}
                  everythingHref={
                    entry.subject?.reference && entry.subject.reference !== filters.reference
                      ? withListParams(pathname, "", { ref: entry.subject.reference })
                      : null
                  }
                />
              ))}
            </ol>
          </ListFrame>
          {log.data && <Pager page={log.data.page} shown={rows.length} onPage={(page) => set({ page })} />}
        </>
      )}
    </>
  );
}

/** One line: when, who, what kind of thing, the sentence, and the account or institution it is about. */
function PlatformLine({ entry, everythingHref }: { entry: PlatformAuditEntry; everythingHref: string | null }) {
  const t = useT();
  const text = t.platformAudit;
  const label = text.action[entry.action] ?? entry.action;
  const href = platformSubjectHref(entry);
  const reference = entry.subject?.reference;
  // "Signed in" under a badge that says "Signed in" says nothing; a reason or a change does.
  const sentence = platformSentence(entry, label);
  return (
    <li
      data-testid="audit-line"
      data-action={entry.action}
      className="grid gap-x-4 gap-y-1 px-4 py-3 sm:grid-cols-[11rem_minmax(0,1fr)] sm:px-5"
    >
      <p className="text-xs text-muted-foreground sm:pt-0.5">
        <time dateTime={entry.occurredAt}>{formatDateTime(entry.occurredAt)}</time>
      </p>
      <div className="min-w-0 space-y-1">
        <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm">
          <StatusBadge tone={platformActionTone(entry.action)}>{label}</StatusBadge>
          {entry.actor ? (
            <>
              <span className="font-medium">{entry.actor.displayName}</span>
              <span className="break-all text-muted-foreground">{entry.actor.email}</span>
            </>
          ) : (
            <span className="text-muted-foreground">{text.nobody}</span>
          )}
        </p>
        {sentence && (
          <p className="text-sm leading-relaxed break-words" data-testid="audit-what">
            {sentence}
          </p>
        )}
        <p className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm">
          {reference ? (
            href ? (
              <Link href={href} className={linkClass}>
                {reference}
              </Link>
            ) : (
              // The account is named once: not again when it is the person who acted.
              reference !== entry.actor?.email && <span className="break-all text-muted-foreground">{reference}</span>
            )
          ) : (
            entry.action === "SIGN_IN_FAILED" && <span className="text-muted-foreground">{text.unknownAddress}</span>
          )}
          {entry.ipAddress && <span className="text-muted-foreground">{fill(text.fromAddress, { ip: entry.ipAddress })}</span>}
          {everythingHref && (
            <Link
              href={everythingHref}
              // Each of these links names what it is about, for somebody who hears the page.
              aria-label={`${text.everything}: ${reference}`}
              className="rounded-sm text-muted-foreground underline underline-offset-4 outline-none hover:text-foreground focus-visible:ring-3 focus-visible:ring-ring/50"
            >
              {text.everything}
            </Link>
          )}
        </p>
      </div>
    </li>
  );
}
