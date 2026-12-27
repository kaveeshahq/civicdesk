"use client";

import { Timer } from "lucide-react";

import { ChartCard, Headlines } from "@/components/reports/figures";
import { ReportEmpty, rowsOf } from "@/components/reports/report-parts";
import type { TurnaroundReport as TurnaroundData } from "@/lib/api/types";
import { useT } from "@/lib/messages";
import { formatCount, formatDays, lineName } from "@/lib/reports/rules";

/** How long equipment repairs took, overall and by what was repaired. */
export function TurnaroundReport({ data }: { data: TurnaroundData }) {
  const t = useT();
  const text = t.reports;
  const words = text.turnaround;
  const { overall } = data;
  const dayWords = { day: text.day, days: text.days, none: text.noTime };
  const days = (value: number | null) => formatDays(value, dayWords);

  if (overall.closed === 0) {
    return (
      <ReportEmpty icon={Timer} title={words.emptyTitle}>
        {words.empty}
      </ReportEmpty>
    );
  }

  return (
    <div className="space-y-4">
      <Headlines
        label={text.tab["repair-turnaround"]}
        items={[
          { label: words.closed, value: formatCount(overall.closed), hint: words.closedHint, testId: "figure-closed" },
          { label: words.median, value: days(overall.medianDays), hint: words.medianHint, testId: "figure-median" },
          { label: words.average, value: days(overall.averageDays), hint: words.averageHint, testId: "figure-average" },
          { label: words.longest, value: days(overall.longestDays), hint: words.longestHint, testId: "figure-longest" },
        ]}
      />

      <ChartCard
        testId="chart-turnaround"
        title={words.byCategory}
        rows={rowsOf(text, "category", data.byCategory, (line) => [line.medianDays ?? 0], t.caseCategories)}
        zeroIsData
        series={[words.median]}
        format={days}
        empty={words.empty}
        note={words.note}
        table={{
          columns: [words.category, words.closed, words.median, words.average, words.longest],
          rows: data.byCategory.map((line, index) => ({
            id: line.key ?? `none-${index}`,
            cells: [
              lineName(line, text.noLine.other, t.caseCategories),
              formatCount(line.closed),
              days(line.medianDays),
              days(line.averageDays),
              days(line.longestDays),
            ],
          })),
        }}
      />
    </div>
  );
}
