"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { SelectField, TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { StaleNotice } from "@/components/forms/stale-notice";
import { FieldGroup, FieldLegend, FieldSet } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Institution } from "@/lib/api/types";
import { tidyCode } from "@/lib/codes";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import {
  INSTITUTION_FIELDS,
  INSTITUTION_TYPES,
  institutionDetails,
  institutionFormValues,
  institutionSchema,
  type InstitutionValues,
} from "@/lib/platform/institution-schema";
import { useCreateInstitution, useUpdateInstitution } from "@/lib/platform/institutions";

/**
 * The form for a new institution, or for changing one. Give it a new `key` at every
 * opening, so it always starts from the current details.
 */
export function InstitutionFormSheet({
  open,
  onClose,
  institution,
  onSaved,
  onReload,
}: {
  open: boolean;
  onClose: () => void;
  /** The institution to change; none for a new one. */
  institution: Institution | null;
  onSaved: (saved: Institution, created: boolean) => void;
  /** Fetches the institution again, after someone else changed it. */
  onReload?: () => Promise<Institution | undefined>;
}) {
  const t = useT();
  const f = t.platformInstitutions.form;
  const create = useCreateInstitution();
  const update = useUpdateInstitution(institution?.id ?? "");
  const [current, setCurrent] = useState(institution);
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);

  const form = useForm<InstitutionValues>({
    resolver: zodResolver(institutionSchema(t)),
    defaultValues: institutionFormValues(institution),
  });
  const { errors, isDirty } = form.formState;
  const busy = create.isPending || update.isPending;
  // The backend lets the code change only while the institution is still being set up.
  const codeLocked = current !== null && current.status !== "PENDING";

  function failed(error: unknown) {
    if (isApiError(error, "institution.stale-version")) {
      setStale(true);
      return;
    }
    if (isApiError(error, "institution.code-already-exists") || isApiError(error, "institution.code-locked")) {
      form.setError("code", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
      return;
    }
    setFormError(applyServerErrors(error, form.setError, INSTITUTION_FIELDS, t));
  }

  function submit(values: InstitutionValues) {
    setFormError(null);
    setStale(false);
    if (current) {
      update.mutate(
        { ...institutionDetails(values), version: current.version },
        { onSuccess: (saved) => onSaved(saved, false), onError: failed },
      );
    } else {
      create.mutate(institutionDetails(values), { onSuccess: (saved) => onSaved(saved, true), onError: failed });
    }
  }

  async function loadLatest() {
    const latest = await onReload?.();
    if (latest) {
      setCurrent(latest);
      form.reset(institutionFormValues(latest));
      setStale(false);
    }
  }

  const code = form.register("code");

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={current ? fill(f.editTitle, { name: current.name }) : f.createTitle}
      description={current ? f.editBody : f.createBody}
      dirty={isDirty}
      busy={busy}
      error={formError}
      notice={stale ? <StaleNotice onLoadLatest={loadLatest} /> : null}
      submitLabel={current ? f.submitEdit : f.submitCreate}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextField
          label={f.name}
          placeholder={f.namePlaceholder}
          autoComplete="off"
          autoFocus={!current}
          error={errors.name?.message}
          {...form.register("name")}
        />
        <TextField
          label={f.code}
          hint={codeLocked ? f.codeLocked : f.codeHint}
          autoComplete="off"
          autoCapitalize="characters"
          spellCheck={false}
          readOnly={codeLocked}
          className={codeLocked ? "bg-muted font-mono" : "font-mono"}
          error={errors.code?.message}
          {...code}
          onChange={(event) => {
            event.target.value = tidyCode(event.target.value);
            return code.onChange(event);
          }}
        />
        <SelectField label={f.type} error={errors.type?.message} {...form.register("type")}>
          <option value="" disabled>
            {f.typePlaceholder}
          </option>
          {INSTITUTION_TYPES.map((type) => (
            <option key={type} value={type}>
              {t.institutionTypes[type]}
            </option>
          ))}
        </SelectField>

        <FieldSet>
          <FieldLegend variant="label">{t.common.otherLanguages}</FieldLegend>
          <p className="-mt-1.5 text-sm text-muted-foreground">{t.common.otherLanguagesHint}</p>
          <FieldGroup className="gap-4">
            <TextField
              label={t.common.nameSi}
              optional
              lang="si"
              autoComplete="off"
              error={errors.nameSi?.message}
              {...form.register("nameSi")}
            />
            <TextField
              label={t.common.nameTa}
              optional
              lang="ta"
              autoComplete="off"
              error={errors.nameTa?.message}
              {...form.register("nameTa")}
            />
          </FieldGroup>
        </FieldSet>

        <FieldSet>
          <FieldLegend variant="label">{f.contact}</FieldLegend>
          <p className="-mt-1.5 text-sm text-muted-foreground">{f.contactHint}</p>
          <FieldGroup className="gap-4">
            <TextField
              label={f.contactEmail}
              optional
              type="email"
              inputMode="email"
              autoComplete="off"
              autoCapitalize="none"
              spellCheck={false}
              error={errors.contactEmail?.message}
              {...form.register("contactEmail")}
            />
            <TextField
              label={f.contactPhone}
              optional
              type="tel"
              inputMode="tel"
              autoComplete="off"
              error={errors.contactPhone?.message}
              {...form.register("contactPhone")}
            />
            <TextareaField
              label={f.address}
              optional
              rows={3}
              autoComplete="off"
              error={errors.address?.message}
              {...form.register("address")}
            />
          </FieldGroup>
        </FieldSet>
      </FieldGroup>
    </FormSheet>
  );
}
