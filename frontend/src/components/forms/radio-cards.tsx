"use client";

import { useId } from "react";
import type { UseFormRegisterReturn } from "react-hook-form";
import { cn } from "cn";

import { FieldError, FieldLegend, FieldSet } from "@/components/ui/field";

export interface RadioCard {
  value: string;
  label: string;
  /** One line under the label that says what choosing it means. */
  hint?: string;
  /** Why this cannot be chosen. It stays visible, greyed out, with this in place of the hint. */
  blocked?: string;
}

/**
 * A handful of choices shown all at once, each with a line of explanation: easier to weigh
 * than a closed dropdown, and one press instead of two.
 */
export function RadioCards({
  legend,
  options,
  registration,
  error,
  columns = 1,
}: {
  legend: string;
  options: readonly RadioCard[];
  /** What `form.register("field")` gives. */
  registration: UseFormRegisterReturn;
  error?: string;
  columns?: 1 | 2;
}) {
  const id = useId();
  return (
    <FieldSet aria-describedby={error ? `${id}-error` : undefined} data-invalid={error ? true : undefined}>
      <FieldLegend variant="label">{legend}</FieldLegend>
      <div className={cn("grid gap-2", columns === 2 && "sm:grid-cols-2")}>
        {options.map((option) => (
          <label
            key={option.value}
            className={cn(
              "flex items-start gap-2.5 rounded-lg border bg-card px-3 py-2.5 text-sm has-checked:border-primary/50 has-checked:bg-primary/5 has-[:focus-visible]:ring-3 has-[:focus-visible]:ring-ring/50",
              option.blocked ? "bg-muted/40" : "cursor-pointer",
            )}
          >
            <input
              type="radio"
              value={option.value}
              disabled={Boolean(option.blocked)}
              aria-describedby={option.hint || option.blocked ? `${id}-${option.value}-hint` : undefined}
              className="mt-0.5 size-4 shrink-0 accent-primary outline-none"
              {...registration}
            />
            <span className="min-w-0">
              <span className={cn("block font-medium", option.blocked && "text-muted-foreground")}>{option.label}</span>
              {(option.blocked ?? option.hint) && (
                <span id={`${id}-${option.value}-hint`} className="block leading-relaxed text-muted-foreground">
                  {option.blocked ?? option.hint}
                </span>
              )}
            </span>
          </label>
        ))}
      </div>
      <FieldError id={`${id}-error`} errors={error ? [{ message: error }] : undefined} />
    </FieldSet>
  );
}
