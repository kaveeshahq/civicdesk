"use client";

import { useEffect, useId, useState } from "react";
import { useRouter } from "next/navigation";
import { CircleCheck, HeartPulse, Plus, SearchX, SlidersHorizontal } from "lucide-react";
import { toast } from "sonner";

import { IncidentFormSheet } from "@/components/incidents/incident-form-sheet";
import { IncidentRow } from "@/components/incidents/incident-row";
import { FilterSelect } from "@/components/lists/filter-select";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { SearchBox } from "@/components/lists/search-box";
import { ViewPills } from "@/components/lists/view-pills";
import { PageHeader } from "@/components/page-header";
import { ServiceStatusScreen } from "@/components/screens/service-status-screen";
import { EmptyState } from "@/components/states/empty-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { Button } from "@/components/ui/button";
import { useIncidentList, type IncidentFilters } from "@/lib/incidents/queries";
import {
  INCIDENT_CATEGORIES,
  INCIDENT_SEVERITIES,
  INCIDENT_STATUSES,
  INCIDENT_VIEWS,
} from "@/lib/incidents/rules";
import { useWorkspace } from "@/lib/institutions/workspace";
import { readChoice, readId, readPage, readText } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useUnitChoices } from "@/lib/structure/queries";
import { useListParams } from "@/lib/use-list-params";
import { usePanel } from "@/lib/use-panel";

/**
 * One address, two pages. IT staff get every incident and what to do about it; everyone
 * else gets what is disrupted right now, in short.
 */
export function IncidentsScreen() {
  const { institutionId, can } = useWorkspace();
  if (can("institution.incident.view")) {
    return <Incidents />;
  }
  if (can("institution.incident.view-current")) {
    return <ServiceStatusScreen />;
  }
  return <SectionNotFound home={routes.workspace(institutionId)} />;
}

function Incidents() {
  const t = useT();
  const text = t.incidents;
  const id = useId();
  const router = useRouter();
  const { institutionId, institution, can } = useWorkspace();
  const canManage = can("institution.incident.manage");

  const { params, set } = useListParams();
  const view = readChoice(params.get("view"), INCIDENT_VIEWS) ?? "current";
  const filters: IncidentFilters = {
    view,
    q: readText(params.get("q")),
    category: readChoice(params.get("category"), INCIDENT_CATEGORIES),
    severity: readChoice(params.get("severity"), INCIDENT_SEVERITIES),
    status: view === "all" ? readChoice(params.get("status"), INCIDENT_STATUSES) : null,
    majorOnly: params.get("major") === "yes",
    locationId: readId(params.get("location")),
    page: readPage(params.get("page")),
  };
  const list = useIncidentList(institutionId, filters);
  const form = usePanel<null>();

  const narrowed = [filters.category, filters.severity, filters.status, filters.majorOnly, filters.locationId].filter(
    Boolean,
  ).length;
  // Open from the start when the address already narrows the list, so nothing narrows it unseen.
  const [showFilters, setShowFilters] = useState(narrowed > 0);
  const locations = useUnitChoices(institutionId, "locations", showFilters);

  const rows = list.data?.content ?? [];
  const filtered = Boolean(filters.q) || narrowed > 0;

  const totalPages = list.data?.page.totalPages;
  useEffect(() => {
    if (!list.isPlaceholderData && totalPages !== undefined && totalPages > 0 && filters.page > totalPages) {
      set({ page: totalPages }, { replace: true });
    }
  }, [list.isPlaceholderData, totalPages, filters.page, set]);

  const clear = { q: null, category: null, severity: null, status: null, major: null, location: null };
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

      <ViewPills
        label={text.views}
        views={INCIDENT_VIEWS}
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
            label={text.categoryFilter}
            value={filters.category}
            onChange={(value) => set({ category: value })}
            anyLabel={text.anyCategory}
            options={INCIDENT_CATEGORIES.map((category) => ({ value: category, label: t.incidentCategories[category] }))}
          />
          <FilterSelect
            label={text.severityFilter}
            value={filters.severity}
            onChange={(value) => set({ severity: value })}
            anyLabel={text.anySeverity}
            options={[...INCIDENT_SEVERITIES]
              .reverse()
              .map((severity) => ({ value: severity, label: t.incidentSeverities[severity] }))}
          />
          <FilterSelect
            label={text.majorFilter}
            value={filters.majorOnly ? "yes" : null}
            onChange={(value) => set({ major: value })}
            anyLabel={text.anyMajor}
            options={[{ value: "yes", label: text.majorOnly }]}
          />
          <FilterSelect
            label={text.locationFilter}
            value={filters.locationId}
            onChange={(value) => set({ location: value })}
            anyLabel={text.anyLocation}
            options={(locations.data?.content ?? []).map((choice) => ({ value: choice.id, label: choice.name }))}
          />
          {view === "all" && (
            <FilterSelect
              label={text.statusFilter}
              value={filters.status}
              onChange={(value) => set({ status: value })}
              anyLabel={text.anyStatus}
              options={INCIDENT_STATUSES.map((status) => ({ value: status, label: t.incidentStatus[status] }))}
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
              icon={view === "current" ? CircleCheck : HeartPulse}
              title={empty.title}
              action={view === "over" ? undefined : recordButton}
            >
              {empty.body}
            </EmptyState>
          )
        }
      >
        <ul className="divide-y">
          {rows.map((item) => (
            <li key={item.id}>
              <IncidentRow institutionId={institutionId} item={item} />
            </li>
          ))}
        </ul>
      </ListFrame>

      {list.data && <Pager page={list.data.page} shown={rows.length} onPage={(page) => set({ page })} />}

      {canManage && (
        <IncidentFormSheet
          key={form.seq}
          open={form.open}
          onClose={form.hide}
          existing={null}
          onSaved={(saved) => {
            form.hide();
            toast.success(fill(text.form.recorded, { number: saved.incidentNumber }));
            router.push(routes.incident(institutionId, saved.id));
          }}
        />
      )}
    </>
  );
}
