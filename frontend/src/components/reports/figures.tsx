"use client";

import { useId, type ReactNode } from "react";
import { cn } from "cn";

import { DetailCard } from "@/components/detail";
import { Bars } from "@/components/reports/bars";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { nothingToDraw, type ChartRow } from "@/lib/reports/rules";

/** The pieces every report is made of: headline numbers, a chart with its table, a choice. */

export interface Headline {
  label: string;
  value: string;
  /** Says in plain words what was counted. */
  hint?: string;
  testId?: string;
}

/** The headline numbers of a report, in a row. */
export function Headlines({ label, items }: { label: string; items: readonly Headline[] }) {
  return (
    <dl
      aria-label={label}
      className={cn("grid gap-3 sm:grid-cols-2", items.length >= 4 ? "lg:grid-cols-4" : "lg:grid-cols-3")}
    >
      {items.map((item) => (
        <div key={item.label} data-testid={item.testId} className="rounded-xl border bg-card px-4 py-3.5">
          <dt className="text-sm text-muted-foreground">{item.label}</dt>
          <dd className="mt-1 text-2xl font-semibold tracking-tight tabular-nums">{item.value}</dd>
          {item.hint && <dd className="mt-1 text-xs leading-relaxed text-muted-foreground">{item.hint}</dd>}
        </div>
      ))}
    </dl>
  );
}

export interface FiguresTableData {
  /** The first column names the rows; the others hold numbers. */
  columns: readonly string[];
  rows: readonly { id: string; cells: readonly ReactNode[] }[];
}

/** The numbers of a chart as a table: the place where they can be read exactly, and read out. */
export function FiguresTable({
  caption,
  label,
  table,
  hidden = false,
}: {
  caption: string;
  /** Names the table's own corner of the page, apart from the box it sits in. */
  label: string;
  table: FiguresTableData;
  /** Only for screen readers: the chart already shows every name and number in full. */
  hidden?: boolean;
}) {
  const body = (
    <table className="w-full text-sm">
      <caption className="sr-only">{caption}</caption>
      <thead>
        <tr className="border-b text-xs text-muted-foreground">
          {table.columns.map((column, index) => (
            <th
              key={column}
              scope="col"
              className={cn("px-2 py-2 font-medium first:pl-0 last:pr-0", index === 0 ? "text-left" : "text-right")}
            >
              {column}
            </th>
          ))}
        </tr>
      </thead>
      <tbody className="divide-y">
        {table.rows.map((row) => (
          <tr key={row.id}>
            {row.cells.map((cell, index) =>
              index === 0 ? (
                <th key={index} scope="row" className="py-2 pr-2 text-left font-normal break-words">
                  {cell}
                </th>
              ) : (
                <td key={index} className="px-2 py-2 text-right whitespace-nowrap tabular-nums last:pr-0">
                  {cell}
                </td>
              ),
            )}
          </tr>
        ))}
      </tbody>
    </table>
  );
  if (hidden) {
    return <div className="sr-only">{body}</div>;
  }
  return (
    // Wide tables scroll sideways on a phone; the region can be reached and scrolled by keyboard.
    <div role="region" aria-label={label} tabIndex={0} className="overflow-x-auto rounded-md outline-none focus-visible:ring-3 focus-visible:ring-ring/50">
      {body}
    </div>
  );
}

/** A choice between a few ways to look at the same numbers, such as what to split them by. */
export function Choice<T extends string>({
  label,
  options,
  current,
  labels,
  onChoose,
}: {
  label: string;
  options: readonly T[];
  current: T;
  labels: Record<string, string>;
  onChoose: (option: T) => void;
}) {
  const id = useId();
  return (
    <div className="flex flex-wrap items-center gap-x-2 gap-y-1.5">
      <span id={id} className="text-xs font-medium text-muted-foreground">
        {label}
      </span>
      <div role="group" aria-labelledby={id} className="flex flex-wrap gap-1.5">
        {options.map((option) => (
          <button
            key={option}
            type="button"
            aria-pressed={option === current}
            onClick={() => onChoose(option)}
            className={cn(
              "h-8 rounded-full border px-3 text-xs font-medium whitespace-nowrap outline-none focus-visible:ring-3 focus-visible:ring-ring/50",
              option === current
                ? "border-primary bg-primary text-primary-foreground"
                : "bg-card text-foreground/80 hover:border-primary/40 hover:text-foreground",
            )}
          >
            {labels[option] ?? option}
          </button>
        ))}
      </div>
    </div>
  );
}

/**
 * One chart of a report in its box: what it shows, the bars, and the same numbers as a
 * table underneath. With nothing to draw it says so instead of drawing empty axes.
 */
export function ChartCard({
  title,
  hint,
  controls,
  rows,
  series,
  format,
  empty,
  table,
  tableHidden = false,
  zeroIsData = false,
  note,
  testId,
}: {
  title: string;
  hint?: string;
  /** Choices that change what the chart shows, above it. */
  controls?: ReactNode;
  rows: readonly ChartRow[];
  series: readonly string[];
  format?: (value: number) => string;
  /** Said in place of the chart when every number is zero. */
  empty: string;
  table: FiguresTableData;
  tableHidden?: boolean;
  /** A chart of zeros is still a chart: repairs that took no time at all are not "nothing". */
  zeroIsData?: boolean;
  /** Small print under the table: what was left out, or how to read it. */
  note?: string;
  testId?: string;
}) {
  const t = useT();
  const nothing = rows.length === 0 || (!zeroIsData && nothingToDraw(rows));
  return (
    <DetailCard title={title} testId={testId}>
      <div className="space-y-4">
        {hint && <p className="text-sm leading-relaxed text-muted-foreground">{hint}</p>}
        {controls}
        {nothing ? (
          <p className="rounded-lg border border-dashed px-4 py-6 text-center text-sm text-muted-foreground">{empty}</p>
        ) : (
          <>
            <Bars label={fill(t.reports.chartLabel, { title })} rows={rows} series={series} format={format} />
            <FiguresTable caption={title} label={fill(t.reports.tableLabel, { title })} table={table} hidden={tableHidden} />
          </>
        )}
        {note && <p className="text-xs leading-relaxed text-muted-foreground">{note}</p>}
      </div>
    </DetailCard>
  );
}
