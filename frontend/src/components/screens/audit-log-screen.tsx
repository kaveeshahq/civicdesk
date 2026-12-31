"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import { Download, ScrollText, SearchX } from "lucide-react";
import { toast } from "sonner";

import { PeriodFields } from "@/components/audit/period-fields";
import { FilterSelect } from "@/components/lists/filter-select";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { Notice } from "@/components/notice";
import { PageHeader } from "@/components/page-header";
import { EmptyState } from "@/components/states/empty-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { StatusBadge } from "@/components/status-badge";
import { Button } from "@/components/ui/button";
import { Spinner } from "@/components/ui/spinner";
import { describeError } from "@/lib/api/error-messages";
import type { AuditEntry } from "@/lib/api/types";
import { downloadAuditLog, useAuditActors, useAuditLog } from "@/lib/audit/queries";
import { AUDIT_AREAS, daysOutOfOrder, narrowedBy, subjectHref, type AuditFilters } from "@/lib/audit/rules";
import { saveBlob } from "@/lib/files/save";
import { formatDateTime, withFriendlyAmounts, withFriendlyDays } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { readChoice, readDay, readId, readPage, readText, withListParams } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { queryKeys } from "@/lib/query-keys";
import { routes } from "@/lib/routes";
import { useListParams } from "@/lib/use-list-params";

const linkClass =
  "rounded-sm font-medium text-primary underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50";

/**
 * Who did what in the institution, and when: for its administrator, who answers for it.
 * The log is read and downloaded here, never changed; there is no request that could.
 */
