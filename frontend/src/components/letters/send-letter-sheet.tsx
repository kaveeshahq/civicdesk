"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { SelectField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { FieldGroup } from "@/components/ui/field";
import { applyServerErrors } from "@/lib/api/error-messages";
import type { DeliveryMethod, Letter } from "@/lib/api/types";
import { todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { SEND_FIELDS, sendSchema, type SendValues } from "@/lib/letters/letter-schema";
import { useSendLetter } from "@/lib/letters/queries";
import { DELIVERY_METHODS } from "@/lib/letters/rules";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

/**
 * Records when and how an outgoing letter left, or corrects what was recorded. Until this is
 * done the letter is only prepared: entered, but still in the building.
 */
export function SendLetterSheet({
  open,
  onClose,
  letter,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  letter: Letter;
  onSaved: (saved: Letter, corrected: boolean) => void;
}) {
  const t = useT();
  const s = t.letters.send;
  const { institutionId } = useWorkspace();
  const send = useSendLetter(institutionId, letter.id);
  // Decided when the panel opens: once saved, the record says "sent" at once, and the panel
  // must not change its title and words while it slides shut.
  const [correcting] = useState(() => letter.status === "SENT");

  const [today] = useState(() => todayAsDay());
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<SendValues>({
    resolver: zodResolver(sendSchema(t, today, letter.letterDate)),
    defaultValues: {
      // A letter dated ahead cannot have left today: then the day is left for the person to choose.
      sentOn: letter.sentOn ?? (letter.letterDate <= today ? today : ""),
      deliveryMethod: letter.deliveryMethod ?? "",
    },
  });
  const { errors, isDirty } = form.formState;

  function submit(values: SendValues) {
    setFormError(null);
    send.mutate(
      { sentOn: values.sentOn, deliveryMethod: values.deliveryMethod as DeliveryMethod },
      {
        onSuccess: (saved) => onSaved(saved, correcting),
        onError: (error) => setFormError(applyServerErrors(error, form.setError, SEND_FIELDS, t)),
      },
    );
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(correcting ? s.correctTitle : s.title, { number: letter.registerNumber })}
      description={correcting ? s.correctBody : s.body}
      dirty={isDirty}
      busy={send.isPending}
      error={formError}
      submitLabel={correcting ? s.submitCorrect : s.submit}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextField
          label={s.sentOn}
          type="date"
          min={letter.letterDate}
          max={today}
          error={errors.sentOn?.message}
          {...form.register("sentOn")}
        />
        <SelectField label={s.method} error={errors.deliveryMethod?.message} {...form.register("deliveryMethod")}>
          <option value="" disabled>
            {s.methodPlaceholder}
          </option>
          {DELIVERY_METHODS.map((method) => (
            <option key={method} value={method}>
              {t.deliveryMethods[method]}
            </option>
          ))}
        </SelectField>
      </FieldGroup>
    </FormSheet>
  );
}
