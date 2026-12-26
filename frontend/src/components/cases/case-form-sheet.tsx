"use client";

import { useId, useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { LifeBuoy, Plus, Wrench } from "lucide-react";
import { Controller, useForm, useWatch, type Control } from "react-hook-form";

import { EquipmentPicker, type ChosenEquipment } from "@/components/cases/equipment-picker";
import { DisruptionNotice } from "@/components/incidents/disruption-notice";
import { SelectField, TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { StaleNotice } from "@/components/forms/stale-notice";
import { Button } from "@/components/ui/button";
import { FieldError, FieldGroup, FieldLegend, FieldSet } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Case, UnitRef } from "@/lib/api/types";
import {
  CASE_FIELDS,
  caseDetails,
  caseFormValues,
  caseSchema,
  DESCRIPTION_MAX,
  EQUIPMENT_MAX,
  IDENTIFIER_MAX,
  TITLE_MAX,
  type CaseValues,
} from "@/lib/cases/case-schema";
import { fetchCase, useCorrectCase, useReportCase } from "@/lib/cases/queries";
import { CASE_CATEGORIES, CASE_PRIORITIES, CASE_TYPES } from "@/lib/cases/rules";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { CHOICES_LIMIT, useUnitChoices } from "@/lib/structure/queries";

const TYPE_ICONS = { SERVICE_REQUEST: LifeBuoy, EQUIPMENT_REPAIR: Wrench } as const;

/**
 * Reports a new case, or corrects one. A report asks for as little as it can: what kind,
 * a few words, what happened, and a category. Everything else has a sensible answer
 * already filled in.
 */
export function CaseFormSheet({
  open,
  onClose,
  existing,
  about = null,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  /** The case to correct, or null to report a new one. */
  existing: Case | null;
  /** The piece of equipment a new report starts from, when it is made from that equipment. */
  about?: ChosenEquipment | null;
  onSaved: (saved: Case, reported: boolean) => void;
}) {
  const t = useT();
  const f = t.cases.form;
  const id = useId();
  const { institutionId, membership } = useWorkspace();
  const report = useReportCase(institutionId);
  const correct = useCorrectCase(institutionId);
  const departments = useUnitChoices(institutionId, "departments", open);
  const locations = useUnitChoices(institutionId, "locations", open);

  const [current, setCurrent] = useState(existing);
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const [equipment, setEquipment] = useState<ChosenEquipment | null>(existing ? chosenFrom(existing) : about);
  const [equipmentAsked, setEquipmentAsked] = useState(false);
  const form = useForm<CaseValues>({
    resolver: zodResolver(caseSchema(t)),
    // A report made from a piece of equipment is, nearly always, about that equipment being faulty.
    defaultValues:
      !existing && about
        ? { ...caseFormValues(null), type: "EQUIPMENT_REPAIR", assetId: about.id }
        : caseFormValues(existing),
  });
  const { errors, isDirty } = form.formState;
  const type = useWatch({ control: form.control, name: "type" });
  const priority = useWatch({ control: form.control, name: "priority" });
  const typed = useWatch({ control: form.control, name: ["equipmentDescription", "equipmentIdentifier"] });

  // A repair is always about a piece of equipment. A request for help may be, so there it
  // is offered and not pressed on anyone.
  const showEquipment =
    type === "EQUIPMENT_REPAIR" || equipmentAsked || equipment !== null || typed.some((value) => value.trim() !== "");

  function choose(next: ChosenEquipment | null) {
    setEquipment(next);
    form.setValue("assetId", next?.id ?? "", { shouldDirty: true });
    form.clearErrors("assetId");
  }

  async function loadLatest() {
    if (!current) {
      return;
    }
    const latest = await fetchCase(institutionId, current.id);
    setCurrent(latest);
    setEquipment(chosenFrom(latest));
    form.reset(caseFormValues(latest));
    setStale(false);
  }

  function failed(error: unknown) {
    if (isApiError(error, "case.stale-version")) {
      setStale(true);
      return;
    }
    const at = (field: keyof CaseValues) =>
      form.setError(field, { type: "server", message: describeError(error, t) }, { shouldFocus: true });
    if (isApiError(error, "department.inactive") || isApiError(error, "department.not-found")) {
      at("departmentId");
      return;
    }
    if (isApiError(error, "location.inactive") || isApiError(error, "location.not-found")) {
      at("locationId");
      return;
    }
    if (isApiError(error) && error.code.startsWith("asset.")) {
      // The chosen equipment cannot be named after all: say so where it was chosen.
      form.setError("assetId", { type: "server", message: describeError(error, t) });
      return;
    }
    setFormError(applyServerErrors(error, form.setError, CASE_FIELDS, t));
  }

  function submit(values: CaseValues) {
    setFormError(null);
    setStale(false);
    const { type: kind, ...details } = caseDetails(values);
    if (current) {
      correct.mutate(
        { ...details, id: current.id, version: current.version },
        { onSuccess: (saved) => onSaved(saved, false), onError: failed },
      );
    } else {
      report.mutate({ ...details, type: kind }, { onSuccess: (saved) => onSaved(saved, true), onError: failed });
    }
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={current ? fill(f.editTitle, { number: current.caseNumber }) : f.reportTitle}
      description={current ? f.editBody : f.reportBody}
      dirty={isDirty}
      busy={report.isPending || correct.isPending}
      error={formError}
      notice={stale ? <StaleNotice onLoadLatest={loadLatest} /> : null}
      submitLabel={current ? f.submitEdit : f.submitReport}
      busyLabel={current ? undefined : f.submittingReport}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        {/* Before a new report: what IT staff already know about. */}
        {!current && <DisruptionNotice where="form" />}
        {current ? (
          <div className="rounded-lg border bg-muted/40 px-3 py-2.5">
            <p className="text-sm font-medium">{t.caseTypes[current.type] ?? current.type}</p>
            <p className="text-sm text-muted-foreground">{f.typeFixed}</p>
          </div>
        ) : (
          <FieldSet aria-describedby={`${id}-type-error`}>
            <FieldLegend variant="label">{f.type}</FieldLegend>
            <div className="grid gap-2 sm:grid-cols-2">
              {CASE_TYPES.map((kind) => {
                const Icon = TYPE_ICONS[kind];
                return (
                  <label
                    key={kind}
                    className="flex cursor-pointer gap-3 rounded-lg border bg-card p-3 has-checked:border-primary/50 has-checked:bg-primary/5 has-[:focus-visible]:ring-3 has-[:focus-visible]:ring-ring/50"
                  >
                    <input
                      type="radio"
                      value={kind}
                      aria-labelledby={`${id}-type-${kind}`}
                      aria-describedby={`${id}-type-${kind}-example`}
                      className="mt-1 size-4 shrink-0 accent-primary outline-none"
                      {...form.register("type")}
                    />
                    <span className="min-w-0 space-y-0.5">
                      <span id={`${id}-type-${kind}`} className="flex items-center gap-1.5 text-sm font-medium">
                        <Icon aria-hidden="true" className="size-4 shrink-0 text-primary" />
                        {f.typeHelp[kind]}
                      </span>
                      <span id={`${id}-type-${kind}-example`} className="block text-sm leading-relaxed text-muted-foreground">
                        {f.typeExample[kind]}
                      </span>
                    </span>
                  </label>
                );
              })}
            </div>
            <FieldError
              id={`${id}-type-error`}
              errors={errors.type ? [{ message: errors.type.message }] : undefined}
            />
          </FieldSet>
        )}

        <TextField
          label={f.title}
          placeholder={f.titlePlaceholder}
          autoComplete="off"
          maxLength={TITLE_MAX}
          error={errors.title?.message}
          {...form.register("title")}
        />
        <TextareaField
          label={f.description}
          hint={f.descriptionHint}
          rows={5}
          maxLength={DESCRIPTION_MAX}
          error={errors.description?.message}
          {...form.register("description")}
        />
        <SelectField label={f.category} error={errors.category?.message} {...form.register("category")}>
          <option value="" disabled>
            {f.categoryPlaceholder}
          </option>
          {CASE_CATEGORIES.map((category) => (
            <option key={category} value={category}>
              {t.caseCategories[category]}
            </option>
          ))}
        </SelectField>

        {showEquipment ? (
          <FieldSet aria-describedby={`${id}-equipment-hint ${id}-equipment-error`}>
            <FieldLegend variant="label">
              <span>
                {f.equipment}
                <span className="font-normal text-muted-foreground"> ({t.common.optional})</span>
              </span>
            </FieldLegend>
            <p id={`${id}-equipment-hint`} className="-mt-1.5 text-sm text-muted-foreground">
              {f.equipmentHint}
            </p>
            <EquipmentPicker chosen={equipment} onChoose={choose} />
            <FieldError
              id={`${id}-equipment-error`}
              errors={errors.assetId ? [{ message: errors.assetId.message }] : undefined}
            />
            {equipment === null && (
              <FieldGroup className="gap-4">
                <TextField
                  label={f.equipmentDescription}
                  optional
                  placeholder={f.equipmentDescriptionPlaceholder}
                  autoComplete="off"
                  maxLength={EQUIPMENT_MAX}
                  error={errors.equipmentDescription?.message}
                  {...form.register("equipmentDescription")}
                />
                <TextField
                  label={f.equipmentIdentifier}
                  optional
                  hint={f.equipmentIdentifierHint}
                  autoComplete="off"
                  spellCheck={false}
                  maxLength={IDENTIFIER_MAX}
                  error={errors.equipmentIdentifier?.message}
                  {...form.register("equipmentIdentifier")}
                />
              </FieldGroup>
            )}
          </FieldSet>
        ) : (
          <div>
            <Button type="button" variant="outline" onClick={() => setEquipmentAsked(true)}>
              <Plus aria-hidden="true" />
              {f.addEquipment}
            </Button>
          </div>
        )}

        <SelectField
          label={f.priority}
          hint={f.priorityHint[priority]}
          error={errors.priority?.message}
          {...form.register("priority")}
        >
          {CASE_PRIORITIES.map((level) => (
            <option key={level} value={level}>
              {t.casePriorities[level]}
            </option>
          ))}
        </SelectField>

        <FieldSet>
          <FieldLegend variant="label">{f.where}</FieldLegend>
          <FieldGroup className="gap-4">
            <UnitField
              label={f.department}
              noneLabel={current ? f.noDepartment : f.myDepartment}
              own={current ? null : membership.departmentId}
              choices={departments.data?.content}
              total={departments.data?.page.totalElements}
              keep={current?.department ?? null}
              control={form.control}
              name="departmentId"
            />
            <UnitField
              label={f.location}
              noneLabel={current ? f.noLocation : f.myLocation}
              own={current ? null : membership.locationId}
              choices={locations.data?.content}
              total={locations.data?.page.totalElements}
              keep={current?.location ?? null}
              control={form.control}
              name="locationId"
            />
          </FieldGroup>
        </FieldSet>
      </FieldGroup>
    </FormSheet>
  );
}

function chosenFrom(existing: Case | null): ChosenEquipment | null {
  return existing?.asset
    ? { id: existing.asset.id, assetNumber: existing.asset.assetNumber, description: existing.equipmentDescription }
    : null;
}

/**
 * The department or the location of a case. On a new case the first choice is "my own",
 * which is where most problems are, and it says which one that is.
 */
function UnitField({
  label,
  noneLabel,
  own,
  choices,
  total,
  keep,
  control,
  name,
}: {
  label: string;
  noneLabel: string;
  /** The reporter's own department or location, to name it in the first choice. */
  own: string | null;
  choices: readonly { id: string; name: string }[] | undefined;
  total: number | undefined;
  /** Where the case is filed now. Offered even if it is no longer in use, so correcting a case does not move it. */
  keep: UnitRef | null;
  control: Control<CaseValues>;
  name: "departmentId" | "locationId";
}) {
  const t = useT();
  const listed = choices ?? [];
  const ownName = own ? listed.find((choice) => choice.id === own)?.name : undefined;
  const keepExtra = keep !== null && !listed.some((choice) => choice.id === keep.id);
  return (
    <Controller
      control={control}
      name={name}
      render={({ field, fieldState }) => (
        <SelectField
          label={label}
          error={fieldState.error?.message}
          hint={
            total !== undefined && total > CHOICES_LIMIT
              ? fill(t.members.form.tooManyUnits, { count: CHOICES_LIMIT })
              : undefined
          }
          name={field.name}
          ref={field.ref}
          value={field.value ?? ""}
          onChange={field.onChange}
          onBlur={field.onBlur}
        >
          <option value="">{ownName ? `${noneLabel} (${ownName})` : noneLabel}</option>
          {keepExtra && keep && (
            <option value={keep.id}>{keep.active ? keep.name : fill(t.members.unitInactive, { name: keep.name })}</option>
          )}
          {listed.map((choice) => (
            <option key={choice.id} value={choice.id}>
              {choice.name}
            </option>
          ))}
        </SelectField>
      )}
    />
  );
}
