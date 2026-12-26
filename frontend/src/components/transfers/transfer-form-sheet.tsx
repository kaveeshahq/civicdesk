"use client";

import { useId, useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { Controller, useForm, useWatch, type UseFormReturn } from "react-hook-form";

import { EquipmentPicker, type ChosenEquipment } from "@/components/cases/equipment-picker";
import { SelectField, TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { StaleNotice } from "@/components/forms/stale-notice";
import { Notice } from "@/components/notice";
import { FieldError, FieldGroup, FieldLegend, FieldSet } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Transfer, TransferPlace } from "@/lib/api/types";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { CHOICES_LIMIT, useUnitChoices } from "@/lib/structure/queries";
import { fetchTransfer, useCorrectTransfer, useRequestTransfer } from "@/lib/transfers/queries";
import { hasLeft, routeFixed } from "@/lib/transfers/rules";
import {
  ACCESSORIES_MAX,
  IDENTIFIER_MAX,
  ITEM_MAX,
  PLACE_KINDS,
  PLACE_MAX,
  REASON_MAX,
  TRANSFER_FIELDS,
  transferDetails,
  transferFormValues,
  transferSchema,
  type TransferStart,
  type TransferValues,
} from "@/lib/transfers/transfer-schema";

/** The case a new transfer is asked for, and what the case already says about its equipment. */
export interface TransferForCase {
  id: string;
  caseNumber: string;
  equipment: ChosenEquipment | null;
  start: TransferStart;
}

/** The asset a new transfer is asked for from its own page: what it is, and where it is kept. */
export interface TransferForAsset {
  equipment: ChosenEquipment;
  start: TransferStart;
}

/**
 * Asks for a transfer, or corrects one. It asks for what a handover note says: the item,
 * what goes with it, why, and from where to where. What can no longer be changed is shown
 * with the reason, not hidden.
 */
export function TransferFormSheet({
  open,
  onClose,
  existing,
  forCase = null,
  forAsset = null,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  /** The transfer to correct, or null to ask for a new one. */
  existing: Transfer | null;
  forCase?: TransferForCase | null;
  forAsset?: TransferForAsset | null;
  onSaved: (saved: Transfer, requested: boolean) => void;
}) {
  const t = useT();
  const f = t.transfers.form;
  const id = useId();
  const { institutionId, can } = useWorkspace();
  const request = useRequestTransfer(institutionId);
  const correct = useCorrectTransfer(institutionId);
  const locations = useUnitChoices(institutionId, "locations", open);

  const [current, setCurrent] = useState(existing);
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const [equipment, setEquipment] = useState<ChosenEquipment | null>(
    existing ? chosenFrom(existing) : (forCase?.equipment ?? forAsset?.equipment ?? null),
  );
  const fixed = current ? routeFixed(current) : null;
  // Once the item has left the register follows its asset; a return carries the asset it came with.
  const assetFixed = current !== null && (current.returnOf !== null || hasLeft(current.status));
  const form = useForm<TransferValues>({
    resolver: zodResolver(transferSchema(t, fixed === null)),
    defaultValues: transferFormValues(existing, forCase?.start ?? forAsset?.start),
  });
  const { errors, isDirty } = form.formState;

  function choose(next: ChosenEquipment | null) {
    setEquipment(next);
    form.setValue("assetId", next?.id ?? "", { shouldDirty: true });
    // With an asset the register's own words are used; without one the person writes their own.
    form.setValue("itemDescription", next ? (next.description ?? next.assetNumber) : "", { shouldDirty: true });
    form.setValue("itemIdentifier", "", { shouldDirty: true });
    form.clearErrors(["assetId", "itemDescription"]);
  }

  async function loadLatest() {
    if (!current) {
      return;
    }
    const latest = await fetchTransfer(institutionId, current.id);
    setCurrent(latest);
    setEquipment(chosenFrom(latest));
    form.reset(transferFormValues(latest));
    setStale(false);
  }

  function failed(error: unknown) {
    if (isApiError(error, "transfer.stale-version")) {
      setStale(true);
      return;
    }
    const at = (field: keyof TransferValues) =>
      form.setError(field, { type: "server", message: describeError(error, t) }, { shouldFocus: true });
    if (isApiError(error, "transfer.both-outside")) {
      at("toKind");
      return;
    }
    if (isApiError(error, "transfer.same-place")) {
      at("toLocationId");
      return;
    }
    if (isApiError(error, "transfer.item-required")) {
      at("itemDescription");
      return;
    }
    if (isApiError(error) && error.code.startsWith("asset.")) {
      // The chosen asset cannot be named after all: say so where it was chosen.
      form.setError("assetId", { type: "server", message: describeError(error, t) });
      return;
    }
    setFormError(applyServerErrors(error, form.setError, TRANSFER_FIELDS, t));
  }

  function submit(values: TransferValues) {
    setFormError(null);
    setStale(false);
    if (current) {
      const details = transferDetails(values, fixed ? { from: current.from, to: current.to } : null);
      correct.mutate(
        { ...details, id: current.id, version: current.version },
        { onSuccess: (saved) => onSaved(saved, false), onError: failed },
      );
      return;
    }
    request.mutate(
      { ...transferDetails(values), caseId: forCase?.id ?? null },
      { onSuccess: (saved) => onSaved(saved, true), onError: failed },
    );
  }

  const fromRegister = can("institution.asset.view");
  const listed = locations.data?.content ?? [];
  const tooMany = (locations.data?.page.totalElements ?? 0) > CHOICES_LIMIT;

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={current ? fill(f.editTitle, { number: current.transferNumber }) : f.requestTitle}
      description={current ? f.editBody : f.requestBody}
      dirty={isDirty}
      busy={request.isPending || correct.isPending}
      error={formError}
      notice={stale ? <StaleNotice onLoadLatest={loadLatest} /> : null}
      submitLabel={current ? f.submitEdit : f.submitRequest}
      busyLabel={current ? undefined : f.submittingRequest}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        {forCase && !current && <Notice>{fill(f.requestForCase, { number: forCase.caseNumber })}</Notice>}

        <FieldSet aria-describedby={`${id}-item-hint ${id}-item-error`}>
          <FieldLegend variant="label">{f.item}</FieldLegend>
          <p id={`${id}-item-hint`} className="-mt-1.5 text-sm text-muted-foreground">
            {assetFixed
              ? current?.returnOf
                ? f.assetOfReturn
                : equipment
                  ? f.assetFixed
                  : f.assetNoLonger
              : f.itemHint}
          </p>
          {fromRegister && <EquipmentPicker chosen={equipment} onChoose={choose} offerOwn={false} locked={assetFixed} />}
          <FieldError
            id={`${id}-item-error`}
            errors={errors.assetId ? [{ message: errors.assetId.message }] : undefined}
          />
          {/* An asset the person may not look up in the register is still named by the transfer. */}
          {equipment !== null && !fromRegister && (
            <p className="text-sm font-medium break-words">
              <span className="font-mono">{equipment.assetNumber}</span>
              {equipment.description && (
                <>
                  <span aria-hidden="true"> · </span>
                  {equipment.description}
                </>
              )}
            </p>
          )}
          {equipment === null && (
            <FieldGroup className="gap-4">
              <TextField
                label={f.itemDescription}
                placeholder={f.itemDescriptionPlaceholder}
                autoComplete="off"
                maxLength={ITEM_MAX}
                error={errors.itemDescription?.message}
                {...form.register("itemDescription")}
              />
              <TextField
                label={f.itemIdentifier}
                optional
                hint={f.itemIdentifierHint}
                autoComplete="off"
                spellCheck={false}
                maxLength={IDENTIFIER_MAX}
                error={errors.itemIdentifier?.message}
                {...form.register("itemIdentifier")}
              />
            </FieldGroup>
          )}
        </FieldSet>

        <TextField
          label={f.accessories}
          optional
          placeholder={f.accessoriesPlaceholder}
          hint={f.accessoriesHint}
          autoComplete="off"
          maxLength={ACCESSORIES_MAX}
          error={errors.accessories?.message}
          {...form.register("accessories")}
        />
        <TextareaField
          label={f.reason}
          placeholder={f.reasonPlaceholder}
          rows={3}
          maxLength={REASON_MAX}
          error={errors.reason?.message}
          {...form.register("reason")}
        />

        {fixed && current ? (
          <div className="space-y-2" data-testid="route-fixed">
            <p className="text-sm font-medium">{f.journey}</p>
            <div className="rounded-lg border bg-muted/40 px-3 py-2.5">
              <p className="text-sm font-medium break-words">
                {fill(t.transfers.route, { from: current.from.name, to: current.to.name })}
              </p>
              <p className="text-sm leading-relaxed text-muted-foreground">
                {fixed === "return" ? f.routeOfReturn : f.routeFixed}
              </p>
            </div>
          </div>
        ) : (
          <>
            <End end="from" legend={f.from} form={form} locations={listed} keep={current?.from ?? null} tooMany={tooMany} loading={locations.isPending} />
            <End end="to" legend={f.to} form={form} locations={listed} keep={current?.to ?? null} tooMany={tooMany} loading={locations.isPending} />
            <p className="-mt-2 text-sm leading-relaxed text-muted-foreground">{f.journeyHint}</p>
          </>
        )}
      </FieldGroup>
    </FormSheet>
  );
}

