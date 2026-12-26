"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { FieldGroup } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { ProcurementRequest } from "@/lib/api/types";
import { todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useRecordOrder } from "@/lib/procurement/queries";
import { ORDER_FIELDS, orderDetails, orderSchema, REFERENCE_MAX, type OrderValues } from "@/lib/procurement/schema";

/** Notes that an approved request was ordered: the order number, the day, and when it is expected. */
export function OrderSheet({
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
  const o = t.procurement.order;
  const { institutionId } = useWorkspace();
  const record = useRecordOrder(institutionId, item.id);

  const [today] = useState(() => todayAsDay());
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<OrderValues>({
    resolver: zodResolver(orderSchema(t, today)),
    // Most orders are recorded the day they are placed.
    defaultValues: { orderReference: "", orderedOn: today, expectedOn: "" },
  });
  const { errors, isDirty } = form.formState;

  function failed(error: unknown) {
    const at = (field: keyof OrderValues) =>
      form.setError(field, { type: "server", message: describeError(error, t) }, { shouldFocus: true });
    if (isApiError(error, "procurement.order-date-in-future")) {
      at("orderedOn");
      return;
    }
    if (isApiError(error, "procurement.expected-before-order")) {
      at("expectedOn");
      return;
    }
    setFormError(applyServerErrors(error, form.setError, ORDER_FIELDS, t));
  }

  function submit(values: OrderValues) {
    setFormError(null);
    record.mutate(orderDetails(values), { onSuccess: onSaved, onError: failed });
  }

  const supplier = item.approval?.supplier;

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(o.title, { number: item.requestNumber })}
      description={supplier ? fill(o.body, { supplier }) : o.bodyPlain}
      dirty={isDirty}
      busy={record.isPending}
      error={formError}
      submitLabel={o.submit}
      busyLabel={o.submitting}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextField
          label={o.reference}
          hint={o.referenceHint}
          autoComplete="off"
          spellCheck={false}
          maxLength={REFERENCE_MAX}
          error={errors.orderReference?.message}
          {...form.register("orderReference")}
        />
        <TextField
          type="date"
          label={o.orderedOn}
          max={today}
          error={errors.orderedOn?.message}
          className="w-full sm:w-56"
          {...form.register("orderedOn")}
        />
        <TextField
          type="date"
          label={o.expectedOn}
          optional
          hint={o.expectedOnHint}
          error={errors.expectedOn?.message}
          className="w-full sm:w-56"
          {...form.register("expectedOn")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
