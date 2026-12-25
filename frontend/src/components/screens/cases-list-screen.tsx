"use client";

import { useEffect, useId, useState } from "react";
import { useRouter } from "next/navigation";
import { ClipboardList, Plus, SearchX, SlidersHorizontal } from "lucide-react";
import { toast } from "sonner";
import { cn } from "cn";

import { CaseFormSheet } from "@/components/cases/case-form-sheet";
import { CaseRow } from "@/components/cases/case-row";
import { FilterSelect } from "@/components/lists/filter-select";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { SearchBox } from "@/components/lists/search-box";
import { PageHeader } from "@/components/page-header";
import { EmptyState } from "@/components/states/empty-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { Button } from "@/components/ui/button";
import { useCaseList, type CaseFilters } from "@/lib/cases/queries";
import {
  CASE_CATEGORIES,
  CASE_PRIORITIES,
  CASE_SORTS,
  CASE_STATUSES,
  CASE_TYPES,
  CASE_VIEWS,
  caseReader,
  viewsFor,
} from "@/lib/cases/rules";
import { useWorkspace } from "@/lib/institutions/workspace";
import { readChoice, readId, readPage, readText } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useUnitChoices } from "@/lib/structure/queries";
import { useListParams } from "@/lib/use-list-params";
import { usePanel } from "@/lib/use-panel";

/**
 * The cases a person may see. It opens on what is still open, because that is what people
 * come for; the finished ones are one click away under "All".
 */
export function CasesListScreen() {
  const { institutionId, can } = useWorkspace();
  if (!can("institution.case.report")) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }
  return <Cases />;
}

