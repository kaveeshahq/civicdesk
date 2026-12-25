"use client";

import { Check } from "lucide-react";
import { cn } from "cn";

import type { Transfer } from "@/lib/api/types";
import { formatDay, todayAsDay } from "@/lib/format";
import { useT } from "@/lib/messages";
import { transferSteps, type StepState } from "@/lib/transfers/rules";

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

/** The journey as a line of three steps, each with the day it happened: asked for, left, arrived. */
export function TransferProgress({ item }: { item: Transfer }) {
  const t = useT();
  const text = t.transfers.steps;
  const steps = transferSteps(item);
  if (!steps) {
    return null;
  }
  return (
    <ol aria-label={text.label} className="flex gap-1.5 sm:gap-2" data-testid="transfer-progress">
      {steps.map((step) => {
        // The day it was asked for is a moment on the clock; the other two are days somebody typed.
        const day = step.key === "asked" ? todayAsDay(new Date(item.createdAt)) : step.day;
        return (
          <li
            key={step.key}
            className="min-w-0 flex-1"
            aria-current={step.state === "current" ? "step" : undefined}
            data-state={step.state}
          >
            <span aria-hidden="true" className={cn("block h-1.5 rounded-full", bar[step.state])} />
            <span className={cn("mt-2 flex items-start gap-1 text-xs leading-snug", word[step.state])}>
              {step.state === "done" && <Check aria-hidden="true" className="mt-px size-3.5 shrink-0 text-primary" />}
              <span className="min-w-0 break-words">
                {text[step.key]}
                <span className="sr-only">, {t.cases.progress.state[step.state]}</span>
              </span>
            </span>
            {step.state !== "upcoming" && day && (
              <span className="mt-0.5 block text-xs text-muted-foreground">{formatDay(day)}</span>
            )}
          </li>
        );
      })}
    </ol>
  );
}
