"use client";

import { useEffect, useId, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Boxes, Plus, SearchX, SlidersHorizontal, UserRound } from "lucide-react";
import { toast } from "sonner";

import { AssetFormSheet } from "@/components/assets/asset-form-sheet";
import { AssetRow } from "@/components/assets/asset-row";
import { FilterSelect } from "@/components/lists/filter-select";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { SearchBox } from "@/components/lists/search-box";
import { ViewPills } from "@/components/lists/view-pills";
import { PageHeader } from "@/components/page-header";
import { MyEquipmentScreen } from "@/components/screens/my-equipment-screen";
import { EmptyState } from "@/components/states/empty-state";
import { Button } from "@/components/ui/button";
import { useAssetList, type AssetFilters } from "@/lib/assets/queries";
import {
  ASSET_CATEGORIES,
  ASSET_CONDITIONS,
  ASSET_SORTS,
  ASSET_STATUSES,
  ASSET_VIEWS,
  WARRANTY_STATES,
} from "@/lib/assets/rules";
import { useWorkspace } from "@/lib/institutions/workspace";
import { readChoice, readId, readPage, readText } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useUnitChoices } from "@/lib/structure/queries";
import { useListParams } from "@/lib/use-list-params";
import { usePanel } from "@/lib/use-panel";

/**
 * The asset register, for those who may see it. Everybody else finds here what the menu
 * promised them: the equipment in their own care.
 */
export function AssetsListScreen() {
  const { can } = useWorkspace();
  if (!can("institution.asset.view")) {
    return <MyEquipmentScreen />;
  }
  return <Register />;
}

function Register() {
  const t = useT();
  const text = t.assets;
  const id = useId();
  const router = useRouter();
  const { institutionId, institution, can } = useWorkspace();
  const canManage = can("institution.asset.manage");

  const { params, set } = useListParams();
  const view = readChoice(params.get("view"), ASSET_VIEWS) ?? "register";
  const filters: AssetFilters = {
    view,
    q: readText(params.get("q")),
    status: view === "all" ? readChoice(params.get("status"), ASSET_STATUSES) : null,
    category: readChoice(params.get("category"), ASSET_CATEGORIES),
    condition: readChoice(params.get("condition"), ASSET_CONDITIONS),
    locationId: readId(params.get("location")),
    departmentId: readId(params.get("department")),
    warranty: readChoice(params.get("warranty"), WARRANTY_STATES),
    sort: readChoice(params.get("sort"), ASSET_SORTS) ?? "newest",
    page: readPage(params.get("page")),
  };
  const list = useAssetList(institutionId, filters);
  const locations = useUnitChoices(institutionId, "locations");
  const departments = useUnitChoices(institutionId, "departments");
  const form = usePanel<null>();

  const narrowed = [
    filters.status,
    filters.category,
    filters.condition,
    filters.locationId,
    filters.departmentId,
    filters.warranty,
  ].filter(Boolean).length;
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

  const clear = { q: null, status: null, category: null, condition: null, location: null, department: null, warranty: null };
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
        actions={
          <>
            {can("institution.asset.view-own") && (
              <Button asChild variant="outline">
                <Link href={routes.myEquipment(institutionId)}>
                  <UserRound aria-hidden="true" />
                  {text.mineLink}
                </Link>
              </Button>
            )}
            {enterButton}
          </>
        }
      />

      <ViewPills
        label={text.views}
        views={ASSET_VIEWS}
        current={view}
        labels={text.view}
        // The other views fix the status themselves, so a chosen status would narrow them unseen.
        onChoose={(option) => set({ view: option === "register" ? null : option, status: null })}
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
          options={ASSET_SORTS.filter((sort) => sort !== "newest").map((sort) => ({ value: sort, label: text.sorts[sort] }))}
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
        <div role="group" aria-label={text.filters} className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
          <FilterSelect
            label={text.categoryFilter}
            value={filters.category}
            onChange={(value) => set({ category: value })}
            anyLabel={text.anyCategory}
            options={ASSET_CATEGORIES.map((category) => ({ value: category, label: t.assetCategories[category] }))}
          />
          <FilterSelect
            label={text.conditionFilter}
            value={filters.condition}
            onChange={(value) => set({ condition: value })}
            anyLabel={text.anyCondition}
            options={ASSET_CONDITIONS.map((condition) => ({ value: condition, label: t.assetConditions[condition] }))}
          />
          <FilterSelect
            label={text.locationFilter}
            value={filters.locationId}
            onChange={(value) => set({ location: value })}
            anyLabel={text.anyLocation}
            options={(locations.data?.content ?? []).map((choice) => ({ value: choice.id, label: choice.name }))}
          />
          <FilterSelect
            label={text.departmentFilter}
            value={filters.departmentId}
            onChange={(value) => set({ department: value })}
            anyLabel={text.anyDepartment}
            options={(departments.data?.content ?? []).map((choice) => ({ value: choice.id, label: choice.name }))}
          />
          <FilterSelect
            label={text.warrantyFilter}
            value={filters.warranty}
            onChange={(value) => set({ warranty: value })}
            anyLabel={text.anyWarranty}
            options={WARRANTY_STATES.map((state) => ({ value: state, label: text.warrantyStates[state] }))}
          />
          {view === "all" && (
            <FilterSelect
              label={text.statusFilter}
              value={filters.status}
              onChange={(value) => set({ status: value })}
              anyLabel={text.anyStatus}
              options={ASSET_STATUSES.map((status) => ({ value: status, label: t.assetStatus[status] }))}
            />
          )}
        </div>
        {narrowed > 0 && (
          <Button variant="ghost" size="sm" className="h-8" onClick={() => set({ ...clear, q: filters.q })}>
            {t.common.clearFilters}
          </Button>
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
              icon={Boxes}
              title={empty.title}
              action={view === "register" || view === "all" ? enterButton : undefined}
            >
              {empty.body}
            </EmptyState>
          )
        }
      >
        <ul className="divide-y">
          {rows.map((item) => (
            <li key={item.id}>
              <AssetRow institutionId={institutionId} item={item} />
            </li>
          ))}
        </ul>
      </ListFrame>

      {list.data && <Pager page={list.data.page} shown={rows.length} onPage={(page) => set({ page })} />}

      {canManage && (
        <AssetFormSheet
          key={form.seq}
          open={form.open}
          onClose={form.hide}
          existing={null}
          onSaved={(saved, another) => {
            if (another) {
              toast.success(fill(text.form.enteredNext, { number: saved.assetNumber }));
              return;
            }
            form.hide();
            toast.success(fill(text.form.entered, { number: saved.assetNumber }));
            router.push(routes.asset(institutionId, saved.id));
          }}
        />
      )}
    </>
  );
}
