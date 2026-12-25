"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";
import { Plus, SearchX, Truck } from "lucide-react";
import { toast } from "sonner";

import { FilterSelect } from "@/components/lists/filter-select";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { SearchBox } from "@/components/lists/search-box";
import { ViewPills } from "@/components/lists/view-pills";
import { PageHeader } from "@/components/page-header";
import { EmptyState } from "@/components/states/empty-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { TransferFormSheet } from "@/components/transfers/transfer-form-sheet";
import { TransferRow } from "@/components/transfers/transfer-row";
import { Button } from "@/components/ui/button";
import { useWorkspace } from "@/lib/institutions/workspace";
import { readChoice, readId, readPage, readText } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useUnitChoices } from "@/lib/structure/queries";
import { useTransferList, type TransferFilters } from "@/lib/transfers/queries";
import { TRANSFER_STATUSES, TRANSFER_VIEWS } from "@/lib/transfers/rules";
import { useListParams } from "@/lib/use-list-params";
import { usePanel } from "@/lib/use-panel";

/** Every piece of equipment on the move: what is waiting to leave, what is on the way, what has arrived. */
export function TransfersListScreen() {
  const { institutionId, can } = useWorkspace();
  if (!can("institution.transfer.view")) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }
  return <Transfers />;
}

function Transfers() {
  const t = useT();
  const text = t.transfers;
  const router = useRouter();
  const { institutionId, institution, can } = useWorkspace();
  const canManage = can("institution.transfer.manage");

  const { params, set } = useListParams();
  const view = readChoice(params.get("view"), TRANSFER_VIEWS) ?? "all";
  const filters: TransferFilters = {
    view,
    q: readText(params.get("q")),
    status: view === "all" ? readChoice(params.get("status"), TRANSFER_STATUSES) : null,
    locationId: readId(params.get("location")),
    page: readPage(params.get("page")),
  };
  const list = useTransferList(institutionId, filters);
  const locations = useUnitChoices(institutionId, "locations");
  const form = usePanel<null>();

  const rows = list.data?.content ?? [];
  const filtered = Boolean(filters.q) || filters.status !== null || filters.locationId !== null;

  const totalPages = list.data?.page.totalPages;
  useEffect(() => {
    if (!list.isPlaceholderData && totalPages !== undefined && totalPages > 0 && filters.page > totalPages) {
      set({ page: totalPages }, { replace: true });
    }
  }, [list.isPlaceholderData, totalPages, filters.page, set]);

  const clear = { q: null, status: null, location: null };
  const requestButton = canManage ? (
    <Button onClick={() => form.show(null)}>
      <Plus aria-hidden="true" />
      {text.request}
    </Button>
  ) : undefined;
  const empty = text.empty[view] ?? text.empty.all;

  return (
    <>
      <PageHeader
        title={text.title}
        description={fill(text.subtitle, { institution: institution?.name ?? "" })}
        actions={requestButton}
      />

      <ViewPills
        label={text.views}
        views={TRANSFER_VIEWS}
        current={view}
        labels={text.view}
        // The other views fix the stage themselves, so a chosen stage would narrow them unseen.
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
            options={TRANSFER_STATUSES.map((status) => ({ value: status, label: t.transferStatus[status] }))}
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
            <EmptyState icon={Truck} title={empty.title} action={view === "all" ? requestButton : undefined}>
              {empty.body}
            </EmptyState>
          )
        }
      >
        <ul className="divide-y">
          {rows.map((item) => (
            <li key={item.id}>
              <TransferRow institutionId={institutionId} item={item} />
            </li>
          ))}
        </ul>
      </ListFrame>

      {list.data && <Pager page={list.data.page} shown={rows.length} onPage={(page) => set({ page })} />}

      {canManage && (
        <TransferFormSheet
          key={form.seq}
          open={form.open}
          onClose={form.hide}
          existing={null}
          onSaved={(saved) => {
            form.hide();
            toast.success(fill(text.form.requested, { number: saved.transferNumber }));
            router.push(routes.transfer(institutionId, saved.id));
          }}
        />
      )}
    </>
  );
}
