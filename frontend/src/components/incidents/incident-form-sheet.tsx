"use client";

import { useId, useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { Controller, useForm } from "react-hook-form";

import { EquipmentPicker, type ChosenEquipment } from "@/components/cases/equipment-picker";
import { SelectField, TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { RadioCards } from "@/components/forms/radio-cards";
import { StaleNotice } from "@/components/forms/stale-notice";
import { FieldError, FieldGroup, FieldLegend, FieldSet } from "@/components/ui/field";
import { Skeleton } from "@/components/ui/skeleton";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Incident } from "@/lib/api/types";
import { fetchIncident, useCorrectIncident, useRecordIncident } from "@/lib/incidents/queries";
import { INCIDENT_CATEGORIES, INCIDENT_SEVERITIES } from "@/lib/incidents/rules";
import {
  DESCRIPTION_MAX,
  INCIDENT_FIELDS,
  incidentDetails,
  incidentFormValues,
  incidentSchema,
  TITLE_MAX,
  type IncidentValues,
} from "@/lib/incidents/schema";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useUnitChoices } from "@/lib/structure/queries";

/**
 * Writes an incident down, or corrects what one says. Writing one down has to be quick,
 * because something is not working: what is wrong, what kind, how bad, where and since
 * when. The rest can wait.
 */
