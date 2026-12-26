"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { FieldGroup } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { ProcurementRequest } from "@/lib/api/types";
import { todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useRecordReceipt } from "@/lib/procurement/queries";
import {
  NOTE_MAX,
  RECEIPT_FIELDS,
  receiptDetails,
  receiptSchema,
  REFERENCE_MAX,
  type ReceiptValues,
} from "@/lib/procurement/schema";

/** Notes that what was ordered arrived, all of it: the day, and the delivery note if there is one. */
export function ReceiptSheet({
  open,
  onClose,
  item,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  item: ProcurementRequest;
  onSaved: (saved: ProcurementRequest) => void;
}) {
  const t = useT();
  const r = t.procurement.receipt;
  const { institutionId } = useWorkspace();
  const record = useRecordReceipt(institutionId, item.id);

  const [today] = useState(() => todayAsDay());
  const [formError, setFormError] = useState<string | null>(null);
  const orderedOn = item.order?.orderedOn ?? null;
  const form = useForm<ReceiptValues>({
    resolver: zodResolver(receiptSchema(t, today, orderedOn)),
    defaultValues: { receivedOn: today, reference: "", note: "" },
  });
  const { errors, isDirty } = form.formState;

  function failed(error: unknown) {
    if (
      isApiError(error, "procurement.receipt-date-in-future") ||
      isApiError(error, "procurement.receipt-before-order")
    ) {
      form.setError("receivedOn", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
      return;
    }
    setFormError(applyServerErrors(error, form.setError, RECEIPT_FIELDS, t));
  }

  function submit(values: ReceiptValues) {
    setFormError(null);
    record.mutate(receiptDetails(values), { onSuccess: onSaved, onError: failed });
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(r.title, { number: item.requestNumber })}
      description={r.body}
      dirty={isDirty}
      busy={record.isPending}
      error={formError}
      submitLabel={r.submit}
      busyLabel={r.submitting}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextField
          type="date"
          label={r.receivedOn}
          min={orderedOn ?? undefined}
          max={today}
          error={errors.receivedOn?.message}
          className="w-full sm:w-56"
          {...form.register("receivedOn")}
        />
        <TextField
          label={r.reference}
          optional
          autoComplete="off"
          spellCheck={false}
          maxLength={REFERENCE_MAX}
          error={errors.reference?.message}
          {...form.register("reference")}
        />
        <TextareaField
          label={r.note}
          optional
          placeholder={r.notePlaceholder}
          rows={3}
          maxLength={NOTE_MAX}
          error={errors.note?.message}
          {...form.register("note")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
