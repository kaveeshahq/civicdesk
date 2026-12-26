"use client";

import type { ReactNode } from "react";
import { Controller, type Control, type FieldPath, type FieldValues } from "react-hook-form";

import { SelectField } from "@/components/forms/fields";
import { useT } from "@/lib/messages";

export interface LaterChoice {
  value: string;
  label: string;
}

/**
 * A select whose choices are fetched, and so arrive after the form is on screen. The form
 * holds the answer, not the browser: left to the browser, the box would jump to the first
 * choice the moment the list arrives, and the form would say something nobody chose.
 */
export function LaterSelect<T extends FieldValues>({
  control,
  name,
  label,
  hint,
  optional,
  placeholder,
  noneLabel,
  choices,
  loading,
  keep,
}: {
  control: Control<T>;
  name: FieldPath<T>;
  label: string;
  hint?: ReactNode;
  optional?: boolean;
  /** Shown while nothing is chosen, for an answer that must be given. It cannot be picked. */
  placeholder?: string;
  /** The choice that means "none", for an answer that may be left out. */
  noneLabel?: string;
  choices: readonly LaterChoice[];
  /** The choices are still on their way. */
  loading: boolean;
  /** A choice that stays offered though it is no longer among the rest, so saving does not change it unasked. */
  keep?: LaterChoice | null;
}) {
  const t = useT();
  const keepExtra = keep && !choices.some((choice) => choice.value === keep.value) ? keep : null;
  return (
    <Controller
      control={control}
      name={name}
      render={({ field, fieldState }) => {
        const value = (field.value as string | undefined) ?? "";
        const known = value === "" || keepExtra?.value === value || choices.some((choice) => choice.value === value);
        return (
          <SelectField
            label={label}
            hint={hint}
            optional={optional}
            error={fieldState.error?.message}
            name={field.name}
            ref={field.ref}
            value={value}
            onChange={field.onChange}
            onBlur={field.onBlur}
          >
            {noneLabel !== undefined ? (
              <option value="">{noneLabel}</option>
            ) : (
              <option value="" disabled>
                {placeholder ?? ""}
              </option>
            )}
            {keepExtra && <option value={keepExtra.value}>{keepExtra.label}</option>}
            {/* Until the list is here, the chosen one is still an answer the box can show. */}
            {!known && <option value={value}>{loading ? t.app.loading : value}</option>}
            {choices.map((choice) => (
              <option key={choice.value} value={choice.value}>
                {choice.label}
              </option>
            ))}
          </SelectField>
        );
      }}
    />
  );
}
