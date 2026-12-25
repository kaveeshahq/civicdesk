"use client";

import { cn } from "cn";

/**
 * The quick views of a list ("Open", "Assigned to me", …): one click to the few slices
 * people ask for most, instead of a row of filters to set each time.
 */
export function ViewPills<T extends string>({
  label,
  views,
  current,
  labels,
  onChoose,
}: {
  /** Names the group for screen readers. */
  label: string;
  views: readonly T[];
  current: T;
  labels: Record<string, string>;
  onChoose: (view: T) => void;
}) {
  return (
    <div role="group" aria-label={label} className="mb-4 flex flex-wrap gap-1.5">
      {views.map((option) => (
        <button
          key={option}
          type="button"
          aria-pressed={option === current}
          onClick={() => onChoose(option)}
          className={cn(
            "h-9 rounded-full border px-3.5 text-sm font-medium whitespace-nowrap outline-none focus-visible:ring-3 focus-visible:ring-ring/50",
            option === current
              ? "border-primary bg-primary text-primary-foreground"
              : "bg-card text-foreground/80 hover:border-primary/40 hover:text-foreground",
          )}
        >
          {labels[option] ?? option}
        </button>
      ))}
    </div>
  );
}
