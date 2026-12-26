"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { SelectField, TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { LaterSelect } from "@/components/forms/later-select";
import { FieldGroup } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { ProcurementItem, ProcurementRequest, RegisteredAsset } from "@/lib/api/types";
import { ASSET_CATEGORIES } from "@/lib/assets/rules";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useRegisterArrived } from "@/lib/procurement/queries";
import {
  ASSET_DESCRIPTION_MAX,
  ASSET_NOTES_MAX,
  ASSET_NUMBER_MAX,
  nextPieceValues,
  REGISTER_FIELDS,
  registerDetails,
  registerFormValues,
  registerSchema,
  type RegisterValues,
} from "@/lib/procurement/schema";
import { CHOICES_LIMIT, useUnitChoices } from "@/lib/structure/queries";

/**
 * Enters one piece of what arrived in the asset register, as bought under one line of the
 * request. The supplier, the day it arrived and the order number come from the request, so
 * only what the register cannot know is asked: what kind it is, where it is kept, and the
 * numbers on it. Ticking "the next piece" keeps the form open for the rest of the line.
 */
export function RegisterAssetSheet({
  open,
  onClose,
  item,
  line,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  item: ProcurementRequest;
  /** The line as it was when the form opened. */
  line: ProcurementItem;
  /** `another` says the form stays open, ready for the next piece of the same line. */
  onSaved: (saved: RegisteredAsset, another: boolean) => void;
}) {
  const t = useT();
  const r = t.procurement.register;
  const { institutionId } = useWorkspace();
  const register = useRegisterArrived(institutionId, item.id);
  const locations = useUnitChoices(institutionId, "locations", open);

  const [formError, setFormError] = useState<string | null>(null);
  // Counted here, so the form knows which piece it is on while it stays open.
  const [entered, setEntered] = useState(line.registeredCount);
  const [another, setAnother] = useState(false);
  const form = useForm<RegisterValues>({
    resolver: zodResolver(registerSchema(t)),
    defaultValues: registerFormValues(line),
  });
  const { errors, isDirty } = form.formState;
  const left = line.quantity - entered;

  function failed(error: unknown) {
    const at = (field: keyof RegisterValues, message = describeError(error, t)) =>
      form.setError(field, { type: "server", message }, { shouldFocus: true });
    if (isApiError(error, "asset.inventory-number-taken")) {
      at("inventoryNumber", r.inventoryTaken);
      return;
    }
    if (isApiError(error, "location.inactive") || isApiError(error, "location.not-found")) {
      at("locationId");
      return;
    }
    setFormError(applyServerErrors(error, form.setError, REGISTER_FIELDS, t));
  }

  function submit(values: RegisterValues) {
    setFormError(null);
    register.mutate(registerDetails(line.lineNumber, values), {
      onSuccess: (saved) => {
        const stays = another && left > 1;
        if (stays) {
          setEntered(entered + 1);
          form.reset(nextPieceValues(values));
          setTimeout(() => form.setFocus("serialNumber"), 0);
        }
        onSaved(saved, stays);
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
      title={r.title}
      description={fill(r.body, {
        piece: Math.min(entered + 1, line.quantity),
        quantity: line.quantity,
        what: line.description,
      })}
      dirty={isDirty}
      busy={register.isPending}
      error={formError}
      submitLabel={r.submit}
      busyLabel={r.submitting}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <SelectField label={r.category} error={errors.category?.message} {...form.register("category")}>
          <option value="" disabled>
            {r.categoryPlaceholder}
          </option>
          {ASSET_CATEGORIES.map((category) => (
            <option key={category} value={category}>
              {t.assetCategories[category]}
            </option>
          ))}
        </SelectField>
        <TextField
          label={r.description}
          autoComplete="off"
          maxLength={ASSET_DESCRIPTION_MAX}
          error={errors.description?.message}
          {...form.register("description")}
        />
        <LaterSelect
          control={form.control}
          name="locationId"
          label={r.location}
          hint={tooMany ? fill(t.members.form.tooManyUnits, { count: CHOICES_LIMIT }) : r.locationHint}
          placeholder={r.locationPlaceholder}
          choices={listed.map((choice) => ({ value: choice.id, label: choice.name }))}
          loading={locations.isPending}
        />
        <TextField
          label={r.serialNumber}
          optional
          autoComplete="off"
          spellCheck={false}
          maxLength={ASSET_NUMBER_MAX}
          error={errors.serialNumber?.message}
          {...form.register("serialNumber")}
        />
        <TextField
          label={r.inventoryNumber}
          optional
          hint={r.inventoryHint}
          autoComplete="off"
          spellCheck={false}
          maxLength={ASSET_NUMBER_MAX}
          error={errors.inventoryNumber?.message}
          {...form.register("inventoryNumber")}
        />
        <TextField
          label={r.unitCost}
          optional
          hint={r.costHint}
          inputMode="decimal"
          autoComplete="off"
          maxLength={20}
          error={errors.unitCost?.message}
          className="w-full sm:w-56"
          {...form.register("unitCost")}
        />
        <TextField
          type="date"
          label={r.warrantyUntil}
          optional
          error={errors.warrantyUntil?.message}
          className="w-full sm:w-56"
          {...form.register("warrantyUntil")}
        />
        <TextareaField
          label={r.notes}
          optional
          rows={3}
          maxLength={ASSET_NOTES_MAX}
          error={errors.notes?.message}
          {...form.register("notes")}
        />

        {left > 1 && (
          <label className="flex cursor-pointer items-start gap-2.5 rounded-lg border bg-card px-3 py-2.5 text-sm has-checked:border-primary/50 has-checked:bg-primary/5 has-[:focus-visible]:ring-3 has-[:focus-visible]:ring-ring/50">
            <input
              type="checkbox"
              className="mt-0.5 size-4 shrink-0 accent-primary outline-none"
              checked={another}
              onChange={(event) => setAnother(event.target.checked)}
            />
            <span className="min-w-0">
              <span className="block font-medium">{r.another}</span>
              <span className="block leading-relaxed text-muted-foreground">{r.anotherHint}</span>
            </span>
          </label>
        )}
      </FieldGroup>
    </FormSheet>
  );
}
