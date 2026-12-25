"use client";

import { useEffect, useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { Archive, ArchiveRestore, Building2, MapPin, Pencil, Plus, SearchX } from "lucide-react";
import { useForm } from "react-hook-form";
import { toast } from "sonner";

import { ConfirmDialog } from "@/components/confirm-dialog";
import { SelectField, TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { StaleNotice } from "@/components/forms/stale-notice";
import { FilterSelect } from "@/components/lists/filter-select";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { RowActions, type RowAction } from "@/components/lists/row-actions";
import { SearchBox } from "@/components/lists/search-box";
import { Notice } from "@/components/notice";
import { PageHeader } from "@/components/page-header";
import { EmptyState } from "@/components/states/empty-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { StatusBadge } from "@/components/status-badge";
import { Button } from "@/components/ui/button";
import { FieldGroup, FieldLegend, FieldSet } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Department, Location } from "@/lib/api/types";
import { tidyCode } from "@/lib/codes";
import { useWorkspace } from "@/lib/institutions/workspace";
import { readChoice, readPage, readText } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import {
  fetchUnit,
  useCreateUnit,
  useSetUnitActive,
  useUnitList,
  useUpdateUnit,
  type UnitDetails,
  type UnitKind,
} from "@/lib/structure/queries";
import {
  LOCATION_TYPES,
  UNIT_FIELDS,
  unitDetails,
  unitFormValues,
  unitSchema,
  type UnitValues,
} from "@/lib/structure/unit-schema";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { useListParams } from "@/lib/use-list-params";
import { usePanel } from "@/lib/use-panel";

type AnyUnit = Department | Location;

const USE = ["active", "inactive"] as const;

/**
 * The departments, or the locations, of an institution. Both are lists of named places
 * that people and equipment are put in, and they behave the same way, so one screen serves
 * both. Everyone may look; only whoever manages the institution's structure may change.
 */
export function UnitsScreen({ kind }: { kind: UnitKind }) {
  const { institutionId, can } = useWorkspace();
  if (!can("institution.structure.view") && !can("institution.structure.manage")) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }
  return <Units kind={kind} />;
}