function chosenFrom(existing: Transfer): ChosenEquipment | null {
  return existing.asset
    ? { id: existing.asset.id, assetNumber: existing.asset.assetNumber, description: existing.itemDescription }
    : null;
}

/**
 * One end of the journey: one of the institution's locations, or an outside place in words.
 * Only the field that fits the choice is shown.
 */
function End({
  end,
  legend,
  form,
  locations,
  keep,
  tooMany,
  loading,
}: {
  end: "from" | "to";
  legend: string;
  form: UseFormReturn<TransferValues>;
  locations: readonly { id: string; name: string }[];
  /** Where the transfer says it is now. Offered even if it is no longer in use, so correcting does not move it. */
  keep: TransferPlace | null;
  tooMany: boolean;
  /** The locations are still on their way. */
  loading: boolean;
}) {
  const t = useT();
  const f = t.transfers.form;
  const id = useId();
  const kind = useWatch({ control: form.control, name: `${end}Kind` });
  const { errors } = form.formState;
  const kindError = errors[`${end}Kind`]?.message;
  const keepExtra = keep?.locationId && !locations.some((choice) => choice.id === keep.locationId) ? keep : null;

  return (
    <FieldSet aria-describedby={kindError ? `${id}-kind-error` : undefined} data-testid={`end-${end}`}>
      <FieldLegend variant="label">{legend}</FieldLegend>
      <div className="grid gap-2 sm:grid-cols-2">
        {PLACE_KINDS.map((option) => (
          <label
            key={option}
            className="flex cursor-pointer items-center gap-2.5 rounded-lg border bg-card px-3 py-2.5 text-sm font-medium has-checked:border-primary/50 has-checked:bg-primary/5 has-[:focus-visible]:ring-3 has-[:focus-visible]:ring-ring/50"
          >
            <input
              type="radio"
              value={option}
              className="size-4 shrink-0 accent-primary outline-none"
              {...form.register(`${end}Kind`)}
            />
            {f.kind[option]}
          </label>
        ))}
      </div>
      <FieldError id={`${id}-kind-error`} errors={kindError ? [{ message: kindError }] : undefined} />
      {kind === "OUTSIDE" ? (
        <TextField
          label={f.place}
          placeholder={f.placePlaceholder}
          hint={f.placeHint}
          autoComplete="off"
          maxLength={PLACE_MAX}
          error={errors[`${end}Place`]?.message}
          {...form.register(`${end}Place`)}
        />
      ) : (
        // The locations arrive after the form is on screen. Held by the form, not by the
        // browser, the choice stays what it was instead of jumping to the first one listed.
        <Controller
          control={form.control}
          name={`${end}LocationId`}
          render={({ field, fieldState }) => (
            <SelectField
              label={f.location}
              hint={tooMany ? fill(t.members.form.tooManyUnits, { count: CHOICES_LIMIT }) : undefined}
              error={fieldState.error?.message}
              name={field.name}
              ref={field.ref}
              value={field.value ?? ""}
              onChange={field.onChange}
              onBlur={field.onBlur}
            >
              <option value="" disabled>
                {f.locationPlaceholder}
              </option>
              {keepExtra && <option value={keepExtra.locationId ?? ""}>{keepExtra.name}</option>}
              {/* Until the list is here, the chosen one is still an answer the box can show. */}
              {loading && field.value && !keepExtra && (
                <option value={field.value}>{t.app.loading}</option>
              )}
              {locations.map((choice) => (
                <option key={choice.id} value={choice.id}>
                  {choice.name}
                </option>
              ))}
            </SelectField>
          )}
        />
      )}
    </FieldSet>
  );
}
