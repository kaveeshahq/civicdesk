"use client";

import { Check } from "lucide-react";
import { cn } from "cn";

import type { ProblemStatus } from "@/lib/api/types";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { problemProgress, type StepState } from "@/lib/problems/rules";

const bar: Record<StepState, string> = {
  done: "bg-primary/55",
  current: "bg-primary",
  upcoming: "bg-muted-foreground/20",
};

const word: Record<StepState, string> = {
  done: "text-foreground/80",
  current: "font-semibold text-foreground",
  upcoming: "text-muted-foreground",
};

/**
 * Where a problem is on its way from being written down to being closed, as a line of
 * steps, so nobody has to know the names of the stages to see how far it is.
 */
export function ProblemProgress({ status }: { status: ProblemStatus }) {
  const t = useT();
  const text = t.problems.progress;
  const steps = problemProgress(status);
  if (!steps) {
    return null;
  }
  const at = steps.findIndex((step) => step.state === "current");

  return (
    <section aria-label={text.label} className="rounded-xl border bg-card p-4" data-testid="problem-progress">
      <ol className="flex gap-1.5 sm:gap-2">
        {steps.map((step) => (
          <li
            key={step.key}
            className="min-w-0 flex-1"
            aria-current={step.state === "current" ? "step" : undefined}
            data-state={step.state}
          >
            <span aria-hidden="true" className={cn("block h-1.5 rounded-full", bar[step.state])} />
            {/* On a phone the words would not fit side by side: there the line under the bars says it. */}
            <span className={cn("sr-only mt-2 text-xs leading-snug sm:not-sr-only sm:flex sm:items-start sm:gap-1", word[step.state])}>
              {step.state === "done" && <Check aria-hidden="true" className="mt-px hidden size-3.5 shrink-0 text-primary sm:block" />}
              <span className="min-w-0 break-words">
                {text.steps[step.key] ?? step.key}
                <span className="sr-only">, {text.state[step.state]}</span>
              </span>
            </span>
          </li>
        ))}
      </ol>
      <p aria-hidden="true" className="mt-3 text-sm sm:hidden">
        <span className="text-muted-foreground">{fill(text.stepOf, { step: at + 1, total: steps.length })}</span>
        <span className="text-muted-foreground"> · </span>
        <span className="font-medium">{text.steps[steps[Math.max(at, 0)].key]}</span>
      </p>
    </section>
  );
}