function Units({ kind }: { kind: UnitKind }) {
  const t = useT();
  const shared = t.structure;
  const text = t.structure[kind];
  const { institutionId, institution, can } = useWorkspace();
  const canManage = can("institution.structure.manage");
  const Icon = kind === "departments" ? Building2 : MapPin;

  const { params, set } = useListParams();
  const show = readChoice(params.get("show"), USE);
  const filters = {
    q: readText(params.get("q")),
    active: show === null ? null : show === "active",
    page: readPage(params.get("page")),
  };
  const list = useUnitList(institutionId, kind, filters);
  const setActive = useSetUnitActive(institutionId, kind);
  const form = usePanel<AnyUnit | null>();
  const [deactivating, setDeactivating] = useState<AnyUnit | null>(null);
  useCloseOnLeave(() => setDeactivating(null));

  const rows: AnyUnit[] = list.data?.content ?? [];
  const filtered = Boolean(filters.q || show);

  const totalPages = list.data?.page.totalPages;
  useEffect(() => {
    if (!list.isPlaceholderData && totalPages !== undefined && totalPages > 0 && filters.page > totalPages) {
      set({ page: totalPages }, { replace: true });
    }
  }, [list.isPlaceholderData, totalPages, filters.page, set]);

  function reactivate(unit: AnyUnit) {
    setActive.mutate(
      { id: unit.id, active: true },
      {
        onSuccess: () => toast.success(fill(text.reactivated, { name: unit.name })),
        onError: (error) => toast.error(describeError(error, t)),
      },
    );
  }

  function deactivate() {
    if (!deactivating) {
      return;
    }
    const unit = deactivating;
    setActive.mutate(
      { id: unit.id, active: false },
      {
        onSuccess: () => {
          setDeactivating(null);
          toast.success(fill(text.deactivated, { name: unit.name }));
        },
      },
    );
  }

  function rowActions(unit: AnyUnit): RowAction[] {
    return [
      { key: "edit", label: shared.actions.edit, icon: Pencil, onSelect: () => form.show(unit) },
      unit.active
        ? {
            key: "deactivate",
            label: shared.actions.deactivate,
            icon: Archive,
            destructive: true,
            onSelect: () => {
              setActive.reset();
              setDeactivating(unit);
            },
          }
        : {
            key: "reactivate",
            label: shared.actions.reactivate,
            icon: ArchiveRestore,
            onSelect: () => reactivate(unit),
          },
    ];
  }

  const createButton = canManage ? (
    <Button onClick={() => form.show(null)}>
      <Plus aria-hidden="true" />
      {text.create}
    </Button>
  ) : null;

  return (
    <>
      <PageHeader
        title={text.title}
        description={fill(text.subtitle, { institution: institution?.name ?? "" })}
        actions={createButton}
      />

      {!canManage && <Notice className="mb-4">{shared.readOnly}</Notice>}

      <div className="mb-4 flex flex-col gap-2 sm:flex-row sm:items-center">
        <SearchBox
          value={filters.q}
          onChange={(q) => set({ q }, { replace: true })}
          label={text.search}
          placeholder={text.searchPlaceholder}
        />
        <FilterSelect
          label={shared.filter}
          value={show}
          onChange={(value) => set({ show: value })}
          anyLabel={shared.all}
          options={[
            { value: "active", label: shared.active },
            { value: "inactive", label: shared.inactive },
          ]}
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
                <Button variant="outline" onClick={() => set({ q: null, show: null })}>
                  {t.common.clearFilters}
                </Button>
              }
            >
              {text.noMatchBody}
            </EmptyState>
          ) : (
            <EmptyState icon={Icon} title={text.emptyTitle} action={createButton}>
              {text.emptyBody}
            </EmptyState>
          )
        }
      >
        <ul className="divide-y">
          {rows.map((unit) => {
            const location = "type" in unit ? unit : null;
            const facts = location
              ? [t.locationTypes[location.type] ?? location.type, location.district].filter(Boolean)
              : [];
            const otherNames = [unit.nameSi, unit.nameTa].filter(Boolean);
            return (
              <li key={unit.id} className="flex items-center gap-3 px-4 py-3.5" data-testid="unit-row">
                <span
                  aria-hidden="true"
                  className={
                    unit.active
                      ? "flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
                      : "flex size-9 shrink-0 items-center justify-center rounded-lg bg-muted text-muted-foreground"
                  }
                >
                  <Icon className="size-[1.15rem]" />
                </span>
                <div className="min-w-0 flex-1">
                  <p className={unit.active ? "truncate text-sm font-semibold" : "truncate text-sm font-semibold text-muted-foreground"}>
                    {unit.name}
                  </p>
                  <p className="truncate text-sm text-muted-foreground">
                    <span className="font-mono text-xs">{unit.code}</span>
                    {facts.map((fact) => (
                      <span key={fact}>
                        <span aria-hidden="true"> · </span>
                        {fact}
                      </span>
                    ))}
                  </p>
                  {otherNames.length > 0 && (
                    <p className="truncate text-xs text-muted-foreground">{otherNames.join(" · ")}</p>
                  )}
                </div>
                {!unit.active && <StatusBadge>{shared.inactiveBadge}</StatusBadge>}
                {canManage && <RowActions name={unit.name} actions={rowActions(unit)} />}
              </li>
            );
          })}
        </ul>
      </ListFrame>

      {list.data && <Pager page={list.data.page} shown={rows.length} onPage={(page) => set({ page })} />}

      <UnitFormSheet
        key={form.seq}
        open={form.open}
        onClose={form.hide}
        kind={kind}
        unit={form.target}
        onSaved={(saved, created) => {
          form.hide();
          toast.success(fill(created ? text.created : text.saved, { name: saved.name }));
        }}
      />

      <ConfirmDialog
        open={deactivating !== null}
        onClose={() => setDeactivating(null)}
        title={fill(text.deactivateTitle, { name: deactivating?.name ?? "" })}
        confirmLabel={text.deactivateConfirm}
        busyLabel={t.common.saving}
        destructive
        pending={setActive.isPending}
        error={setActive.isError ? describeError(setActive.error, t) : null}
        onConfirm={deactivate}
      >
        {text.deactivateBody}
      </ConfirmDialog>
    </>
  );
}

