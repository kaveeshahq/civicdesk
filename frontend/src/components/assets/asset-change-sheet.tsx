"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { TextareaField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { LaterSelect } from "@/components/forms/later-select";
import { RadioCards } from "@/components/forms/radio-cards";
import { Notice } from "@/components/notice";
import { FieldGroup } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Asset } from "@/lib/api/types";
import {
  assetChange,
  CHANGE_FIELDS,
  changeSchema,
  NOTE_MAX,
  type ChangeKind,
  type ChangeValues,
} from "@/lib/assets/asset-schema";
import { useChangeAsset } from "@/lib/assets/queries";
import { ASSET_CONDITIONS, OPEN_STATUSES, statusBlocked } from "@/lib/assets/rules";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { CHOICES_LIMIT, useUnitChoices } from "@/lib/structure/queries";

/**
 * The three small changes to an asset, which all ask the same: one answer and a remark.
 * Where it is kept now, what it is used for, or the state it was found in.
 */
export function AssetChangeSheet({
  open,
  onClose,
  kind,
  asset,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  kind: ChangeKind;
  asset: Asset;
  /** `value` is the new answer in words, for saying what was done. */
  onSaved: (saved: Asset, value: string) => void;
}) {
  const t = useT();
  const c = t.assets.change[kind];
  const { institutionId } = useWorkspace();
  const change = useChangeAsset(institutionId, asset.id);
  const locations = useUnitChoices(institutionId, "locations", open && kind === "location");

  // As it was when the panel opened: the answer on screen must not move while it slides shut.
  const [before] = useState(() => asset);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ChangeValues>({
    resolver: zodResolver(changeSchema(t, kind)),
    defaultValues: {
      value: kind === "status" ? before.status : kind === "condition" ? before.condition : "",
      note: "",
    },
  });
  const { errors, isDirty } = form.formState;

  // An asset that is away can be said to be back where it belongs; one that is there cannot be moved there.
  const places = (locations.data?.content ?? []).filter((choice) => before.away !== null || choice.id !== before.location?.id);

  function inWords(value: string): string {
    if (kind === "location") {
      return places.find((choice) => choice.id === value)?.name ?? "";
    }
    return (kind === "status" ? t.assetStatus[value] : t.assetConditions[value]) ?? value;
  }

  function submit(values: ChangeValues) {
    setFormError(null);
    const unchanged =
      (kind === "status" && values.value === before.status) || (kind === "condition" && values.value === before.condition);
    if (unchanged) {
      form.setError("value", { type: "custom", message: t.assets.unchanged }, { shouldFocus: true });
      return;
    }
    change.mutate(assetChange(kind, values), {
      onSuccess: (saved) => onSaved(saved, inWords(values.value)),
      onError: (error) => {
        if (
          isApiError(error, "asset.assigned") ||
          isApiError(error, "location.inactive") ||
          isApiError(error, "location.not-found")
        ) {
          form.setError("value", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
          return;
        }
        setFormError(applyServerErrors(error, form.setError, CHANGE_FIELDS, t));
      },
    });
  }

  const holder = before.assignment?.holder?.name ?? before.assignment?.department?.name ?? "";

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(c.title, { number: asset.assetNumber })}
      description={c.body}
      dirty={isDirty}
      busy={change.isPending}
      error={formError}
      submitLabel={c.submit}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        {kind === "location" && before.away && (
          <Notice>{fill(c.awayBody, { reference: before.away.reference })}</Notice>
        )}
        {kind === "location" && (
          <LaterSelect
            control={form.control}
            name="value"
            label={c.label}
            placeholder={c.placeholder}
            hint={
              (locations.data?.page.totalElements ?? 0) > CHOICES_LIMIT
                ? fill(t.members.form.tooManyUnits, { count: CHOICES_LIMIT })
                : undefined
            }
            choices={places.map((choice) => ({ value: choice.id, label: choice.name }))}
            loading={locations.isPending}
          />
        )}
        {kind === "status" && (
          <RadioCards
            legend={c.label}
            options={OPEN_STATUSES.map((status) => ({
              value: status,
              label: t.assetStatus[status],
              hint: t.assets.statusHints[status],
              blocked: statusBlocked(before, status) ? fill(t.assets.heldNotInStore, { holder }) : undefined,
            }))}
            registration={form.register("value")}
            error={errors.value?.message}
          />
        )}
        {kind === "condition" && (
          <RadioCards
            legend={c.label}
            options={ASSET_CONDITIONS.map((condition) => ({ value: condition, label: t.assetConditions[condition] }))}
            registration={form.register("value")}
            error={errors.value?.message}
            columns={2}
          />
        )}
        <TextareaField
          label={c.note}
          optional
          hint={t.assets.noteHint}
          rows={2}
          maxLength={NOTE_MAX}
          error={errors.note?.message}
          {...form.register("note")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
