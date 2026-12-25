"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { FieldGroup } from "@/components/ui/field";
import { applyServerErrors } from "@/lib/api/error-messages";
import type { Transfer } from "@/lib/api/types";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useSendBack } from "@/lib/transfers/queries";
import {
  ACCESSORIES_MAX,
  emptyToNull,
  REASON_MAX,
  SEND_BACK_FIELDS,
  sendBackSchema,
  type SendBackValues,
} from "@/lib/transfers/transfer-schema";

/**
 * Asks for an item that has arrived to go back the way it came. That makes a second
 * transfer, the return, which is then followed like any other.
 */
export function SendBackSheet({
  open,
  onClose,
  transfer,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  transfer: Transfer;
  /** Called with the new transfer: the return. */
  onSaved: (back: Transfer) => void;
}) {
  const t = useT();
  const b = t.transfers.back;
  const { institutionId } = useWorkspace();
  const sendBack = useSendBack(institutionId, transfer.id);

  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<SendBackValues>({
    resolver: zodResolver(sendBackSchema(t)),
    // What came is what usually goes back.
    defaultValues: { reason: "", accessories: transfer.accessories ?? "" },
  });
  const { errors, isDirty } = form.formState;

  function submit(values: SendBackValues) {
    setFormError(null);
    sendBack.mutate(
      { reason: values.reason.trim(), accessories: emptyToNull(values.accessories) },
      {
        onSuccess: onSaved,
        onError: (error) => setFormError(applyServerErrors(error, form.setError, SEND_BACK_FIELDS, t)),
      },
    );
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(b.title, { number: transfer.transferNumber })}
      description={fill(b.body, { from: transfer.to.name, to: transfer.from.name })}
      dirty={isDirty}
      busy={sendBack.isPending}
      error={formError}
      submitLabel={b.submit}
      busyLabel={b.working}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextareaField
          label={b.reason}
          placeholder={b.reasonPlaceholder}
          rows={3}
          maxLength={REASON_MAX}
          error={errors.reason?.message}
          {...form.register("reason")}
        />
        <TextField
          label={b.accessories}
          optional
          hint={b.accessoriesHint}
          autoComplete="off"
          maxLength={ACCESSORIES_MAX}
          error={errors.accessories?.message}
          {...form.register("accessories")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
