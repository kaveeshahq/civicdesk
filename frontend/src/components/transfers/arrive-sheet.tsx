"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { FieldGroup } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Transfer } from "@/lib/api/types";
import { todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useRecordArriving } from "@/lib/transfers/queries";
import {
  ARRIVE_FIELDS,
  arriveSchema,
  emptyToNull,
  NAME_MAX,
  NOTE_MAX,
  type ArriveValues,
} from "@/lib/transfers/transfer-schema";

/**
 * Records that the item arrived: when, and who took it in. Or corrects what was recorded.
 * For an item that has come back it also asks who it was handed back to, then or later.
 */
export function ArriveSheet({
  open,
  onClose,
  transfer,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  transfer: Transfer;
  onSaved: (saved: Transfer, corrected: boolean) => void;
}) {
  const t = useT();
  const a = t.transfers.arrive;
  const { institutionId } = useWorkspace();
  const arrive = useRecordArriving(institutionId, transfer.id);
  // Decided when the panel opens: once saved, the record says "arrived" at once, and the panel
  // must not change its title and words while it slides shut.
  const [correcting] = useState(() => transfer.status === "RECEIVED");
  const isReturn = transfer.returnOf !== null;
  const leftOn = transfer.dispatch?.dispatchedOn ?? null;

  const [today] = useState(() => todayAsDay());
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ArriveValues>({
    resolver: zodResolver(arriveSchema(t, today, leftOn)),
    defaultValues: {
      receivedOn: transfer.receipt?.receivedOn ?? today,
      receivedBy: transfer.receipt?.receivedBy ?? "",
      handedBackTo: transfer.receipt?.handedBackTo ?? "",
      note: transfer.receipt?.note ?? "",
    },
  });
  const { errors, isDirty } = form.formState;

  function submit(values: ArriveValues) {
    setFormError(null);
    arrive.mutate(
      {
        receivedOn: values.receivedOn,
        receivedBy: values.receivedBy.trim(),
        handedBackTo: isReturn ? emptyToNull(values.handedBackTo) : null,
        note: emptyToNull(values.note),
      },
      {
        onSuccess: (saved) => onSaved(saved, correcting),
        onError: (error) => {
          // A refusal about the day is shown at the day.
          if (
            isApiError(error, "transfer.date-in-future") ||
            isApiError(error, "transfer.received-before-dispatched") ||
            isApiError(error, "transfer.return-before-arrival")
          ) {
            form.setError("receivedOn", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
            return;
          }
          setFormError(applyServerErrors(error, form.setError, ARRIVE_FIELDS, t));
        },
      },
    );
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(correcting ? a.correctTitle : a.title, { number: transfer.transferNumber })}
      description={correcting ? a.correctBody : fill(a.body, { place: transfer.to.name })}
      dirty={isDirty}
      busy={arrive.isPending}
      error={formError}
      submitLabel={correcting ? a.submitCorrect : a.submit}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextField
          label={a.receivedOn}
          type="date"
          min={leftOn ?? undefined}
          max={today}
          error={errors.receivedOn?.message}
          {...form.register("receivedOn")}
        />
        <TextField
          label={a.receivedBy}
          hint={a.receivedByHint}
          autoComplete="off"
          maxLength={NAME_MAX}
          error={errors.receivedBy?.message}
          {...form.register("receivedBy")}
        />
        {isReturn && (
          <TextField
            label={a.handedBackTo}
            optional
            hint={a.handedBackToHint}
            autoComplete="off"
            maxLength={NAME_MAX}
            error={errors.handedBackTo?.message}
            {...form.register("handedBackTo")}
          />
        )}
        <TextareaField
          label={a.note}
          optional
          hint={a.noteHint}
          rows={3}
          maxLength={NOTE_MAX}
          error={errors.note?.message}
          {...form.register("note")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
