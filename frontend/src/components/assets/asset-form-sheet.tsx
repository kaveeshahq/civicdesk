"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { SelectField, TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { LaterSelect } from "@/components/forms/later-select";
import { StaleNotice } from "@/components/forms/stale-notice";
import { FieldGroup, FieldLegend, FieldSet } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Asset } from "@/lib/api/types";
import {
  ASSET_FIELDS,
  assetDetails,
  assetFormValues,
  assetSchema,
  DESCRIPTION_MAX,
  newAsset,
  nextAssetValues,
  NOTES_MAX,
  NUMBER_MAX,
  REFERENCE_MAX,
  SUPPLIER_MAX,
  type AssetValues,
} from "@/lib/assets/asset-schema";
import { fetchAsset, useCorrectAsset, useRegisterAsset } from "@/lib/assets/queries";
import { ASSET_CATEGORIES, ASSET_CONDITIONS } from "@/lib/assets/rules";
import { todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { CHOICES_LIMIT, useUnitChoices } from "@/lib/structure/queries";

/**
 * Enters a piece of equipment in the register, or corrects its entry. Entering asks for
 * three things; the numbers on it and how it was bought can be filled in now or later.
 */
export function AssetFormSheet({
  open,
  onClose,
  existing,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  /** The asset to correct, or null to enter a new one. */
  existing: Asset | null;
  /** `another` says the form stays open, ready for the next piece of the same delivery. */
  onSaved: (saved: Asset, another: boolean) => void;
}) {
  const t = useT();
  const f = t.assets.form;
  const { institutionId } = useWorkspace();
  const register = useRegisterAsset(institutionId);
  const correct = useCorrectAsset(institutionId);
  const entering = existing === null;
  const locations = useUnitChoices(institutionId, "locations", open && entering);

  const [today] = useState(() => todayAsDay());
  const [current, setCurrent] = useState(existing);
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const [another, setAnother] = useState(false);
  const form = useForm<AssetValues>({
    resolver: zodResolver(assetSchema(t, today, entering)),
    defaultValues: assetFormValues(existing),
  });
  const { errors, isDirty } = form.formState;

  async function loadLatest() {
    if (!current) {
      return;
    }
    const latest = await fetchAsset(institutionId, current.id);
    setCurrent(latest);
    form.reset(assetFormValues(latest));
    setStale(false);
  }

  function failed(error: unknown) {
    if (isApiError(error, "asset.stale-version")) {
      setStale(true);
      return;
    }
    const at = (field: keyof AssetValues, message = describeError(error, t)) =>
      form.setError(field, { type: "server", message }, { shouldFocus: true });
    if (isApiError(error, "asset.inventory-number-taken")) {
      at("inventoryNumber", f.inventoryTaken);
      return;
    }
    if (isApiError(error, "asset.date-in-future")) {
      at("purchasedOn", f.purchasedInFuture);
      return;
    }
    if (isApiError(error, "asset.warranty-before-purchase")) {
      at("warrantyUntil", f.warrantyBeforePurchase);
      return;
    }
    if (isApiError(error, "location.inactive") || isApiError(error, "location.not-found")) {
      at("locationId");
      return;
    }
    setFormError(applyServerErrors(error, form.setError, ASSET_FIELDS, t));
  }

  function submit(values: AssetValues) {
    setFormError(null);
    setStale(false);
    if (current) {
      correct.mutate(
        { ...assetDetails(values), id: current.id, version: current.version },
        { onSuccess: (saved) => onSaved(saved, false), onError: failed },
      );
      return;
    }
    register.mutate(newAsset(values), {
      onSuccess: (saved) => {
        if (another) {
          // What the pieces of one delivery share stays; what tells them apart starts empty.
          form.reset(nextAssetValues(values));
          setTimeout(() => form.setFocus("description"), 0);
        }
        onSaved(saved, another);
      },
      onError: failed,
    });
  }

  const listed = locations.data?.content ?? [];
  const tooMany = (locations.data?.page.totalElements ?? 0) > CHOICES_LIMIT;

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={current ? fill(f.editTitle, { number: current.assetNumber }) : f.enterTitle}
      description={current ? f.editBody : f.enterBody}
      dirty={isDirty}
      busy={register.isPending || correct.isPending}
      error={formError}
      notice={stale ? <StaleNotice onLoadLatest={loadLatest} /> : null}
      submitLabel={current ? f.submitEdit : f.submitEnter}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <SelectField label={f.category} error={errors.category?.message} {...form.register("category")}>
          <option value="" disabled>
            {f.categoryPlaceholder}
          </option>
          {ASSET_CATEGORIES.map((category) => (
            <option key={category} value={category}>
              {t.assetCategories[category]}
            </option>
          ))}
        </SelectField>
        <TextField
          label={f.description}
          placeholder={f.descriptionPlaceholder}
          autoComplete="off"
          maxLength={DESCRIPTION_MAX}
          error={errors.description?.message}
          {...form.register("description")}
        />
        {entering && (
          <>
            <LaterSelect
              control={form.control}
              name="locationId"
              label={f.location}
              hint={tooMany ? fill(t.members.form.tooManyUnits, { count: CHOICES_LIMIT }) : f.locationHint}
              placeholder={f.locationPlaceholder}
              choices={listed.map((choice) => ({ value: choice.id, label: choice.name }))}
              loading={locations.isPending}
            />
            <SelectField label={f.condition} error={errors.condition?.message} {...form.register("condition")}>
              {ASSET_CONDITIONS.map((condition) => (
                <option key={condition} value={condition}>
                  {t.assetConditions[condition]}
                </option>
              ))}
            </SelectField>
          </>
        )}

        <FieldSet>
          <FieldLegend variant="label">{f.numbers}</FieldLegend>
          <FieldGroup className="gap-4">
            <TextField
              label={f.inventoryNumber}
              optional
              hint={f.inventoryHint}
              autoComplete="off"
              spellCheck={false}
              maxLength={NUMBER_MAX}
              error={errors.inventoryNumber?.message}
              {...form.register("inventoryNumber")}
            />
            <TextField
              label={f.serialNumber}
              optional
              hint={f.serialHint}
              autoComplete="off"
              spellCheck={false}
              maxLength={NUMBER_MAX}
              error={errors.serialNumber?.message}
              {...form.register("serialNumber")}
            />
          </FieldGroup>
        </FieldSet>

        <FieldSet>
          <FieldLegend variant="label">{f.purchase}</FieldLegend>
          <p className="-mt-1.5 text-sm text-muted-foreground">{f.purchaseBody}</p>
          <FieldGroup className="gap-4">
            <TextField
              label={f.purchasedOn}
              optional
              type="date"
              max={today}
              error={errors.purchasedOn?.message}
              {...form.register("purchasedOn")}
            />
            <TextField
              label={f.supplier}
              optional
              autoComplete="off"
              maxLength={SUPPLIER_MAX}
              error={errors.supplier?.message}
              {...form.register("supplier")}
            />
            <TextField
              label={f.purchaseCost}
              optional
              inputMode="decimal"
              placeholder={f.costPlaceholder}
              autoComplete="off"
              maxLength={20}
              error={errors.purchaseCost?.message}
              {...form.register("purchaseCost")}
            />
            <TextField
              label={f.purchaseReference}
              optional
              autoComplete="off"
              spellCheck={false}
              maxLength={REFERENCE_MAX}
              error={errors.purchaseReference?.message}
              {...form.register("purchaseReference")}
            />
            <TextField
              label={f.warrantyUntil}
              optional
              type="date"
              hint={f.warrantyHint}
              error={errors.warrantyUntil?.message}
              {...form.register("warrantyUntil")}
            />
            <TextareaField
              label={f.notes}
              optional
              rows={3}
              maxLength={NOTES_MAX}
              error={errors.notes?.message}
              {...form.register("notes")}
            />
          </FieldGroup>
        </FieldSet>

        {entering && (
          <label className="flex cursor-pointer items-start gap-2.5 rounded-lg border bg-card px-3 py-2.5 text-sm has-checked:border-primary/50 has-checked:bg-primary/5 has-[:focus-visible]:ring-3 has-[:focus-visible]:ring-ring/50">
            <input
              type="checkbox"
              className="mt-0.5 size-4 shrink-0 accent-primary outline-none"
              checked={another}
              onChange={(event) => setAnother(event.target.checked)}
            />
            <span className="min-w-0">
              <span className="block font-medium">{f.another}</span>
              <span className="block leading-relaxed text-muted-foreground">{f.anotherHint}</span>
            </span>
          </label>
        )}
      </FieldGroup>
    </FormSheet>
  );
}
