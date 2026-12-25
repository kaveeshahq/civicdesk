"use client";

import { useId, type ComponentProps, type ReactNode } from "react";

import { Field, FieldDescription, FieldError, FieldLabel } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { NativeSelect } from "@/components/ui/native-select";
import { Textarea } from "@/components/ui/textarea";
import { useT } from "@/lib/messages";

interface Shared {
  label: string;
  /** One line of help under the field, shown all the time. */
  hint?: ReactNode;
  /** What is wrong with what was typed. Shown in place of nothing; the hint stays. */
  error?: string;
  /** Adds "(optional)" to the label. Required is the default and needs no mark. */
  optional?: boolean;
}

function useFieldIds(error: string | undefined, hint: ReactNode) {
  const id = useId();
  const describedBy = [error ? `${id}-error` : null, hint ? `${id}-hint` : null].filter(Boolean).join(" ");
  return { id, describedBy: describedBy || undefined };
}

function Label({ id, label, optional }: { id: string; label: string; optional?: boolean }) {
  const t = useT();
  return (
    <FieldLabel htmlFor={id}>
      <span>
        {label}
        {optional && <span className="font-normal text-muted-foreground"> ({t.common.optional})</span>}
      </span>
    </FieldLabel>
  );
}

function Notes({ id, hint, error }: { id: string; hint?: ReactNode; error?: string }) {
  return (
    <>
      {hint && <FieldDescription id={`${id}-hint`}>{hint}</FieldDescription>}
      <FieldError id={`${id}-error`} errors={error ? [{ message: error }] : undefined} />
    </>
  );
}

/** A labelled text input with its help and its error, wired together for screen readers. */
export function TextField({ label, hint, error, optional, ...input }: Shared & ComponentProps<typeof Input>) {
  const { id, describedBy } = useFieldIds(error, hint);
  return (
    <Field data-invalid={error ? true : undefined}>
      <Label id={id} label={label} optional={optional} />
      <Input id={id} aria-invalid={error ? true : undefined} aria-describedby={describedBy} {...input} />
      <Notes id={id} hint={hint} error={error} />
    </Field>
  );
}

export function TextareaField({ label, hint, error, optional, ...input }: Shared & ComponentProps<typeof Textarea>) {
  const { id, describedBy } = useFieldIds(error, hint);
  return (
    <Field data-invalid={error ? true : undefined}>
      <Label id={id} label={label} optional={optional} />
      <Textarea
        id={id}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy}
        className="bg-card px-3"
        {...input}
      />
      <Notes id={id} hint={hint} error={error} />
    </Field>
  );
}

export function SelectField({
  label,
  hint,
  error,
  optional,
  children,
  ...select
}: Shared & ComponentProps<typeof NativeSelect>) {
  const { id, describedBy } = useFieldIds(error, hint);
  return (
    <Field data-invalid={error ? true : undefined}>
      <Label id={id} label={label} optional={optional} />
      <NativeSelect id={id} aria-invalid={error ? true : undefined} aria-describedby={describedBy} {...select}>
        {children}
      </NativeSelect>
      <Notes id={id} hint={hint} error={error} />
    </Field>
  );
}