export function AuditLogScreen() {
  const t = useT();
  const text = t.audit;
  const pathname = usePathname();
  const queryClient = useQueryClient();
  const { institutionId, institution, can } = useWorkspace();
  const allowed = can("institution.audit.view");
  const [downloading, setDownloading] = useState(false);

  const { params, set } = useListParams();
  const filters: AuditFilters = {
    from: readDay(params.get("from")),
    to: readDay(params.get("to")),
    actor: readId(params.get("actor")),
    area: readChoice(params.get("area"), AUDIT_AREAS),
    subjectId: readId(params.get("subject")),
    page: readPage(params.get("page")),
  };
  // How the record is quoted, carried along in the address so the page can say whose lines these are.
  const subjectReference = readText(params.get("ref"));
  const wrong = daysOutOfOrder(filters.from, filters.to);
  const log = useAuditLog(institutionId, filters, allowed && !wrong);
  const actors = useAuditActors(institutionId, allowed);

  const rows = log.data?.content ?? [];
  const narrowed = narrowedBy(filters);

  const totalPages = log.data?.page.totalPages;
  useEffect(() => {
    if (!log.isPlaceholderData && totalPages !== undefined && totalPages > 0 && filters.page > totalPages) {
      set({ page: totalPages }, { replace: true });
    }
  }, [log.isPlaceholderData, totalPages, filters.page, set]);

  if (!allowed) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }

  async function download() {
    setDownloading(true);
    try {
      const file = await downloadAuditLog(institutionId, filters);
      saveBlob(file.blob, file.fileName ?? "civicdesk-audit-log.csv");
      toast.success(file.fileName ? fill(text.downloaded, { file: file.fileName }) : text.downloadedPlain);
      // Taking the log is itself written down: show that line.
      void queryClient.invalidateQueries({ queryKey: queryKeys.auditLog(institutionId) });
    } catch (error) {
      toast.error(text.downloadFailed, { description: describeError(error, t), duration: 12_000 });
    } finally {
      setDownloading(false);
    }
  }

  const people = (actors.data ?? []).map((member) => ({ value: member.id, label: member.displayName }));
  // Someone who left, or one of more people than the list holds: still named, from their own lines.
  if (filters.actor && actors.data && !people.some((person) => person.value === filters.actor)) {
    const named = rows.find((row) => row.actor?.membershipId === filters.actor)?.actor?.displayName;
    people.unshift({ value: filters.actor, label: named ?? text.otherActor });
  }
  const clear = { from: null, to: null, actor: null, area: null, subject: null, ref: null };

  return (
    <>
      <PageHeader
        title={text.title}
        description={fill(text.subtitle, { institution: institution?.name ?? "" })}
        actions={
          <Button variant="outline" disabled={wrong || downloading} onClick={download}>
            {downloading ? <Spinner aria-hidden="true" /> : <Download aria-hidden="true" />}
            {downloading ? text.downloading : text.download}
          </Button>
        }
      />

      <p className="mb-4 text-sm leading-relaxed text-muted-foreground">{text.readOnly}</p>

      <div role="group" aria-label={text.filters} className="mb-4 flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-end">
        <PeriodFields
          from={filters.from}
          to={filters.to}
          onChange={(days) => set(days)}
          words={{ from: text.from, to: text.to, wrong: text.periodWrong }}
          wrong={wrong}
        />
        <FilterSelect
          label={text.actorFilter}
          value={filters.actor}
          onChange={(value) => set({ actor: value })}
          anyLabel={text.anyActor}
          options={people}
        />
        <FilterSelect
          label={text.areaFilter}
          value={filters.area}
          onChange={(value) => set({ area: value })}
          anyLabel={text.anyArea}
          options={AUDIT_AREAS.map((area) => ({ value: area, label: text.area[area] }))}
        />
        {narrowed > 0 && (
          <Button variant="ghost" className="h-10" onClick={() => set(clear)}>
            {t.common.clearFilters}
          </Button>
        )}
      </div>

      {filters.subjectId && (
        <Notice
          className="mb-4"
          title={subjectReference ? fill(text.subjectTitle, { reference: subjectReference }) : text.subjectTitlePlain}
        >
          <span>{text.subjectBody} </span>
          <Link href={withListParams(pathname, params.toString(), { subject: null, ref: null })} className={linkClass}>
            {text.showAll}
          </Link>
        </Notice>
      )}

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
              rows.length > 0 ? null : narrowed > 0 ? (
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
                <AuditLine
                  key={entry.id}
                  entry={entry}
                  institutionId={institutionId}
                  // On the page of one record's lines, the way to them is not offered again.
                  everythingHref={
                    entry.subject?.id && entry.subject.id !== filters.subjectId
                      ? withListParams(pathname, "", { subject: entry.subject.id, ref: entry.subject.reference })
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

/** One line of the log: when, who, where, what happened in a sentence, and the record it was done to. */
function AuditLine({
  entry,
  institutionId,
  everythingHref,
}: {
  entry: AuditEntry;
  institutionId: string;
  everythingHref: string | null;
}) {
  const t = useT();
  const text = t.audit;
  const href = subjectHref(institutionId, entry);
  const reference = entry.subject?.reference;
  return (
    <li
      data-testid="audit-line"
      data-area={entry.area}
      data-action={entry.action}
      className="grid gap-x-4 gap-y-1 px-4 py-3 sm:grid-cols-[11rem_minmax(0,1fr)] sm:px-5"
    >
      <p className="text-xs text-muted-foreground sm:pt-0.5">
        <time dateTime={entry.occurredAt}>{formatDateTime(entry.occurredAt)}</time>
      </p>
      <div className="min-w-0 space-y-1">
        <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-sm">
          <span className="font-medium" data-testid="audit-who">
            {entry.actor?.displayName ?? text.platformActor}
          </span>
          <StatusBadge>{text.area[entry.area] ?? entry.areaLabel}</StatusBadge>
        </p>
        <p className="text-sm leading-relaxed break-words" data-testid="audit-what">
          {withFriendlyAmounts(withFriendlyDays(entry.summary))}
        </p>
        {(reference || everythingHref) && (
          <p className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm">
            {reference &&
              (href ? (
                <Link href={href} className={linkClass}>
                  {reference}
                </Link>
              ) : (
                // A report has no page of its own, and its name is in the sentence already.
                entry.area !== "REPORT" && <span className="break-all text-muted-foreground">{reference}</span>
              ))}
            {everythingHref && (
              <Link
                href={everythingHref}
                // Thirty links that all say the same would tell a listener nothing: each names its record.
                aria-label={reference ? `${text.everything}: ${reference}` : undefined}
                className="rounded-sm text-muted-foreground underline underline-offset-4 outline-none hover:text-foreground focus-visible:ring-3 focus-visible:ring-ring/50"
              >
                {text.everything}
              </Link>
            )}
          </p>
        )}
      </div>
    </li>
  );
}
