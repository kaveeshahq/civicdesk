"use client";

import { useEffect } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { ChevronRight, Landmark, Plus, SearchX } from "lucide-react";
import { toast } from "sonner";

import { FilterSelect } from "@/components/lists/filter-select";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { SearchBox } from "@/components/lists/search-box";
import { PageHeader } from "@/components/page-header";
import { InstitutionFormSheet } from "@/components/screens/platform/institution-form-sheet";
import { EmptyState } from "@/components/states/empty-state";
import { institutionStatusTone, StatusBadge } from "@/components/status-badge";
import { Button } from "@/components/ui/button";
import type { Institution, InstitutionStatus } from "@/lib/api/types";
import { readChoice, readPage, readText } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useInstitutionList } from "@/lib/platform/institutions";
import { routes } from "@/lib/routes";
import { useListParams } from "@/lib/use-list-params";
import { usePanel } from "@/lib/use-panel";

const STATUSES: readonly InstitutionStatus[] = ["PENDING", "ACTIVE", "SUSPENDED", "DEACTIVATED"];

/** Every institution on the platform, with the way to create a new one. */
export function InstitutionsListScreen() {
  const t = useT();
  const text = t.platformInstitutions;
  const router = useRouter();
  const { params, set } = useListParams();
  const filters = {
    q: readText(params.get("q")),
    status: readChoice(params.get("status"), STATUSES),
    page: readPage(params.get("page")),
  };
  const list = useInstitutionList(filters);
  const form = usePanel<null>();

  const rows = list.data?.content ?? [];
  const filtered = Boolean(filters.q || filters.status);

  // A page that no longer exists (the list got shorter): go to the last one that does.
  const totalPages = list.data?.page.totalPages;
  useEffect(() => {
    if (!list.isPlaceholderData && totalPages !== undefined && totalPages > 0 && filters.page > totalPages) {
      set({ page: totalPages }, { replace: true });
    }
  }, [list.isPlaceholderData, totalPages, filters.page, set]);

  function created(institution: Institution) {
    form.hide();
    toast.success(fill(text.form.created, { name: institution.name }));
    router.push(routes.platformInstitution(institution.id));
  }

  const createButton = (
    <Button onClick={() => form.show(null)}>
      <Plus aria-hidden="true" />
      {text.create}
    </Button>
  );

  return (
    <>
      <PageHeader title={text.title} description={text.subtitle} actions={createButton} />

      <div className="mb-4 flex flex-col gap-2 sm:flex-row sm:items-center">
        <SearchBox
          value={filters.q}
          onChange={(q) => set({ q }, { replace: true })}
          label={text.search}
          placeholder={text.searchPlaceholder}
        />
        <FilterSelect
          label={text.statusFilter}
          value={filters.status}
          onChange={(status) => set({ status })}
          anyLabel={text.anyStatus}
          options={STATUSES.map((status) => ({ value: status, label: t.institutionStatus[status] }))}
        />
      </div>

      <ListFrame
        label={text.title}
        pending={list.isPending}
        error={list.isError && !list.data ? list.error : null}
        loadFailedTitle={text.loadFailed}
        onRetry={() => void list.refetch()}
        retrying={list.isFetching}
        updating={list.isPlaceholderData}
        empty={
          rows.length > 0 ? null : filtered ? (
            <EmptyState
              icon={SearchX}
              title={text.noMatchTitle}
              action={
                <Button variant="outline" onClick={() => set({ q: null, status: null })}>
                  {t.common.clearFilters}
                </Button>
              }
            >
              {text.noMatchBody}
            </EmptyState>
          ) : (
            <EmptyState icon={Landmark} title={text.emptyTitle} action={createButton}>
              {text.emptyBody}
            </EmptyState>
          )
        }
      >
        <ul className="divide-y">
          {rows.map((institution) => (
            <li key={institution.id}>
              <Link
                href={routes.platformInstitution(institution.id)}
                className="flex items-center gap-3 px-4 py-3.5 outline-none hover:bg-accent/40 focus-visible:bg-accent/40 focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:ring-inset"
              >
                <span
                  aria-hidden="true"
                  className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
                >
                  <Landmark className="size-[1.15rem]" />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm font-semibold">{institution.name}</span>
                  <span className="block truncate text-sm text-muted-foreground">
                    <span className="font-mono text-xs">{institution.code}</span>
                    <span aria-hidden="true"> · </span>
                    {t.institutionTypes[institution.type] ?? institution.type}
                  </span>
                </span>
                <StatusBadge tone={institutionStatusTone(institution.status)}>
                  {t.institutionStatus[institution.status] ?? institution.status}
                </StatusBadge>
                <ChevronRight aria-hidden="true" className="size-4 shrink-0 text-muted-foreground" />
              </Link>
            </li>
          ))}
        </ul>
      </ListFrame>

      {list.data && <Pager page={list.data.page} shown={rows.length} onPage={(page) => set({ page })} />}

      <InstitutionFormSheet
        key={form.seq}
        open={form.open}
        onClose={form.hide}
        institution={null}
        onSaved={created}
      />
    </>
  );
}
