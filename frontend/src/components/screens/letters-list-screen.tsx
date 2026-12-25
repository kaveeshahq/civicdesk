"use client";

import { useEffect, useId, useState } from "react";
import { useRouter } from "next/navigation";
import { Mail, Plus, SearchX, SlidersHorizontal } from "lucide-react";
import { toast } from "sonner";

import { LetterFormSheet } from "@/components/letters/letter-form-sheet";
import { LetterRow } from "@/components/letters/letter-row";
import { FilterSelect } from "@/components/lists/filter-select";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { SearchBox } from "@/components/lists/search-box";
import { ViewPills } from "@/components/lists/view-pills";
import { PageHeader } from "@/components/page-header";
import { EmptyState } from "@/components/states/empty-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useLetterList, type LetterFilters } from "@/lib/letters/queries";
import { LETTER_SORTS, LETTER_VIEWS, statusesIn } from "@/lib/letters/rules";
import { readChoice, readDay, readPage, readText } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useListParams } from "@/lib/use-list-params";
import { usePanel } from "@/lib/use-panel";

/** The correspondence register: every letter that was entered, newest entry first. */
export function LettersListScreen() {
  const { institutionId, can } = useWorkspace();
  if (!can("institution.correspondence.view")) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }
  return <Letters />;
}

function Letters() {
  const t = useT();
  const text = t.letters;
  const id = useId();
  const router = useRouter();
  const { institutionId, institution, can } = useWorkspace();
  const canManage = can("institution.correspondence.manage");

  const { params, set } = useListParams();
  const view = readChoice(params.get("view"), LETTER_VIEWS) ?? "all";
  const statuses = statusesIn(view);
  const filters: LetterFilters = {
    view,
    q: readText(params.get("q")),
    status: readChoice(params.get("status"), statuses),
    datedFrom: readDay(params.get("from")),
    datedTo: readDay(params.get("to")),
    sort: readChoice(params.get("sort"), LETTER_SORTS) ?? "newest",
    page: readPage(params.get("page")),
  };
  const list = useLetterList(institutionId, filters);
  const form = usePanel<null>();

  const narrowed = [filters.status, filters.datedFrom, filters.datedTo].filter(Boolean).length;
  // Open from the start when the address already narrows the list, so nothing narrows it unseen.
  const [showFilters, setShowFilters] = useState(narrowed > 0);
  const rows = list.data?.content ?? [];
  const filtered = Boolean(filters.q) || narrowed > 0;

  const totalPages = list.data?.page.totalPages;
  useEffect(() => {
    if (!list.isPlaceholderData && totalPages !== undefined && totalPages > 0 && filters.page > totalPages) {
      set({ page: totalPages }, { replace: true });
    }
  }, [list.isPlaceholderData, totalPages, filters.page, set]);

  const clear = { q: null, status: null, from: null, to: null };
  const enterButton = canManage ? (
    <Button onClick={() => form.show(null)}>
      <Plus aria-hidden="true" />
      {text.enter}
    </Button>
  ) : undefined;
  const empty = text.empty[view] ?? text.empty.all;

  return (
    <>
      <PageHeader
        title={text.title}
        description={fill(text.subtitle, { institution: institution?.name ?? "" })}
        actions={enterButton}
      />

      <ViewPills
        label={text.views}
        views={LETTER_VIEWS}
        current={view}
        labels={text.view}
        // A status that does not occur in the new view would show nothing, unseen: it is dropped.
        onChoose={(option) => set({ view: option === "all" ? null : option, status: null })}
      />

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
          options={LETTER_SORTS.filter((sort) => sort !== "newest").map((sort) => ({ value: sort, label: text.sorts[sort] }))}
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
        <div role="group" aria-label={text.filters} className="flex flex-col gap-3 sm:flex-row sm:flex-wrap sm:items-end">
          <div className="space-y-1">
            <label htmlFor={`${id}-from`} className="block text-xs font-medium text-muted-foreground">
              {text.datedFrom}
            </label>
            <Input
              id={`${id}-from`}
              type="date"
              value={filters.datedFrom ?? ""}
              max={filters.datedTo ?? undefined}
              onChange={(event) => set({ from: readDay(event.target.value) })}
              className="h-10 w-full bg-card sm:w-44"
            />
          </div>
          <div className="space-y-1">
            <label htmlFor={`${id}-to`} className="block text-xs font-medium text-muted-foreground">
              {text.datedTo}
            </label>
            <Input
              id={`${id}-to`}
              type="date"
              value={filters.datedTo ?? ""}
              min={filters.datedFrom ?? undefined}
              onChange={(event) => set({ to: readDay(event.target.value) })}
              className="h-10 w-full bg-card sm:w-44"
            />
          </div>
          {statuses.length > 0 && (
            <FilterSelect
              label={text.statusFilter}
              value={filters.status}
              onChange={(value) => set({ status: value })}
              anyLabel={text.anyStatus}
              options={statuses.map((status) => ({ value: status, label: t.letterStatus[status] }))}
            />
          )}
        </div>
        <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1">
          {statuses.length === 0 && <p className="text-sm text-muted-foreground">{text.statusHint}</p>}
          {narrowed > 0 && (
            <Button variant="ghost" size="sm" className="h-8" onClick={() => set({ ...clear, q: filters.q })}>
              {t.common.clearFilters}
            </Button>
          )}
        </div>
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
            <EmptyState icon={Mail} title={empty.title} action={view === "toSend" ? undefined : enterButton}>
              {empty.body}
            </EmptyState>
          )
        }
      >
        <ul className="divide-y">
          {rows.map((item) => (
            <li key={item.id}>
              <LetterRow institutionId={institutionId} item={item} />
            </li>
          ))}
        </ul>
      </ListFrame>

      {list.data && <Pager page={list.data.page} shown={rows.length} onPage={(page) => set({ page })} />}

      {canManage && (
        <LetterFormSheet
          key={form.seq}
          open={form.open}
          onClose={form.hide}
          existing={null}
          onSaved={(saved) => {
            form.hide();
            toast.success(fill(text.form.entered, { number: saved.registerNumber }));
            router.push(routes.letter(institutionId, saved.id));
          }}
        />
      )}
    </>
  );
}
