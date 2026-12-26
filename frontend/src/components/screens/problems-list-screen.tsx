"use client";

import { useEffect } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { ArrowRight, ListChecks, Plus, Repeat, SearchCheck, SearchX, type LucideIcon } from "lucide-react";
import { toast } from "sonner";

import { FilterSelect } from "@/components/lists/filter-select";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { SearchBox } from "@/components/lists/search-box";
import { ViewPills } from "@/components/lists/view-pills";
import { PageHeader } from "@/components/page-header";
import { ProblemFormSheet } from "@/components/problems/problem-form-sheet";
import { ProblemRow } from "@/components/problems/problem-row";
import { EmptyState } from "@/components/states/empty-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { Button } from "@/components/ui/button";
import { useWorkspace } from "@/lib/institutions/workspace";
import { readChoice, readPage, readText } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import {
  useOpenActions,
  useProblemCandidates,
  useProblemList,
  type ProblemFilters,
} from "@/lib/problems/queries";
import { PROBLEM_CATEGORIES, PROBLEM_STATUSES, PROBLEM_VIEWS } from "@/lib/problems/rules";
import { routes } from "@/lib/routes";
import { useListParams } from "@/lib/use-list-params";
import { usePanel } from "@/lib/use-panel";

/** The causes behind trouble that keeps coming back, and what is being done about each. */
export function ProblemsListScreen() {
  const { institutionId, can } = useWorkspace();
  if (!can("institution.problem.view")) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }
  return <Problems />;
}

function Problems() {
  const t = useT();
  const text = t.problems;
  const router = useRouter();
  const { institutionId, institution, can } = useWorkspace();
  const canManage = can("institution.problem.manage");

  const { params, set } = useListParams();
  const view = readChoice(params.get("view"), PROBLEM_VIEWS) ?? "current";
  const filters: ProblemFilters = {
    view,
    q: readText(params.get("q")),
    category: readChoice(params.get("category"), PROBLEM_CATEGORIES),
    status: view === "all" ? readChoice(params.get("status"), PROBLEM_STATUSES) : null,
    page: readPage(params.get("page")),
  };
  const list = useProblemList(institutionId, filters);
  const form = usePanel<null>();

  const rows = list.data?.content ?? [];
  const filtered = Boolean(filters.q) || filters.category !== null || filters.status !== null;

  const totalPages = list.data?.page.totalPages;
  useEffect(() => {
    if (!list.isPlaceholderData && totalPages !== undefined && totalPages > 0 && filters.page > totalPages) {
      set({ page: totalPages }, { replace: true });
    }
  }, [list.isPlaceholderData, totalPages, filters.page, set]);

  const clear = { q: null, category: null, status: null };
  const recordButton = canManage ? (
    <Button onClick={() => form.show(null)}>
      <Plus aria-hidden="true" />
      {text.record}
    </Button>
  ) : undefined;
  const empty = text.empty[view] ?? text.empty.all;

  return (
    <>
      <PageHeader
        title={text.title}
        description={fill(text.subtitle, { institution: institution?.name ?? "" })}
        actions={recordButton}
      />

      <Shortcuts />

      <ViewPills
        label={text.views}
        views={PROBLEM_VIEWS}
        current={view}
        labels={text.view}
        // The other views fix the stage themselves, so a chosen stage would narrow them unseen.
        onChoose={(option) => set({ view: option === "current" ? null : option, status: null })}
      />

      <div className="mb-4 flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <SearchBox
          value={filters.q}
          onChange={(q) => set({ q }, { replace: true })}
          label={text.search}
          placeholder={text.searchPlaceholder}
        />
        <FilterSelect
          label={text.categoryFilter}
          value={filters.category}
          onChange={(value) => set({ category: value })}
          anyLabel={text.anyCategory}
          options={PROBLEM_CATEGORIES.map((category) => ({ value: category, label: t.problemCategories[category] }))}
        />
        {view === "all" && (
          <FilterSelect
            label={text.statusFilter}
            value={filters.status}
            onChange={(value) => set({ status: value })}
            anyLabel={text.anyStatus}
            options={PROBLEM_STATUSES.map((status) => ({ value: status, label: t.problemStatus[status] }))}
          />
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
              icon={SearchCheck}
              title={empty.title}
              action={view === "current" || view === "all" ? recordButton : undefined}
            >
              {empty.body}
            </EmptyState>
          )
        }
      >
        <ul className="divide-y">
          {rows.map((item) => (
            <li key={item.id}>
              <ProblemRow institutionId={institutionId} item={item} />
            </li>
          ))}
        </ul>
      </ListFrame>

      {list.data && <Pager page={list.data.page} shown={rows.length} onPage={(page) => set({ page })} />}

      {canManage && (
        <ProblemFormSheet
          key={form.seq}
          open={form.open}
          onClose={form.hide}
          existing={null}
          onSaved={(saved) => {
            form.hide();
            toast.success(fill(text.form.recorded, { number: saved.problemNumber }));
            router.push(routes.problem(institutionId, saved.id));
          }}
        />
      )}
    </>
  );
}

