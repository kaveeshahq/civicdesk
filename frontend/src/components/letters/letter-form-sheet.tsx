"use client";

import { useId, useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { MailOpen, Send } from "lucide-react";
import { useForm, useWatch } from "react-hook-form";

import { SelectField, TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { StaleNotice } from "@/components/forms/stale-notice";
import { FieldError, FieldGroup, FieldLegend, FieldSet } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Letter } from "@/lib/api/types";
import { todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import {
  CORRESPONDENT_MAX,
  LETTER_FIELDS,
  letterDetails,
  letterFormValues,
  letterSchema,
  REFERENCE_MAX,
  SUBJECT_MAX,
  SUMMARY_MAX,
  type LetterValues,
} from "@/lib/letters/letter-schema";
import { fetchLetter, useCorrectLetter, useEnterLetter, useLinkLetter } from "@/lib/letters/queries";
import { DELIVERY_METHODS, LETTER_DIRECTIONS } from "@/lib/letters/rules";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";

const DIRECTION_ICONS = { INCOMING: MailOpen, OUTGOING: Send } as const;

/** How entering a letter for a case ended: the letter is in the register either way. */
export type LetterEntered = "entered" | "linked" | "not-linked" | "corrected";

/**
 * Enters a letter in the register, or corrects an entry. It asks first which way the letter
 * went, and then only for what that kind of letter has. CivicDesk records that the letter
 * exists; writing, signing and sending it stay with the official process.
 */
export function LetterFormSheet({
  open,
  onClose,
  existing,
  forCase = null,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  /** The entry to correct, or null to enter a new letter. */
  existing: Letter | null;
  /** The case a new letter is entered for. It is linked to it as soon as it is in the register. */
  forCase?: { id: string; caseNumber: string } | null;
  onSaved: (saved: Letter, how: LetterEntered) => void;
}) {
  const t = useT();
  const f = t.letters.form;
  const id = useId();
  const { institutionId } = useWorkspace();
  const enter = useEnterLetter(institutionId);
  const correct = useCorrectLetter(institutionId);
  const link = useLinkLetter(institutionId);

  const [today] = useState(() => todayAsDay());
  const [current, setCurrent] = useState(existing);
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const form = useForm<LetterValues>({
    resolver: zodResolver(letterSchema(t, today)),
    defaultValues: letterFormValues(existing, today),
  });
  const { errors, isDirty } = form.formState;
  const direction = useWatch({ control: form.control, name: "direction" });
  const incoming = direction === "INCOMING";

  async function loadLatest() {
    if (!current) {
      return;
    }
    const latest = await fetchLetter(institutionId, current.id);
    setCurrent(latest);
    form.reset(letterFormValues(latest, today));
    setStale(false);
  }

  function failed(error: unknown) {
    if (isApiError(error, "letter.stale-version")) {
      setStale(true);
      return;
    }
    const at = (field: keyof LetterValues) =>
      form.setError(field, { type: "server", message: describeError(error, t) }, { shouldFocus: true });
    if (isApiError(error, "letter.reference-required")) {
      at("referenceNumber");
      return;
    }
    if (isApiError(error, "letter.received-date-required")) {
      at("receivedOn");
      return;
    }
    setFormError(applyServerErrors(error, form.setError, LETTER_FIELDS, t));
  }

  function submit(values: LetterValues) {
    setFormError(null);
    setStale(false);
    const { direction: way, ...details } = letterDetails(values);
    if (current) {
      correct.mutate(
        { ...details, id: current.id, version: current.version },
        { onSuccess: (saved) => onSaved(saved, "corrected"), onError: failed },
      );
      return;
    }
    enter.mutate(
      { ...details, direction: way },
      {
        onSuccess: (saved) => {
          if (!forCase) {
            onSaved(saved, "entered");
            return;
          }
          // The letter is in the register whatever happens next: if linking fails, it is
          // said so, and can be done from the letter's own page.
          link.mutate(
            { letterId: saved.id, caseId: forCase.id },
            { onSuccess: (linked) => onSaved(linked, "linked"), onError: () => onSaved(saved, "not-linked") },
          );
        },
        onError: failed,
      },
    );
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={current ? fill(f.editTitle, { number: current.registerNumber }) : f.enterTitle}
      description={
        current ? f.editBody : forCase ? `${f.enterBody} ${fill(f.enterForCase, { number: forCase.caseNumber })}` : f.enterBody
      }
      dirty={isDirty}
      busy={enter.isPending || correct.isPending || link.isPending}
      error={formError}
      notice={stale ? <StaleNotice onLoadLatest={loadLatest} /> : null}
      submitLabel={current ? f.submitEdit : f.submitEnter}
      busyLabel={current ? undefined : f.submittingEnter}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        {current ? (
          <div className="rounded-lg border bg-muted/40 px-3 py-2.5">
            <p className="text-sm font-medium">{t.letterKinds[current.direction] ?? current.direction}</p>
            <p className="text-sm text-muted-foreground">{f.directionFixed}</p>
          </div>
        ) : (
          <FieldSet aria-describedby={`${id}-direction-error`}>
            <FieldLegend variant="label">{f.direction}</FieldLegend>
            <div className="grid gap-2 sm:grid-cols-2">
              {LETTER_DIRECTIONS.map((way) => {
                const Icon = DIRECTION_ICONS[way];
                return (
                  <label
                    key={way}
                    className="flex cursor-pointer gap-3 rounded-lg border bg-card p-3 has-checked:border-primary/50 has-checked:bg-primary/5 has-[:focus-visible]:ring-3 has-[:focus-visible]:ring-ring/50"
                  >
                    <input
                      type="radio"
                      value={way}
                      aria-labelledby={`${id}-direction-${way}`}
                      aria-describedby={`${id}-direction-${way}-example`}
                      className="mt-1 size-4 shrink-0 accent-primary outline-none"
                      {...form.register("direction")}
                    />
                    <span className="min-w-0 space-y-0.5">
                      <span id={`${id}-direction-${way}`} className="flex items-center gap-1.5 text-sm font-medium">
                        <Icon aria-hidden="true" className="size-4 shrink-0 text-primary" />
                        {f.directionHelp[way]}
                      </span>
                      <span id={`${id}-direction-${way}-example`} className="block text-sm leading-relaxed text-muted-foreground">
                        {f.directionExample[way]}
                      </span>
                    </span>
                  </label>
                );
              })}
            </div>
            <FieldError
              id={`${id}-direction-error`}
              errors={errors.direction ? [{ message: errors.direction.message }] : undefined}
            />
          </FieldSet>
        )}

        {/* Which way it went decides what else there is to ask, so that comes first. */}
        {direction !== "" && direction != null && (
          <>
            <TextField
              label={f.subject}
              placeholder={f.subjectPlaceholder}
              autoComplete="off"
              maxLength={SUBJECT_MAX}
              error={errors.subject?.message}
              {...form.register("subject")}
            />
            <TextField
              label={f.referenceNumber}
              optional={incoming}
              hint={f.referenceHint}
              autoComplete="off"
              spellCheck={false}
              maxLength={REFERENCE_MAX}
              error={errors.referenceNumber?.message}
              {...form.register("referenceNumber")}
            />
            <TextField
              label={incoming ? f.from : f.to}
              placeholder={f.correspondentPlaceholder}
              autoComplete="off"
              maxLength={CORRESPONDENT_MAX}
              error={errors.correspondent?.message}
              {...form.register("correspondent")}
            />
            <TextField
              label={f.letterDate}
              type="date"
              max={incoming ? today : undefined}
              error={errors.letterDate?.message}
              {...form.register("letterDate")}
            />
            {incoming && (
              <>
                <TextField
                  label={f.receivedOn}
                  type="date"
                  max={today}
                  error={errors.receivedOn?.message}
                  {...form.register("receivedOn")}
                />
                <SelectField
                  label={f.deliveryMethodIn}
                  optional
                  error={errors.deliveryMethod?.message}
                  {...form.register("deliveryMethod")}
                >
                  <option value="">{f.deliveryMethodNone}</option>
                  {DELIVERY_METHODS.map((method) => (
                    <option key={method} value={method}>
                      {t.deliveryMethods[method]}
                    </option>
                  ))}
                </SelectField>
              </>
            )}
            <TextareaField
              label={f.summary}
              optional
              hint={f.summaryHint}
              rows={4}
              maxLength={SUMMARY_MAX}
              error={errors.summary?.message}
              {...form.register("summary")}
            />
          </>
        )}
      </FieldGroup>
    </FormSheet>
  );
}
