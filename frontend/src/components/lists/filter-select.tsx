"use client";

import { NativeSelect } from "@/components/ui/native-select";

export interface FilterOption {
  value: string;
  label: string;
}

/**
 * One filter of a list. Its first choice means "no filter" and says what that shows
 * ("Any status"), so the field explains itself without a separate label taking up room.
 */
export function FilterSelect({
  label,
  value,
  onChange,
  anyLabel,
  options,
}: {
  /** Read out by screen readers; sighted people read the first choice. */
  label: string;
  value: string | null;
  onChange: (value: string | null) => void;
  anyLabel: string;
  options: readonly FilterOption[];
}) {
  return (
    <div className="w-full sm:w-auto sm:min-w-44">
      <NativeSelect
        aria-label={label}
        value={value ?? ""}
        onChange={(event) => onChange(event.target.value || null)}
        className={value ? "border-primary/50 font-medium" : undefined}
      >
        <option value="">{anyLabel}</option>
        {options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </NativeSelect>
    </div>
  );
}
