"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { SelectField, TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { Notice } from "@/components/notice";
import { FieldGroup } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Asset } from "@/lib/api/types";
import {
  DISPOSE_FIELDS,
  disposeSchema,
  disposing,
  REASON_MAX,
  REFERENCE_MAX,
  type DisposeValues,
} from "@/lib/assets/asset-schema";
import { useDisposeAsset } from "@/lib/assets/queries";
import { DISPOSAL_METHODS } from "@/lib/assets/rules";
import { todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

/**
 * Records that an asset has left the institution for good. It asks for what an auditor will
 * ask for: when, how, why, and under which approval. It cannot be undone, and says so.
 */
export function DisposeSheet({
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
  const d = t.assets.dispose;
  const { institutionId } = useWorkspace();
  const dispose = useDisposeAsset(institutionId, asset.id);

  // As it was when the panel opened: once saved nobody holds the asset any more.
  const [before] = useState(() => asset);
  const [today] = useState(() => todayAsDay());
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<DisposeValues>({
    resolver: zodResolver(disposeSchema(t, today, before.purchasedOn)),
    defaultValues: { disposedOn: today, method: "", reason: "", reference: "" },
  });
  const { errors, isDirty } = form.formState;

  function submit(values: DisposeValues) {
    setFormError(null);
    dispose.mutate(disposing(values), {
      onSuccess: onSaved,
      onError: (error) => {
        if (
          isApiError(error, "asset.date-in-future") ||
          isApiError(error, "asset.disposed-before-purchase") ||
          isApiError(error, "asset.ended-before-assigned")
        ) {
          form.setError("disposedOn", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
          return;
        }
        setFormError(applyServerErrors(error, form.setError, DISPOSE_FIELDS, t));
      },
    });
  }

  const holder = before.assignment?.holder?.name ?? before.assignment?.department?.name ?? null;

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(d.title, { number: asset.assetNumber })}
      description={d.body}
      dirty={isDirty}
      busy={dispose.isPending}
      error={formError}
      submitLabel={d.submit}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        {holder && <Notice tone="warning">{fill(d.heldNote, { holder })}</Notice>}
        <TextField
          label={d.disposedOn}
          type="date"
          min={before.purchasedOn ?? undefined}
          max={today}
          error={errors.disposedOn?.message}
          {...form.register("disposedOn")}
        />
        <SelectField label={d.method} error={errors.method?.message} {...form.register("method")}>
          <option value="" disabled>
            {d.methodPlaceholder}
          </option>
          {DISPOSAL_METHODS.map((method) => (
            <option key={method} value={method}>
              {t.disposalMethods[method]}
            </option>
          ))}
        </SelectField>
        <TextareaField
          label={d.reason}
          hint={d.reasonHint}
          rows={3}
          maxLength={REASON_MAX}
          error={errors.reason?.message}
          {...form.register("reason")}
        />
        <TextField
          label={d.reference}
          optional
          hint={d.referenceHint}
          autoComplete="off"
          spellCheck={false}
          maxLength={REFERENCE_MAX}
          error={errors.reference?.message}
          {...form.register("reference")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
