"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { FieldGroup } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Quotation } from "@/lib/api/types";
import { todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useAddQuotation, useCorrectQuotation } from "@/lib/procurement/queries";
import {
  QUOTATION_FIELDS,
  QUOTATION_NOTE_MAX,
  quotationDetails,
  quotationFormValues,
  quotationSchema,
  REFERENCE_MAX,
  SUPPLIER_MAX,
  type QuotationValues,
} from "@/lib/procurement/schema";

/** Adds what a supplier offered for a request, or corrects what was entered. */
export function QuotationFormSheet({
  open,
  onClose,
  requestId,
  existing,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  requestId: string;
  /** The quotation to correct, or null to add one. */
  existing: Quotation | null;
  onSaved: (saved: Quotation, added: boolean) => void;
}) {
  const t = useT();
  const q = t.procurement.quotations.form;
  const { institutionId } = useWorkspace();
  const add = useAddQuotation(institutionId, requestId);
  const correct = useCorrectQuotation(institutionId, requestId);

  const [today] = useState(() => todayAsDay());
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<QuotationValues>({
    resolver: zodResolver(quotationSchema(t, today)),
    defaultValues: quotationFormValues(existing, today),
  });
  const { errors, isDirty } = form.formState;

  function failed(error: unknown) {
    const at = (field: keyof QuotationValues) =>
      form.setError(field, { type: "server", message: describeError(error, t) }, { shouldFocus: true });
    if (isApiError(error, "procurement.quotation-date-in-future")) {
      at("quotedOn");
      return;
    }
    if (isApiError(error, "procurement.quotation-validity-before-date")) {
      at("validUntil");
      return;
    }
    setFormError(applyServerErrors(error, form.setError, QUOTATION_FIELDS, t));
  }

  function submit(values: QuotationValues) {
    setFormError(null);
    const details = quotationDetails(values);
    if (existing) {
      correct.mutate(
        { ...details, id: existing.id, version: existing.version },
        { onSuccess: (saved) => onSaved(saved, false), onError: failed },
      );
      return;
    }
    add.mutate(details, { onSuccess: (saved) => onSaved(saved, true), onError: failed });
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={existing ? fill(q.editTitle, { supplier: existing.supplier }) : q.addTitle}
      description={existing ? q.editBody : q.addBody}
      dirty={isDirty}
      busy={add.isPending || correct.isPending}
      error={formError}
      submitLabel={existing ? q.submitEdit : q.submitAdd}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextField
          label={q.supplier}
          placeholder={q.supplierPlaceholder}
          autoComplete="off"
          maxLength={SUPPLIER_MAX}
          error={errors.supplier?.message}
          {...form.register("supplier")}
        />
        <TextField
          label={q.amount}
          hint={q.amountHint}
          inputMode="decimal"
          autoComplete="off"
          maxLength={20}
          error={errors.amount?.message}
          className="w-full sm:w-56"
          {...form.register("amount")}
        />
        <TextField
          type="date"
          label={q.quotedOn}
          max={today}
          error={errors.quotedOn?.message}
          className="w-full sm:w-56"
          {...form.register("quotedOn")}
        />
        <TextField
          type="date"
          label={q.validUntil}
          optional
          hint={q.validUntilHint}
          error={errors.validUntil?.message}
          className="w-full sm:w-56"
          {...form.register("validUntil")}
        />
        <TextField
          label={q.supplierReference}
          optional
          autoComplete="off"
          spellCheck={false}
          maxLength={REFERENCE_MAX}
          error={errors.supplierReference?.message}
          {...form.register("supplierReference")}
        />
        <TextareaField
          label={q.note}
          optional
          placeholder={q.notePlaceholder}
          rows={3}
          maxLength={QUOTATION_NOTE_MAX}
          error={errors.note?.message}
          {...form.register("note")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
