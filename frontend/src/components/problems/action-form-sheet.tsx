"use client";

import { useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { LaterSelect } from "@/components/forms/later-select";
import { FieldGroup } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { ProblemAction } from "@/lib/api/types";
import { HOLDER_CHOICES_LIMIT, useHolderChoices } from "@/lib/assets/queries";
import { todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useAskAction, useChangeAction } from "@/lib/problems/queries";
import {
  ACTION_FIELDS,
  ACTION_MAX,
  actionFormValues,
  actionSchema,
  type ActionValues,
} from "@/lib/problems/schema";

/**
 * Asks for something to be done about a problem, or changes what was asked: what, who and
 * by when. Whoever is to do it can be any active member, not only IT staff.
 */
export function ActionFormSheet({
  open,
  onClose,
  problemId,
  existing,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  problemId: string;
  /** The action to change, or null to ask for a new one. */
  existing: ProblemAction | null;
  onSaved: (saved: ProblemAction, added: boolean) => void;
}) {
  const t = useT();
  const f = t.problems.actions.form;
  const { institutionId } = useWorkspace();
  const ask = useAskAction(institutionId, problemId);
  const change = useChangeAction(institutionId, problemId);
  const people = useHolderChoices(institutionId, null, open);

  const [today] = useState(() => todayAsDay());
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ActionValues>({
    resolver: zodResolver(actionSchema(t, today, existing?.dueOn ?? null)),
    defaultValues: actionFormValues(existing),
  });
  const { errors, isDirty } = form.formState;

  function failed(error: unknown) {
    const at = (field: keyof ActionValues) =>
      form.setError(field, { type: "server", message: describeError(error, t) }, { shouldFocus: true });
    if (isApiError(error, "problem.action-due-in-past")) {
      at("dueOn");
      return;
    }
    if (isApiError(error, "problem.action-assignee-not-active") || isApiError(error, "membership.not-found")) {
      at("assignedTo");
      return;
    }
    setFormError(applyServerErrors(error, form.setError, ACTION_FIELDS, t));
  }

  function submit(values: ActionValues) {
    setFormError(null);
    const details = { description: values.description.trim(), assignedTo: values.assignedTo, dueOn: values.dueOn };
    if (existing) {
      change.mutate(
        { ...details, id: existing.id, version: existing.version },
        { onSuccess: (saved) => onSaved(saved, false), onError: failed },
      );
      return;
    }
    ask.mutate(details, { onSuccess: (saved) => onSaved(saved, true), onError: failed });
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={existing ? f.editTitle : f.addTitle}
      description={existing ? f.editBody : f.addBody}
      dirty={isDirty}
      busy={ask.isPending || change.isPending}
      error={formError}
      submitLabel={existing ? f.submitEdit : f.submitAdd}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextareaField
          label={f.description}
          placeholder={f.descriptionPlaceholder}
          rows={3}
          maxLength={ACTION_MAX}
          error={errors.description?.message}
          {...form.register("description")}
        />
        <LaterSelect
          control={form.control}
          name="assignedTo"
          label={f.assignedTo}
          hint={
            people.data?.more
              ? `${f.assignedToHint} ${fill(f.moreMembers, { count: HOLDER_CHOICES_LIMIT })}`
              : f.assignedToHint
          }
          placeholder={f.assignedToPlaceholder}
          choices={(people.data?.members ?? []).map((member) => ({ value: member.id, label: member.displayName }))}
          loading={people.isPending}
          // Whoever has it now stays offered, even if they could no longer be given anything new.
          keep={
            existing?.assignedTo
              ? { value: existing.assignedTo.membershipId, label: existing.assignedTo.displayName }
              : null
          }
        />
        <TextField
          type="date"
          label={f.dueOn}
          min={existing ? undefined : today}
          error={errors.dueOn?.message}
          className="w-full sm:w-56"
          {...form.register("dueOn")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