/**
 * The two other lists about problems, each with what is waiting there: where trouble
 * repeats without anyone asking why yet, and the actions still to do.
 */
function Shortcuts() {
  const t = useT();
  const text = t.problems.shortcuts;
  const { institutionId } = useWorkspace();
  const candidates = useProblemCandidates(institutionId);
  const actions = useOpenActions(institutionId);

  const unasked = candidates.data
    ? [...candidates.data.assets, ...candidates.data.incidents].filter((line) => line.problems.length === 0).length
    : null;
  const open = actions.data?.length ?? null;
  const late = actions.data?.filter((line) => line.action.overdue).length ?? 0;

  return (
    <nav aria-label={text.label} className="mb-5">
      <ul className="grid gap-3 sm:grid-cols-2">
        <li>
          <Shortcut
            href={routes.problemRepeats(institutionId)}
            icon={Repeat}
            title={text.repeats}
            body={text.repeatsBody}
            testId="shortcut-repeats"
            count={unasked !== null && unasked > 0 ? fill(text.repeatsCount, { count: unasked }) : null}
          />
        </li>
        <li>
          <Shortcut
            href={routes.problemActions(institutionId)}
            icon={ListChecks}
            title={text.actions}
            body={text.actionsBody}
            testId="shortcut-actions"
            count={open !== null && open > 0 ? fill(text.actionsCount, { count: open }) : null}
            warning={late > 0 ? fill(text.actionsLate, { count: late }) : null}
          />
        </li>
      </ul>
    </nav>
  );
}

function Shortcut({
  href,
  icon: Icon,
  title,
  body,
  count,
  warning,
  testId,
}: {
  href: string;
  icon: LucideIcon;
  title: string;
  body: string;
  count: string | null;
  warning?: string | null;
  testId: string;
}) {
  return (
    <Link
      href={href}
      data-testid={testId}
      className="flex h-full items-start gap-3 rounded-xl border bg-card p-4 outline-none transition-colors hover:border-primary/40 hover:bg-accent/40 focus-visible:ring-3 focus-visible:ring-ring/50"
    >
      <span aria-hidden="true" className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary">
        <Icon className="size-[1.15rem]" />
      </span>
      <span className="min-w-0 flex-1 space-y-0.5">
        <span className="flex items-center gap-1.5 text-sm font-semibold">
          {title}
          <ArrowRight aria-hidden="true" className="size-3.5 text-muted-foreground" />
        </span>
        <span className="block text-sm leading-relaxed text-muted-foreground">{body}</span>
        {(count || warning) && (
          <span className="flex flex-wrap gap-1.5 pt-1.5">
            {count && (
              <span className="rounded-full border border-primary/25 bg-primary/10 px-2 py-0.5 text-xs font-medium text-primary">
                {count}
              </span>
            )}
            {warning && (
              <span className="rounded-full border border-red-200 bg-red-50 px-2 py-0.5 text-xs font-medium text-red-800 dark:border-red-900 dark:bg-red-950/50 dark:text-red-200">
                {warning}
              </span>
            )}
          </span>
        )}
      </span>
    </Link>
  );
}
