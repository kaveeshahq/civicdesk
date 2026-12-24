import { Landmark } from "lucide-react";
import { cn } from "cn";

/** The CivicDesk mark and name. Decorative where a heading already names the app. */
export function Brand({ className, compact = false }: { className?: string; compact?: boolean }) {
  return (
    <span className={cn("inline-flex items-center gap-2.5 font-semibold tracking-tight", className)}>
      <span
        aria-hidden="true"
        className="flex size-8 shrink-0 items-center justify-center rounded-lg bg-primary text-primary-foreground shadow-sm"
      >
        <Landmark className="size-[1.1rem]" strokeWidth={2.25} />
      </span>
      {!compact && <span className="text-[1.05rem]">CivicDesk</span>}
    </span>
  );
}