function Cases() {
  const t = useT();
  const text = t.cases;
  const id = useId();
  const router = useRouter();
  const { institutionId, institution, membership, can } = useWorkspace();
  const reader = caseReader(membership.membershipId, can);
  const views = viewsFor(reader);

  const { params, set } = useListParams();
  const asked = readChoice(params.get("view"), CASE_VIEWS);
  // A view that is not this person's to use, from a link somebody shared, is simply "open".
  const view = asked && views.includes(asked) ? asked : "open";
  const filters: CaseFilters = {
    view,
    q: readText(params.get("q")),
    type: readChoice(params.get("type"), CASE_TYPES),
    category: readChoice(params.get("category"), CASE_CATEGORIES),
    priority: readChoice(params.get("priority"), CASE_PRIORITIES),
    status: view === "all" ? readChoice(params.get("status"), CASE_STATUSES) : null,
    departmentId: reader.seesOthers ? readId(params.get("department")) : null,
    locationId: reader.seesOthers ? readId(params.get("location")) : null,
    sort: readChoice(params.get("sort"), CASE_SORTS) ?? "newest",
    page: readPage(params.get("page")),
  };
  const list = useCaseList(institutionId, membership.membershipId, filters);
  const form = usePanel<null>();

  const narrowed = [
    filters.type,
    filters.category,
    filters.priority,
    filters.status,
    filters.departmentId,
    filters.locationId,
  ].filter(Boolean).length;
  // Open from the start when the address already narrows the list, so nothing narrows it unseen.
  const [showFilters, setShowFilters] = useState(narrowed > 0);
  const departments = useUnitChoices(institutionId, "departments", reader.seesOthers && showFilters);
  const locations = useUnitChoices(institutionId, "locations", reader.seesOthers && showFilters);

  const rows = list.data?.content ?? [];
  const filtered = Boolean(filters.q) || narrowed > 0;

  const totalPages = list.data?.page.totalPages;
  useEffect(() => {
    if (!list.isPlaceholderData && totalPages !== undefined && totalPages > 0 && filters.page > totalPages) {
      set({ page: totalPages }, { replace: true });
    }
  }, [list.isPlaceholderData, totalPages, filters.page, set]);

  const clear = { q: null, type: null, category: null, priority: null, status: null, department: null, location: null };
  const reportButton = (
    <Button onClick={() => form.show(null)}>
      <Plus aria-hidden="true" />
      {text.report}
    </Button>
  );
  const emptyKey = view === "open" && !reader.seesOthers ? "openOwn" : view;
  const empty = text.empty[emptyKey] ?? text.empty.all;

  return (
    <>
      <PageHeader
        title={reader.seesOthers ? text.title : text.titleOwn}
        description={fill(reader.seesOthers ? text.subtitle : text.subtitleOwn, { institution: institution?.name ?? "" })}
        actions={reportButton}
      />

      <div role="group" aria-label={text.views} className="mb-4 flex flex-wrap gap-1.5">
        {views.map((option) => (
          <button
            key={option}
            type="button"
            aria-pressed={option === view}
            // Leaving "All" also leaves its stage filter behind: the other views choose the stage themselves.
            onClick={() => set({ view: option === "open" ? null : option, status: null })}
            className={cn(
              "h-9 rounded-full border px-3.5 text-sm font-medium whitespace-nowrap outline-none focus-visible:ring-3 focus-visible:ring-ring/50",
              option === view
                ? "border-primary bg-primary text-primary-foreground"
                : "bg-card text-foreground/80 hover:border-primary/40 hover:text-foreground",
            )}
          >
            {text.view[option]}
          </button>
        ))}
      </div>

      <div className="mb-4 flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <SearchBox
          value={filters.q}
          onChange={(q) => set({ q }, { replace: true })}
          label={text.search}
          placeholder={text.searchPlaceholder}
        />
        <FilterSelect
          label={text.sort}
          value={filters.sort === "newest" ? null : filters.sort}
          onChange={(value) => set({ sort: value })}
          anyLabel={text.sorts.newest}
          options={CASE_SORTS.filter((sort) => sort !== "newest").map((sort) => ({ value: sort, label: text.sorts[sort] }))}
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
            label={text.typeFilter}
            value={filters.type}
            onChange={(value) => set({ type: value })}
            anyLabel={text.anyType}
            options={CASE_TYPES.map((type) => ({ value: type, label: t.caseTypes[type] }))}
          />
          <FilterSelect
            label={text.categoryFilter}
            value={filters.category}
            onChange={(value) => set({ category: value })}
            anyLabel={text.anyCategory}
            options={CASE_CATEGORIES.map((category) => ({ value: category, label: t.caseCategories[category] }))}
          />
          <FilterSelect
            label={text.priorityFilter}
            value={filters.priority}
            onChange={(value) => set({ priority: value })}
            anyLabel={text.anyPriority}
            options={CASE_PRIORITIES.map((priority) => ({ value: priority, label: t.casePriorities[priority] }))}
          />
          {view === "all" && (
            <FilterSelect
              label={text.statusFilter}
              value={filters.status}
              onChange={(value) => set({ status: value })}
              anyLabel={text.anyStatus}
              options={CASE_STATUSES.map((status) => ({ value: status, label: t.caseStatus[status] }))}
            />
          )}
          {reader.seesOthers && (
            <>
              <FilterSelect
                label={text.departmentFilter}
                value={filters.departmentId}
                onChange={(value) => set({ department: value })}
                anyLabel={text.anyDepartment}
                options={(departments.data?.content ?? []).map((unit) => ({ value: unit.id, label: unit.name }))}
              />
              <FilterSelect
                label={text.locationFilter}
                value={filters.locationId}
                onChange={(value) => set({ location: value })}
                anyLabel={text.anyLocation}
                options={(locations.data?.content ?? []).map((unit) => ({ value: unit.id, label: unit.name }))}
              />
            </>
          )}
        </div>
        <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1">
          {view !== "all" && <p className="text-sm text-muted-foreground">{text.statusHint}</p>}
          {narrowed > 0 && (
            <Button variant="ghost" size="sm" className="h-8" onClick={() => set({ ...clear, q: filters.q })}>
              {t.common.clearFilters}
            </Button>
          )}
        </div>
      </div>

      <ListFrame
        label={reader.seesOthers ? text.title : text.titleOwn}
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
            <EmptyState icon={ClipboardList} title={empty.title} action={view === "open" || view === "all" ? reportButton : undefined}>
              {empty.body}
            </EmptyState>
          )
        }
      >
        <ul className="divide-y">
          {rows.map((item) => (
            <li key={item.id}>
              <CaseRow institutionId={institutionId} item={item} showPeople={reader.seesOthers} />
            </li>
          ))}
        </ul>
      </ListFrame>

      {list.data && <Pager page={list.data.page} shown={rows.length} onPage={(page) => set({ page })} />}

      <CaseFormSheet
        key={form.seq}
        open={form.open}
        onClose={form.hide}
        existing={null}
        onSaved={(saved) => {
          form.hide();
          toast.success(fill(text.form.reported, { number: saved.caseNumber }));
          router.push(routes.case(institutionId, saved.id));
        }}
      />
    </>
  );
}