export function IncidentFormSheet({
  open,
  onClose,
  existing,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  /** The incident to correct, or null to write a new one down. */
  existing: Incident | null;
  onSaved: (saved: Incident, recorded: boolean) => void;
}) {
  const t = useT();
  const f = t.incidents.form;
  const id = useId();
  const { institutionId, can } = useWorkspace();
  const record = useRecordIncident(institutionId);
  const correct = useCorrectIncident(institutionId);
  const locations = useUnitChoices(institutionId, "locations", open);

  const [current, setCurrent] = useState(existing);
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const [equipment, setEquipment] = useState<ChosenEquipment | null>(existing?.asset ?? null);
  const form = useForm<IncidentValues>({
    resolver: zodResolver(incidentSchema(t)),
    defaultValues: incidentFormValues(existing),
  });
  const { errors, isDirty, dirtyFields } = form.formState;

  function choose(next: ChosenEquipment | null) {
    setEquipment(next);
    form.setValue("assetId", next?.id ?? "", { shouldDirty: true });
    form.clearErrors("assetId");
  }

  async function loadLatest() {
    if (!current) {
      return;
    }
    const latest = await fetchIncident(institutionId, current.id);
    setCurrent(latest);
    setEquipment(latest.asset);
    form.reset(incidentFormValues(latest));
    setStale(false);
  }

  function failed(error: unknown) {
    if (isApiError(error, "incident.stale-version")) {
      setStale(true);
      return;
    }
    const at = (field: keyof IncidentValues) =>
      form.setError(field, { type: "server", message: describeError(error, t) }, { shouldFocus: true });
    if (isApiError(error, "incident.time-in-future") || isApiError(error, "incident.restored-before-started")) {
      at("startedAt");
      return;
    }
    if (isApiError(error, "location.inactive") || isApiError(error, "location.not-found")) {
      form.setError("locationIds", { type: "server", message: describeError(error, t) });
      return;
    }
    if (isApiError(error) && error.code.startsWith("asset.")) {
      // The chosen asset cannot be named after all: say so where it was chosen.
      form.setError("assetId", { type: "server", message: describeError(error, t) });
      return;
    }
    setFormError(applyServerErrors(error, form.setError, INCIDENT_FIELDS, t));
  }

  function submit(values: IncidentValues) {
    setFormError(null);
    setStale(false);
    const details = incidentDetails(values, {
      touched: Boolean(dirtyFields.startedAt),
      existing: current?.startedAt ?? null,
    });
    if (current) {
      correct.mutate(
        { ...details, id: current.id, version: current.version },
        { onSuccess: (saved) => onSaved(saved, false), onError: failed },
      );
      return;
    }
    record.mutate(details, { onSuccess: (saved) => onSaved(saved, true), onError: failed });
  }

  const listed = locations.data?.content ?? [];
  // A place that has gone out of use since stays on the incidents that already name it.
  const kept = (current?.locations ?? []).filter((location) => !listed.some((choice) => choice.id === location.id));
  const places = [
    ...kept.map((location) => ({ id: location.id, name: fill(f.locationNoLonger, { name: location.name }) })),
    ...listed.map((location) => ({ id: location.id, name: location.name })),
  ];
  const fromRegister = can("institution.asset.view");

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={current ? fill(f.editTitle, { number: current.incidentNumber }) : f.recordTitle}
      description={current ? f.editBody : f.recordBody}
      dirty={isDirty}
      busy={record.isPending || correct.isPending}
      error={formError}
      notice={stale ? <StaleNotice onLoadLatest={loadLatest} /> : null}
      submitLabel={current ? f.submitEdit : f.submitRecord}
      busyLabel={current ? undefined : f.submittingRecord}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextField
          label={f.title}
          placeholder={f.titlePlaceholder}
          hint={f.titleHint}
          autoComplete="off"
          maxLength={TITLE_MAX}
          error={errors.title?.message}
          {...form.register("title")}
        />

        <SelectField label={f.category} error={errors.category?.message} {...form.register("category")}>
          <option value="" disabled>
            {f.categoryPlaceholder}
          </option>
          {INCIDENT_CATEGORIES.map((category) => (
            <option key={category} value={category}>
              {t.incidentCategories[category]}
            </option>
          ))}
        </SelectField>

        <RadioCards
          legend={f.severity}
          columns={2}
          options={INCIDENT_SEVERITIES.map((severity) => ({
            value: severity,
            label: t.incidentSeverities[severity],
            hint: f.severityHint[severity],
          }))}
          registration={form.register("severity")}
          error={errors.severity?.message}
        />

        <FieldSet aria-describedby={`${id}-places-hint ${id}-places-error`} data-testid="incident-places">
          <FieldLegend variant="label">{f.locations}</FieldLegend>
          <p id={`${id}-places-hint`} className="-mt-1.5 text-sm text-muted-foreground">
            {f.locationsHint}
          </p>
          {locations.isPending ? (
            <div role="status" aria-label={f.locationsLoading} className="space-y-2">
              <Skeleton className="h-9 w-full" />
              <Skeleton className="h-9 w-full" />
            </div>
          ) : places.length === 0 ? (
            <p className="text-sm text-muted-foreground">{locations.isError ? f.locationsFailed : f.noLocations}</p>
          ) : (
            <Controller
              control={form.control}
              name="locationIds"
              render={({ field }) => (
                <div className="grid max-h-56 gap-1.5 overflow-y-auto pr-1 sm:grid-cols-2">
                  {places.map((place) => {
                    const ticked = field.value.includes(place.id);
                    return (
                      <label
                        key={place.id}
                        className="flex cursor-pointer items-start gap-2.5 rounded-lg border bg-card px-3 py-2 text-sm has-checked:border-primary/50 has-checked:bg-primary/5 has-[:focus-visible]:ring-3 has-[:focus-visible]:ring-ring/50"
                      >
                        <input
                          type="checkbox"
                          className="mt-0.5 size-4 shrink-0 accent-primary outline-none"
                          checked={ticked}
                          onBlur={field.onBlur}
                          onChange={(event) =>
                            field.onChange(
                              event.target.checked
                                ? [...field.value, place.id]
                                : field.value.filter((chosen) => chosen !== place.id),
                            )
                          }
                        />
                        <span className="min-w-0 break-words">{place.name}</span>
                      </label>
                    );
                  })}
                </div>
              )}
            />
          )}
          <FieldError
            id={`${id}-places-error`}
            errors={errors.locationIds ? [{ message: errors.locationIds.message }] : undefined}
          />
        </FieldSet>

        <TextField
          type="datetime-local"
          label={f.startedAt}
          hint={f.startedAtHint}
          error={errors.startedAt?.message}
          className="w-full sm:w-64"
          {...form.register("startedAt")}
        />

        <label className="flex cursor-pointer items-start gap-2.5 rounded-lg border bg-card px-3 py-2.5 text-sm has-checked:border-primary/50 has-checked:bg-primary/5 has-[:focus-visible]:ring-3 has-[:focus-visible]:ring-ring/50">
          <input type="checkbox" className="mt-0.5 size-4 shrink-0 accent-primary outline-none" {...form.register("major")} />
          <span className="min-w-0">
            <span className="block font-medium">{f.major}</span>
            <span className="block leading-relaxed text-muted-foreground">{f.majorHint}</span>
          </span>
        </label>

        {(fromRegister || equipment) && (
          <FieldSet aria-describedby={`${id}-asset-hint ${id}-asset-error`}>
            <FieldLegend variant="label">
              <span>
                {f.asset}
                <span className="font-normal text-muted-foreground"> ({t.common.optional})</span>
              </span>
            </FieldLegend>
            <p id={`${id}-asset-hint`} className="-mt-1.5 text-sm text-muted-foreground">
              {f.assetHint}
            </p>
            {fromRegister ? (
              <EquipmentPicker chosen={equipment} onChoose={choose} offerOwn={false} />
            ) : (
              equipment && (
                <p className="text-sm font-medium break-words">
                  <span className="font-mono">{equipment.assetNumber}</span>
                  {equipment.description && (
                    <>
                      <span aria-hidden="true"> · </span>
                      {equipment.description}
                    </>
                  )}
                </p>
              )
            )}
            <FieldError
              id={`${id}-asset-error`}
              errors={errors.assetId ? [{ message: errors.assetId.message }] : undefined}
            />
          </FieldSet>
        )}

        <TextareaField
          label={f.description}
          optional
          placeholder={f.descriptionPlaceholder}
          hint={f.descriptionHint}
          rows={4}
          maxLength={DESCRIPTION_MAX}
          error={errors.description?.message}
          {...form.register("description")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
