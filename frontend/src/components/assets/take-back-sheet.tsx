"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { FieldGroup } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Asset } from "@/lib/api/types";
import { NOTE_MAX, TAKE_BACK_FIELDS, takeBackSchema, type TakeBackValues } from "@/lib/assets/asset-schema";
import { useTakeBackAsset } from "@/lib/assets/queries";
import { todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

/** Takes an asset back from whoever holds it: on which day, and anything worth noting. */
export function TakeBackSheet({
  open,
  onClose,
  asset,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  asset: Asset;
  onSaved: (saved: Asset) => void;
}) {
  const t = useT();
  const b = t.assets.takeBack;
  const { institutionId } = useWorkspace();
  const takeBack = useTakeBackAsset(institutionId, asset.id);

  // Decided when the panel opens: once saved nobody holds the asset, and the panel must not
  // lose the holder's name while it slides shut.
  const [before] = useState(() => asset.assignment);
  const [today] = useState(() => todayAsDay());
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<TakeBackValues>({
    resolver: zodResolver(takeBackSchema(t, today, before?.assignedOn ?? null)),
    defaultValues: { endedOn: today, note: "" },
  });
  const { errors, isDirty } = form.formState;

  function submit(values: TakeBackValues) {
    setFormError(null);
    takeBack.mutate(
      { endedOn: values.endedOn, note: values.note.trim() === "" ? null : values.note.trim() },
      {
        onSuccess: onSaved,
        onError: (error) => {
          if (isApiError(error, "asset.date-in-future") || isApiError(error, "asset.ended-before-assigned")) {
            form.setError("endedOn", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
            return;
          }
          setFormError(applyServerErrors(error, form.setError, TAKE_BACK_FIELDS, t));
        },
      },
    );
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(b.title, { number: asset.assetNumber })}
      description={fill(b.body, { holder: before?.holder?.name ?? before?.department?.name ?? "" })}
      dirty={isDirty}
      busy={takeBack.isPending}
      error={formError}
      submitLabel={b.submit}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextField
          label={b.endedOn}
          type="date"
          min={before?.assignedOn}
          max={today}
          error={errors.endedOn?.message}
          {...form.register("endedOn")}
        />
        <TextareaField
          label={b.note}
          optional
          hint={b.noteHint}
          rows={2}
          maxLength={NOTE_MAX}
          error={errors.note?.message}
          {...form.register("note")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