function UnitFormSheet({
  open,
  onClose,
  kind,
  unit,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  kind: UnitKind;
  unit: AnyUnit | null;
  onSaved: (saved: AnyUnit, created: boolean) => void;
}) {
  const t = useT();
  const f = t.structure.form;
  const text = t.structure[kind];
  const { institutionId } = useWorkspace();
  const create = useCreateUnit(institutionId, kind);
  const update = useUpdateUnit(institutionId, kind);
  const [current, setCurrent] = useState(unit);
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const form = useForm<UnitValues>({
    resolver: zodResolver(unitSchema(t, kind)),
    defaultValues: unitFormValues(unit),
  });

  async function loadLatest() {
    if (!current) {
      return;
    }
    const latest = await fetchUnit(institutionId, kind, current.id);
    setCurrent(latest);
    form.reset(unitFormValues(latest));
    setStale(false);
  }
  const { errors, isDirty } = form.formState;
  const single = kind === "departments" ? "department" : "location";

  function failed(error: unknown) {
    if (isApiError(error, `${single}.stale-version`)) {
      setStale(true);
      return;
    }
    if (isApiError(error, `${single}.code-already-exists`)) {
      form.setError("code", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
      return;
    }
    setFormError(applyServerErrors(error, form.setError, UNIT_FIELDS, t));
  }

  function submit(values: UnitValues) {
    setFormError(null);
    setStale(false);
    const details = unitDetails(values, kind) as UnitDetails<typeof kind>;
    if (current) {
      update.mutate(
        { ...details, id: current.id, version: current.version },
        { onSuccess: (saved) => onSaved(saved, false), onError: failed },
      );
    } else {
      create.mutate(details, { onSuccess: (saved) => onSaved(saved, true), onError: failed });
    }
  }

  const code = form.register("code");

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={current ? fill(text.editTitle, { name: current.name }) : text.createTitle}
      description={current ? text.editBody : text.createBody}
      dirty={isDirty}
      busy={create.isPending || update.isPending}
      error={formError}
      notice={stale ? <StaleNotice onLoadLatest={loadLatest} /> : null}
      submitLabel={current ? f.submitEdit : text.submitCreate}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextField
          label={f.name}
          placeholder={text.namePlaceholder}
          autoComplete="off"
          autoFocus={!current}
          error={errors.name?.message}
          {...form.register("name")}
        />
        <TextField
          label={f.code}
          hint={text.codeHint}
          autoComplete="off"
          autoCapitalize="characters"
          spellCheck={false}
          className="font-mono"
          error={errors.code?.message}
          {...code}
          onChange={(event) => {
            event.target.value = tidyCode(event.target.value);
            return code.onChange(event);
          }}
        />

        {kind === "locations" && (
          <>
            <SelectField label={f.type} error={errors.type?.message} {...form.register("type")}>
              <option value="" disabled>
                {f.typePlaceholder}
              </option>
              {LOCATION_TYPES.map((type) => (
                <option key={type} value={type}>
                  {t.locationTypes[type]}
                </option>
              ))}
            </SelectField>
            <TextField
              label={f.district}
              optional
              placeholder={f.districtPlaceholder}
              autoComplete="off"
              error={errors.district?.message}
              {...form.register("district")}
            />
            <TextareaField
              label={f.address}
              optional
              rows={3}
              autoComplete="off"
              error={errors.address?.message}
              {...form.register("address")}
            />
            <TextField
              label={f.contactPhone}
              optional
              type="tel"
              inputMode="tel"
              autoComplete="off"
              error={errors.contactPhone?.message}
              {...form.register("contactPhone")}
            />
          </>
        )}

        <FieldSet>
          <FieldLegend variant="label">{t.common.otherLanguages}</FieldLegend>
          <p className="-mt-1.5 text-sm text-muted-foreground">{t.common.otherLanguagesHint}</p>
          <FieldGroup className="gap-4">
            <TextField
              label={t.common.nameSi}
              optional
              lang="si"
              autoComplete="off"
              error={errors.nameSi?.message}
              {...form.register("nameSi")}
            />
            <TextField
              label={t.common.nameTa}
              optional
              lang="ta"
              autoComplete="off"
              error={errors.nameTa?.message}
              {...form.register("nameTa")}
            />
          </FieldGroup>
        </FieldSet>
      </FieldGroup>
    </FormSheet>
  );
}
