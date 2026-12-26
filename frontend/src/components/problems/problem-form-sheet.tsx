"use client";

import { useId, useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { EquipmentPicker, type ChosenEquipment } from "@/components/cases/equipment-picker";
import { SelectField, TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { StaleNotice } from "@/components/forms/stale-notice";
import { Notice } from "@/components/notice";
import { FieldError, FieldGroup, FieldLegend, FieldSet } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Problem } from "@/lib/api/types";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { fetchProblem, useCorrectProblem, useRecordProblem } from "@/lib/problems/queries";
import { causeKnown, PROBLEM_CATEGORIES, type ProblemStart } from "@/lib/problems/rules";
import {
  CAUSE_MAX,
  DESCRIPTION_MAX,
  PROBLEM_FIELDS,
  problemDetails,
  problemFormValues,
  problemSchema,
  TITLE_MAX,
  WORKAROUND_MAX,
  type ProblemValues,
} from "@/lib/problems/schema";

/**
 * Writes a problem down, or corrects what one says. Writing one down asks for what keeps
 * happening and what kind of thing it is; everything else can be added as it is found out.
 */
export function ProblemFormSheet({
  open,
  onClose,
  existing,
  start = null,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  /** The problem to correct, or null to write a new one down. */
  existing: Problem | null;
  /** What a new problem starts from, when it is written down from where trouble repeats. */
  start?: ProblemStart | null;
  onSaved: (saved: Problem, recorded: boolean) => void;
}) {
  const t = useT();
  const f = t.problems.form;
  const id = useId();
  const { institutionId, can } = useWorkspace();
  const record = useRecordProblem(institutionId);
  const correct = useCorrectProblem(institutionId);

  const [current, setCurrent] = useState(existing);
  // Whether the form asks for the cause is fixed when it opens.
  const [withCause, setWithCause] = useState(() => existing !== null && causeKnown(existing.status));
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const [equipment, setEquipment] = useState<ChosenEquipment | null>(existing ? existing.asset : (start?.asset ?? null));
  const form = useForm<ProblemValues>({
    resolver: zodResolver(problemSchema(t, withCause)),
    defaultValues: problemFormValues(existing, start),
  });
  const { errors, isDirty } = form.formState;

  function choose(next: ChosenEquipment | null) {
    setEquipment(next);
    form.setValue("assetId", next?.id ?? "", { shouldDirty: true });
    form.clearErrors("assetId");
  }

  async function loadLatest() {
    if (!current) {
      return;
    }
    const latest = await fetchProblem(institutionId, current.id);
    setCurrent(latest);
    setWithCause(causeKnown(latest.status));
    setEquipment(latest.asset);
    form.reset(problemFormValues(latest));
    setStale(false);
  }

  function failed(error: unknown) {
    if (isApiError(error, "problem.stale-version")) {
      setStale(true);
      return;
    }
    const at = (field: keyof ProblemValues) =>
      form.setError(field, { type: "server", message: describeError(error, t) }, { shouldFocus: true });
    if (isApiError(error, "problem.workaround-required")) {
      at("workaround");
      return;
    }
    if (isApiError(error, "problem.root-cause-required")) {
      at("rootCause");
      return;
    }
    if (isApiError(error) && error.code.startsWith("asset.")) {
      // The chosen asset cannot be named after all: say so where it was chosen.
      form.setError("assetId", { type: "server", message: describeError(error, t) });
      return;
    }
    setFormError(applyServerErrors(error, form.setError, PROBLEM_FIELDS, t));
  }

  function submit(values: ProblemValues) {
    setFormError(null);
    setStale(false);
    if (current) {
      correct.mutate(
        { ...problemDetails(values, current), id: current.id, version: current.version },
        { onSuccess: (saved) => onSaved(saved, false), onError: failed },
      );
      return;
    }
    record.mutate(
      {
        ...problemDetails(values, null),
        ...(start && start.incidentIds.length > 0 ? { incidentIds: start.incidentIds } : {}),
        ...(start && start.caseIds.length > 0 ? { caseIds: start.caseIds } : {}),
      },
      { onSuccess: (saved) => onSaved(saved, true), onError: failed },
    );
  }

  const fromRegister = can("institution.asset.view");
  const linking =
    !current && start
      ? start.incidentIds.length > 0
        ? start.incidentIds.length === 1
          ? f.willLink.oneIncident
          : fill(f.willLink.incidents, { count: start.incidentIds.length })
        : start.caseIds.length > 0
          ? start.caseIds.length === 1
            ? f.willLink.oneCase
            : fill(f.willLink.cases, { count: start.caseIds.length })
          : null
      : null;

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={current ? fill(f.editTitle, { number: current.problemNumber }) : f.recordTitle}
      description={current ? f.editBody : f.recordBody}
      // What was filled in for the person is worth asking about before it is thrown away too.
      dirty={isDirty || (!current && start !== null)}
      busy={record.isPending || correct.isPending}
      error={formError}
      notice={stale ? <StaleNotice onLoadLatest={loadLatest} /> : null}
      submitLabel={current ? f.submitEdit : f.submitRecord}
      busyLabel={current ? undefined : f.submittingRecord}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        {linking && <Notice>{linking}</Notice>}

        <TextField
          label={f.title}
          placeholder={f.titlePlaceholder}
          autoComplete="off"
          maxLength={TITLE_MAX}
          error={errors.title?.message}
          {...form.register("title")}
        />

        <SelectField label={f.category} error={errors.category?.message} {...form.register("category")}>
          <option value="" disabled>
            {f.categoryPlaceholder}
          </option>
          {PROBLEM_CATEGORIES.map((category) => (
            <option key={category} value={category}>
              {t.problemCategories[category]}
            </option>
          ))}
        </SelectField>

        {withCause && (
          <TextareaField
            label={f.rootCause}
            hint={f.rootCauseHint}
            rows={3}
            maxLength={CAUSE_MAX}
            error={errors.rootCause?.message}
            {...form.register("rootCause")}
          />
        )}

        {(fromRegister || equipment) && (
          <FieldSet aria-describedby={`${id}-asset-hint ${id}-asset-error`}>
            <FieldLegend variant="label">
              <span>
                {f.asset}
                <span className="font-normal text-muted-foreground"> ({t.common.optional})</span>
              </span>
            </FieldLegend>
            <p id={`${id}-asset-hint`} className="-mt-1.5 text-sm text-muted-foreground">
              {f.assetHint}
            </p>
            {fromRegister ? (
              <EquipmentPicker chosen={equipment} onChoose={choose} offerOwn={false} />
            ) : (
              equipment && (
                <p className="text-sm font-medium break-words">
                  <span className="font-mono">{equipment.assetNumber}</span>
                  {equipment.description && (
                    <>
                      <span aria-hidden="true"> · </span>
                      {equipment.description}
                    </>
                  )}
                </p>
              )
            )}
            <FieldError
              id={`${id}-asset-error`}
              errors={errors.assetId ? [{ message: errors.assetId.message }] : undefined}
            />
          </FieldSet>
        )}

        <TextareaField
          label={f.workaround}
          optional
          placeholder={f.workaroundPlaceholder}
          hint={f.workaroundHint}
          rows={3}
          maxLength={WORKAROUND_MAX}
          error={errors.workaround?.message}
          {...form.register("workaround")}
        />

        <label className="flex cursor-pointer items-start gap-2.5 rounded-lg border bg-card px-3 py-2.5 text-sm has-checked:border-primary/50 has-checked:bg-primary/5 has-[:focus-visible]:ring-3 has-[:focus-visible]:ring-ring/50">
          <input
            type="checkbox"
            className="mt-0.5 size-4 shrink-0 accent-primary outline-none"
            {...form.register("knownIssue")}
          />
          <span className="min-w-0">
            <span className="block font-medium">{f.knownIssue}</span>
            <span className="block leading-relaxed text-muted-foreground">{f.knownIssueHint}</span>
          </span>
        </label>

        <TextareaField
          label={f.description}
          optional
          placeholder={f.descriptionPlaceholder}
          rows={4}
          maxLength={DESCRIPTION_MAX}
          error={errors.description?.message}
          {...form.register("description")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
