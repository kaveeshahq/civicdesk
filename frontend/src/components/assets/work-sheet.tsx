"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { SelectField, TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { RadioCards } from "@/components/forms/radio-cards";
import { FieldGroup } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Asset, AssetStoryEntry } from "@/lib/api/types";
import {
  NAME_MAX,
  WORK_FIELDS,
  WORK_MAX,
  workDone,
  workSchema,
  type WorkValues,
} from "@/lib/assets/asset-schema";
import { useRecordWork } from "@/lib/assets/queries";
import { MAINTENANCE_KINDS } from "@/lib/assets/rules";
import { todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

/**
 * Writes down work done on an asset: a repair, a service, an upgrade or an inspection. The
 * names are in words, because the work is often done by a company or a unit, not by a user.
 */
export function WorkSheet({
  open,
  onClose,
  asset,
  cases,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  asset: Asset;
  /** The cases that name this asset: the work may have been done under one of them. */
  cases: readonly AssetStoryEntry[];
  onSaved: () => void;
}) {
  const t = useT();
  const w = t.assets.work.form;
  const { institutionId } = useWorkspace();
  const record = useRecordWork(institutionId, asset.id);

  const [today] = useState(() => todayAsDay());
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<WorkValues>({
    resolver: zodResolver(workSchema(t, today, asset.purchasedOn)),
    defaultValues: { kind: "", performedOn: today, description: "", performedBy: "", cost: "", caseId: "" },
  });
  const { errors, isDirty } = form.formState;

  function submit(values: WorkValues) {
    setFormError(null);
    record.mutate(workDone(values), {
      onSuccess: onSaved,
      onError: (error) => {
        if (isApiError(error, "asset.date-in-future") || isApiError(error, "asset.maintained-before-purchase")) {
          form.setError("performedOn", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
          return;
        }
        if (isApiError(error) && error.code.startsWith("case.")) {
          form.setError("caseId", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
          return;
        }
        setFormError(applyServerErrors(error, form.setError, WORK_FIELDS, t));
      },
    });
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(w.title, { number: asset.assetNumber })}
      description={w.body}
      dirty={isDirty}
      busy={record.isPending}
      error={formError}
      submitLabel={w.submit}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <RadioCards
          legend={w.kind}
          options={MAINTENANCE_KINDS.map((kind) => ({ value: kind, label: t.maintenanceKinds[kind] }))}
          registration={form.register("kind")}
          error={errors.kind?.message}
          columns={2}
        />
        <TextField
          label={w.performedOn}
          type="date"
          min={asset.purchasedOn ?? undefined}
          max={today}
          error={errors.performedOn?.message}
          {...form.register("performedOn")}
        />
        <TextareaField
          label={w.description}
          placeholder={w.descriptionPlaceholder}
          rows={3}
          maxLength={WORK_MAX}
          error={errors.description?.message}
          {...form.register("description")}
        />
        <TextField
          label={w.performedBy}
          hint={w.performedByHint}
          autoComplete="off"
          maxLength={NAME_MAX}
          error={errors.performedBy?.message}
          {...form.register("performedBy")}
        />
        <TextField
          label={w.cost}
          optional
          inputMode="decimal"
          autoComplete="off"
          maxLength={20}
          error={errors.cost?.message}
          {...form.register("cost")}
        />
        {/* Offered only when a case names this asset: there is nothing to choose from otherwise. */}
        {cases.length > 0 && (
          <SelectField label={w.case} optional hint={w.caseHint} error={errors.caseId?.message} {...form.register("caseId")}>
            <option value="">{w.caseNone}</option>
            {cases.map((entry) => (
              <option key={entry.id} value={entry.id}>
                {entry.reference} · {entry.summary}
              </option>
            ))}
          </SelectField>
        )}
      </FieldGroup>
    </FormSheet>
  );
}
