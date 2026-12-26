"use client";

import { useId, useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { Plus, Trash2 } from "lucide-react";
import { useFieldArray, useForm, useWatch } from "react-hook-form";

import { EquipmentPicker, type ChosenEquipment } from "@/components/cases/equipment-picker";
import { TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { LaterSelect } from "@/components/forms/later-select";
import { RadioCards } from "@/components/forms/radio-cards";
import { StaleNotice } from "@/components/forms/stale-notice";
import { Notice } from "@/components/notice";
import { Button } from "@/components/ui/button";
import { FieldError, FieldGroup, FieldLegend, FieldSet } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { ProcurementRequest } from "@/lib/api/types";
import { readMoney } from "@/lib/assets/asset-schema";
import { formatRupees, todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { fetchProcurementRequest, useChangeRequest, useDraftRequest } from "@/lib/procurement/queries";
import { ITEMS_MAX, itemsTotal, lineTotal, PROCUREMENT_KINDS } from "@/lib/procurement/rules";
import {
  EMPTY_ROW,
  ITEM_MAX,
  JUSTIFICATION_MAX,
  readQuantity,
  REQUEST_FIELDS,
  requestDetails,
  requestFormValues,
  requestSchema,
  TITLE_MAX,
  type RequestValues,
} from "@/lib/procurement/schema";
import { useUnitChoices } from "@/lib/structure/queries";

/** The case a request is written for, as much as is needed to name it. */
export interface RequestCase {
  id: string;
  caseNumber: string;
  title: string;
}

const numberOrNull = (value: number | null) => (value === null || Number.isNaN(value) ? null : value);

/**
 * Writes a request to buy something, or changes a draft. It is saved as a draft first:
 * what is needed, why, for which department, and the items row by row with the total adding
 * itself up. Handing it in is a separate step, on the page of the request.
 */
export function RequestFormSheet({
  open,
  onClose,
  existing,
  forCase = null,
  forAsset = null,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  /** The draft to change, or null to write a new request. */
  existing: ProcurementRequest | null;
  /** The case a new request comes from, already filled in. */
  forCase?: RequestCase | null;
  /** The equipment a new request is about, already filled in. */
  forAsset?: ChosenEquipment | null;
  onSaved: (saved: ProcurementRequest, drafted: boolean) => void;
}) {
  const t = useT();
  const f = t.procurement.form;
  const id = useId();
  const { institutionId, membership, can } = useWorkspace();
  const draft = useDraftRequest(institutionId);
  const change = useChangeRequest(institutionId);
  // Only those who look after procurement ask for a department other than their own.
  const choosesDepartment = can("institution.procurement.manage");
  const departments = useUnitChoices(institutionId, "departments", open && choosesDepartment);

  const [today] = useState(() => todayAsDay());
  const [current, setCurrent] = useState(existing);
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const [linkedCase, setLinkedCase] = useState<RequestCase | null>(existing ? existing.linkedCase : forCase);
  const [equipment, setEquipment] = useState<ChosenEquipment | null>(existing ? existing.asset : forAsset);
  const form = useForm<RequestValues>({
    resolver: zodResolver(requestSchema(t, today, choosesDepartment, existing?.neededBy ?? null)),
    defaultValues: requestFormValues(existing, {
      departmentId: membership.departmentId,
      caseId: forCase?.id,
      assetId: forAsset?.id,
    }),
  });
  const { errors, isDirty } = form.formState;
  const rows = useFieldArray({ control: form.control, name: "items" });
  const typed = useWatch({ control: form.control, name: "items" }) ?? [];
  const lines = typed.map((row) => ({
    quantity: numberOrNull(readQuantity(row.quantity)),
    unitPrice: numberOrNull(readMoney(row.price)),
  }));

  // Somebody placed in no department, who may not choose one either, has nobody to ask.
  const nobodyToAsk = !choosesDepartment && !current && !membership.departmentId;

  function chooseEquipment(next: ChosenEquipment | null) {
    setEquipment(next);
    form.setValue("assetId", next?.id ?? "", { shouldDirty: true });
    form.clearErrors("assetId");
  }

  function takeOffCase() {
    setLinkedCase(null);
    form.setValue("caseId", "", { shouldDirty: true });
  }

  async function loadLatest() {
    if (!current) {
      return;
    }
    const latest = await fetchProcurementRequest(institutionId, current.id);
    setCurrent(latest);
    setLinkedCase(latest.linkedCase);
    setEquipment(latest.asset);
    form.reset(requestFormValues(latest));
    setStale(false);
  }

  function failed(error: unknown) {
    if (isApiError(error, "procurement.stale-version")) {
      setStale(true);
      return;
    }
    const at = (field: keyof RequestValues) =>
      form.setError(field, { type: "server", message: describeError(error, t) }, { shouldFocus: true });
    if (isApiError(error, "procurement.needed-by-in-past")) {
      at("neededBy");
      return;
    }
    if (
      isApiError(error) &&
      (error.code.startsWith("department.") || error.code.startsWith("procurement.department-")) &&
      choosesDepartment
    ) {
      at("departmentId");
      return;
    }
    if (isApiError(error) && error.code.startsWith("asset.")) {
      // The chosen equipment cannot be named after all: say so where it was chosen.
      form.setError("assetId", { type: "server", message: describeError(error, t) });
      return;
    }
    setFormError(applyServerErrors(error, form.setError, REQUEST_FIELDS, t));
  }

  function submit(values: RequestValues) {
    setFormError(null);
    setStale(false);
    if (nobodyToAsk) {
      setFormError(f.noDepartment);
      return;
    }
    const details = requestDetails(values);
    if (current) {
      change.mutate(
        { ...details, id: current.id, version: current.version },
        { onSuccess: (saved) => onSaved(saved, false), onError: failed },
      );
      return;
    }
    draft.mutate(details, { onSuccess: (saved) => onSaved(saved, true), onError: failed });
  }

  const listed = departments.data?.content ?? [];
  const fromRegister = can("institution.asset.view");

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={current ? fill(f.editTitle, { number: current.requestNumber }) : f.writeTitle}
      description={current ? f.editBody : f.writeBody}
      dirty={isDirty}
      busy={draft.isPending || change.isPending}
      error={formError}
      notice={stale ? <StaleNotice onLoadLatest={loadLatest} /> : null}
      submitLabel={current ? f.submitEdit : f.submitWrite}
      busyLabel={current ? undefined : f.submittingWrite}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        {nobodyToAsk && <Notice tone="warning">{f.noDepartment}</Notice>}

        {linkedCase && (
          <div
            className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-primary/40 bg-primary/5 p-3"
            data-testid="request-case"
          >
            <div className="min-w-0">
              <p className="text-xs text-muted-foreground">{f.fromCase}</p>
              <p className="text-sm font-medium break-words">
                <span className="font-mono">{linkedCase.caseNumber}</span>
                <span aria-hidden="true"> · </span>
                {linkedCase.title}
              </p>
            </div>
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="h-8"
              aria-label={fill(f.takeOffNamed, { case: linkedCase.caseNumber })}
              onClick={takeOffCase}
            >
              {f.takeOff}
            </Button>
          </div>
        )}

        <TextField
          label={f.title}
          placeholder={f.titlePlaceholder}
          autoComplete="off"
          maxLength={TITLE_MAX}
          error={errors.title?.message}
          {...form.register("title")}
        />

        <RadioCards
          legend={f.kind}
          columns={2}
          options={PROCUREMENT_KINDS.map((kind) => ({
            value: kind,
            label: t.procurementKinds[kind],
            hint: f.kindHint[kind],
          }))}
          registration={form.register("kind")}
          error={errors.kind?.message}
        />

        <TextareaField
          label={f.justification}
          placeholder={f.justificationPlaceholder}
          hint={f.justificationHint}
          rows={4}
          maxLength={JUSTIFICATION_MAX}
          error={errors.justification?.message}
          {...form.register("justification")}
        />

        {choosesDepartment ? (
          <LaterSelect
            control={form.control}
            name="departmentId"
            label={f.department}
            hint={f.departmentHint}
            placeholder={f.departmentPlaceholder}
            choices={listed.map((choice) => ({ value: choice.id, label: choice.name }))}
            loading={departments.isPending}
            // A department that has gone out of use since stays on the draft that names it.
            keep={
              current?.department
                ? {
                    value: current.department.id,
                    label: listed.some((choice) => choice.id === current.department?.id)
                      ? current.department.name
                      : fill(f.departmentNoLonger, { name: current.department.name }),
                  }
                : null
            }
          />
        ) : (
          !nobodyToAsk && (
            <p className="text-sm leading-relaxed text-muted-foreground" data-testid="request-own-department">
              {current?.department ? `${current.department.name}. ` : ""}
              {f.ownDepartment}
            </p>
          )
        )}

        <FieldSet aria-describedby={`${id}-items-hint ${id}-items-error`} data-testid="request-items">
          <FieldLegend variant="label">{f.items}</FieldLegend>
          <p id={`${id}-items-hint`} className="-mt-1.5 text-sm text-muted-foreground">
            {f.itemsHint}
          </p>
          <ol className="space-y-3">
            {rows.fields.map((row, index) => {
              const rowErrors = errors.items?.[index];
              const comesTo = lineTotal(lines[index]?.quantity ?? null, lines[index]?.unitPrice ?? null);
              return (
                <li key={row.id}>
                  <fieldset className="space-y-3 rounded-lg border bg-card p-3" data-testid="request-item">
                    <legend className="sr-only">{fill(f.row, { number: index + 1 })}</legend>
                    <div className="flex items-center justify-between gap-3">
                      <p aria-hidden="true" className="text-xs font-medium text-muted-foreground">
                        {fill(f.row, { number: index + 1 })}
                      </p>
                      {rows.fields.length > 1 && (
                        <Button
                          type="button"
                          variant="ghost"
                          size="sm"
                          className="-my-1 h-8 text-muted-foreground"
                          aria-label={fill(f.removeItemNamed, { number: index + 1 })}
                          onClick={() => rows.remove(index)}
                        >
                          <Trash2 aria-hidden="true" />
                          {f.removeItem}
                        </Button>
                      )}
                    </div>
                    <TextField
                      label={f.itemWhat}
                      placeholder={index === 0 ? f.itemWhatPlaceholder : undefined}
                      autoComplete="off"
                      maxLength={ITEM_MAX}
                      error={rowErrors?.description?.message}
                      {...form.register(`items.${index}.description`)}
                    />
                    <div className="grid gap-3 sm:grid-cols-[7rem_minmax(0,1fr)]">
                      <TextField
                        label={f.itemQuantity}
                        inputMode="numeric"
                        autoComplete="off"
                        maxLength={9}
                        error={rowErrors?.quantity?.message}
                        {...form.register(`items.${index}.quantity`)}
                      />
                      <TextField
                        label={f.itemPrice}
                        inputMode="decimal"
                        autoComplete="off"
                        maxLength={20}
                        error={rowErrors?.price?.message}
                        {...form.register(`items.${index}.price`)}
                      />
                    </div>
                    {comesTo !== null && (
                      <p className="text-sm text-muted-foreground tabular-nums" data-testid="request-item-total">
                        {fill(f.itemComesTo, { amount: formatRupees(comesTo) })}
                      </p>
                    )}
                  </fieldset>
                </li>
              );
            })}
          </ol>
          <div className="flex flex-wrap items-center justify-between gap-3">
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="h-9"
              disabled={rows.fields.length >= ITEMS_MAX}
              onClick={() => rows.append({ ...EMPTY_ROW }, { focusName: `items.${rows.fields.length}.description` })}
            >
              <Plus aria-hidden="true" />
              {f.addItem}
            </Button>
            <p className="text-sm" aria-live="polite">
              <span className="text-muted-foreground">{f.total}: </span>
              <span className="font-semibold tabular-nums" data-testid="request-total">
                {formatRupees(itemsTotal(lines))}
              </span>
            </p>
          </div>
          <FieldError
            id={`${id}-items-error`}
            errors={errors.items?.message ? [{ message: errors.items.message }] : undefined}
          />
        </FieldSet>

        <TextField
          type="date"
          label={f.neededBy}
          optional
          hint={f.neededByHint}
          min={today}
          error={errors.neededBy?.message}
          className="w-full sm:w-56"
          {...form.register("neededBy")}
        />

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
            <EquipmentPicker chosen={equipment} onChoose={chooseEquipment} offerOwn={false} />
            <FieldError
              id={`${id}-asset-error`}
              errors={errors.assetId ? [{ message: errors.assetId.message }] : undefined}
            />
          </FieldSet>
        )}
      </FieldGroup>
    </FormSheet>
  );
}
