"use client";

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";

import { EmptyState } from "@/components/states/empty-state";
import type { ReportLine } from "@/lib/api/types";
import type { Messages } from "@/lib/messages/en";
import { fill } from "@/lib/messages/fill";
import { chartRows } from "@/lib/reports/rules";

/** Said in place of a whole report that has nothing in it. */
export function ReportEmpty({ icon, title, children }: { icon: LucideIcon; title: string; children: ReactNode }) {
  return (
    <div className="rounded-xl border bg-card" data-testid="report-empty">
      <EmptyState icon={icon} title={title}>
        {children}
      </EmptyState>
    </div>
  );
}

/** What the line of records without a department, a location or the like is called under a split. */
export function noneWord(text: Messages["reports"], split: string): string {
  return text.noLine[split] ?? text.noLine.other;
}

/** The rows of a chart from a report's lines, with this app's words for "none" and "the rest". */
export function rowsOf<L extends ReportLine>(
  text: Messages["reports"],
  split: string,
  lines: readonly L[],
  read: (line: L) => number[],
  /** This app's own words for the lines, where it has them: the stages, the kinds. */
  labels?: Record<string, string>,
) {
  return chartRows(lines, read, {
    none: noneWord(text, split),
    others: (count) => fill(text.others, { count }),
    labels,
  });
}
