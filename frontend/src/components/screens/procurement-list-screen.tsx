"use client";

import { useEffect, useId, useState } from "react";
import { useRouter } from "next/navigation";
import { Plus, SearchX, ShoppingCart, SlidersHorizontal } from "lucide-react";
import { toast } from "sonner";

import { FilterSelect } from "@/components/lists/filter-select";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { SearchBox } from "@/components/lists/search-box";
import { ViewPills } from "@/components/lists/view-pills";
import { PageHeader } from "@/components/page-header";
import { ProcurementRow } from "@/components/procurement/procurement-row";
import { RequestFormSheet } from "@/components/procurement/request-form-sheet";
import { EmptyState } from "@/components/states/empty-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { Button } from "@/components/ui/button";
import { useWorkspace } from "@/lib/institutions/workspace";
import { readChoice, readId, readPage, readText } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useProcurementList, type ProcurementFilters } from "@/lib/procurement/queries";
import {
  PROCUREMENT_KINDS,
  PROCUREMENT_STATUSES,
  seesProcurement,
  viewsFor,
  viewTakesStage,
} from "@/lib/procurement/rules";
import { routes } from "@/lib/routes";
import { useUnitChoices } from "@/lib/structure/queries";
import { useListParams } from "@/lib/use-list-params";
import { usePanel } from "@/lib/use-panel";

/**
 * The procurement requests this person may see: their own, those of their department for a
 * manager, and all of them for those who look after procurement. It opens on what is still
 * open, and a row says when it is this person's turn to decide.
 */
export function ProcurementListScreen() {
  const t = useT();
  const text = t.procurement;
  const id = useId();
  const router = useRouter();
  const { institutionId, institution, can } = useWorkspace();
  const allowed = seesProcurement(can);
  const canRequest = can("institution.procurement.request");
  // Only those who see every request have more than one department to choose from.
  const seesAll = can("institution.procurement.manage");

  const { params, set } = useListParams();
  const views = viewsFor(canRequest);
  const view = readChoice(params.get("view"), views) ?? "open";
  const filters: ProcurementFilters = {
    view,
    q: readText(params.get("q")),
    kind: readChoice(params.get("kind"), PROCUREMENT_KINDS),
    departmentId: seesAll ? readId(params.get("department")) : null,
    status: viewTakesStage(view) ? readChoice(params.get("status"), PROCUREMENT_STATUSES) : null,
    page: readPage(params.get("page")),
  };
  const list = useProcurementList(institutionId, filters, allowed);
  const form = usePanel<null>();

  const narrowed = [filters.kind, filters.departmentId, filters.status].filter(Boolean).length;
  // Open from the start when the address already narrows the list, so nothing narrows it unseen.
  const [showFilters, setShowFilters] = useState(narrowed > 0);
  const departments = useUnitChoices(institutionId, "departments", allowed && seesAll && showFilters);

  const rows = list.data?.content ?? [];
  const filtered = Boolean(filters.q) || narrowed > 0;

  const totalPages = list.data?.page.totalPages;
  useEffect(() => {
    if (!list.isPlaceholderData && totalPages !== undefined && totalPages > 0 && filters.page > totalPages) {
      set({ page: totalPages }, { replace: true });
    }
  }, [list.isPlaceholderData, totalPages, filters.page, set]);

  if (!allowed) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }

  const clear = { q: null, kind: null, department: null, status: null };
  const writeButton = canRequest ? (
    <Button onClick={() => form.show(null)}>
      <Plus aria-hidden="true" />
      {text.write}
    </Button>
  ) : undefined;
  const empty = text.empty[view] ?? text.empty.all;

  return (
    <>
      <PageHeader
        title={text.title}
        description={fill(text.subtitle, { institution: institution?.name ?? "" })}
        actions={writeButton}
      />

      <ViewPills
        label={text.views}
        views={views}
        current={view}
        labels={text.view}
        // Most views fix the stage themselves, so a chosen stage would narrow them unseen.
        onChoose={(option) => set({ view: option === "open" ? null : option, status: null })}
      />

      <div className="mb-4 flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <SearchBox
          value={filters.q}
          onChange={(q) => set({ q }, { replace: true })}
          label={text.search}
          placeholder={text.searchPlaceholder}
        />
        <Button
          variant="outline"
          className="h-10 justify-center"
          aria-expanded={showFilters}
          aria-controls={`${id}-filters`}
          onClick={() => setShowFilters(!showFilters)}
        >
          <SlidersHorizontal aria-hidden="true" />
          {text.moreFilters}
          {narrowed > 0 && (
            <span className="rounded-full bg-primary px-1.5 py-0.5 text-xs leading-none text-primary-foreground">
              {fill(text.filtersOn, { count: narrowed })}
            </span>
          )}
        </Button>
      </div>

      <div id={`${id}-filters`} hidden={!showFilters} className="mb-4 space-y-2">
        <div role="group" aria-label={text.filters} className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
          <FilterSelect
            label={text.kindFilter}
            value={filters.kind}
            onChange={(value) => set({ kind: value })}
            anyLabel={text.anyKind}
            options={PROCUREMENT_KINDS.map((kind) => ({ value: kind, label: t.procurementKinds[kind] }))}
          />
          {seesAll && (
            <FilterSelect
              label={text.departmentFilter}
              value={filters.departmentId}
              onChange={(value) => set({ department: value })}
              anyLabel={text.anyDepartment}
              options={(departments.data?.content ?? []).map((choice) => ({ value: choice.id, label: choice.name }))}
            />
          )}
          {viewTakesStage(view) && (
            <FilterSelect
              label={text.statusFilter}
              value={filters.status}
              onChange={(value) => set({ status: value })}
              anyLabel={text.anyStatus}
              options={PROCUREMENT_STATUSES.map((status) => ({ value: status, label: t.procurementStatus[status] }))}
            />
          )}
        </div>
        {narrowed > 0 && (
          <div className="flex justify-end">
            <Button variant="ghost" size="sm" className="h-8" onClick={() => set({ ...clear, q: filters.q })}>
              {t.common.clearFilters}
            </Button>
          </div>
        )}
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
                <Button variant="outline" onClick={() => set(clear)}>
                  {t.common.clearFilters}
                </Button>
              }
            >
              {text.noMatchBody}
            </EmptyState>
          ) : (
            <EmptyState
              icon={ShoppingCart}
              title={empty.title}
              action={view === "open" || view === "mine" || view === "all" ? writeButton : undefined}
            >
              {empty.body}
            </EmptyState>
          )
        }
      >
        <ul className="divide-y">
          {rows.map((item) => (
            <li key={item.id}>
              <ProcurementRow institutionId={institutionId} item={item} />
            </li>
          ))}
        </ul>
      </ListFrame>

      {list.data && <Pager page={list.data.page} shown={rows.length} onPage={(page) => set({ page })} />}

      {canRequest && (
        <RequestFormSheet
          key={form.seq}
          open={form.open}
          onClose={form.hide}
          existing={null}
          onSaved={(saved) => {
            form.hide();
            toast.success(fill(text.form.drafted, { number: saved.requestNumber }));
            router.push(routes.procurementRequest(institutionId, saved.id));
          }}
        />
      )}
    </>
  );
}
