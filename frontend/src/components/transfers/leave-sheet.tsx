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
import { useRecordLeaving } from "@/lib/transfers/queries";
import { hasLeft } from "@/lib/transfers/rules";
import {
  emptyToNull,
  LEAVE_FIELDS,
  leaveSchema,
  NAME_MAX,
  NOTE_MAX,
  type LeaveValues,
} from "@/lib/transfers/transfer-schema";

/**
 * Records that the item left: when, who handed it over and who carries it. Or corrects what
 * was recorded. The names are typed in words, because the people who hand over and carry
 * equipment are often not users of CivicDesk.
 */
export function LeaveSheet({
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
  const l = t.transfers.leave;
  const { institutionId } = useWorkspace();
  const leave = useRecordLeaving(institutionId, transfer.id);
  // Decided when the panel opens: once saved, the record says "left" at once, and the panel
  // must not change its title and words while it slides shut.
  const [correcting] = useState(() => hasLeft(transfer.status));

  const [today] = useState(() => todayAsDay());
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<LeaveValues>({
    resolver: zodResolver(leaveSchema(t, today)),
    defaultValues: {
      dispatchedOn: transfer.dispatch?.dispatchedOn ?? today,
      handedOverBy: transfer.dispatch?.handedOverBy ?? "",
      carriedBy: transfer.dispatch?.carriedBy ?? "",
      note: transfer.dispatch?.note ?? "",
    },
  });
  const { errors, isDirty } = form.formState;

  function submit(values: LeaveValues) {
    setFormError(null);
    leave.mutate(
      {
        dispatchedOn: values.dispatchedOn,
        handedOverBy: values.handedOverBy.trim(),
        carriedBy: emptyToNull(values.carriedBy),
        note: emptyToNull(values.note),
      },
      {
        onSuccess: (saved) => onSaved(saved, correcting),
        onError: (error) => {
          // A refusal about the day is shown at the day.
          if (
            isApiError(error, "transfer.date-in-future") ||
            isApiError(error, "transfer.return-before-arrival") ||
            isApiError(error, "transfer.received-before-dispatched")
          ) {
            form.setError("dispatchedOn", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
            return;
          }
          setFormError(applyServerErrors(error, form.setError, LEAVE_FIELDS, t));
        },
      },
    );
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(correcting ? l.correctTitle : l.title, { number: transfer.transferNumber })}
      description={correcting ? l.correctBody : fill(l.body, { place: transfer.from.name })}
      dirty={isDirty}
      busy={leave.isPending}
      error={formError}
      submitLabel={correcting ? l.submitCorrect : l.submit}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextField
          label={l.dispatchedOn}
          type="date"
          max={today}
          error={errors.dispatchedOn?.message}
          {...form.register("dispatchedOn")}
        />
        <TextField
          label={l.handedOverBy}
          hint={l.handedOverByHint}
          autoComplete="off"
          maxLength={NAME_MAX}
          error={errors.handedOverBy?.message}
          {...form.register("handedOverBy")}
        />
        <TextField
          label={l.carriedBy}
          optional
          placeholder={l.carriedByPlaceholder}
          autoComplete="off"
          maxLength={NAME_MAX}
          error={errors.carriedBy?.message}
          {...form.register("carriedBy")}
        />
        <TextareaField
          label={l.note}
          optional
          hint={l.noteHint}
          rows={3}
          maxLength={NOTE_MAX}
          error={errors.note?.message}
          {...form.register("note")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
