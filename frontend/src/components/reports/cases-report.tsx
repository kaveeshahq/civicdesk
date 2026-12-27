"use client";

import { Inbox } from "lucide-react";

import { ChartCard, Choice, Headlines } from "@/components/reports/figures";
import { noneWord, ReportEmpty, rowsOf } from "@/components/reports/report-parts";
import type { CaseReport } from "@/lib/api/types";
import { readChoice } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { formatCount, lineName, splitField, splitsFor } from "@/lib/reports/rules";

/** Pending and completed cases: what came in, what was closed, and what is open right now. */
export function CasesReport({
  data,
  by,
  onBy,
}: {
  data: CaseReport;
  /** What the address asks to split by; anything else means the first split. */
  by: string | null;
  onBy: (by: string) => void;
}) {
  const t = useT();
  const text = t.reports;
  const words = text.cases;
  const { totals } = data;

  if (totals.opened === 0 && totals.closed === 0 && totals.openNow === 0) {
    return (
      <ReportEmpty icon={Inbox} title={words.emptyTitle}>
        {words.empty}
      </ReportEmpty>
    );
  }

  const splits = splitsFor("cases", data.scope);
  const split = readChoice(by, splits) ?? splits[0];
  const lines = data[splitField(split)];
  const splitName = text.split[split];
  const labels = { type: t.caseTypes, category: t.caseCategories, priority: t.casePriorities }[split as string];
  const ages = (["underSevenDays", "sevenToThirtyDays", "overThirtyDays"] as const).map((age) => ({
    id: age,
    name: words.ages[age],
    values: [data.openByAge[age]],
  }));

  return (
    <div className="space-y-4">
      <Headlines
        label={text.tab.cases}
        items={[
          { label: words.opened, value: formatCount(totals.opened), hint: words.openedHint, testId: "figure-opened" },
          { label: words.closed, value: formatCount(totals.closed), hint: words.closedHint, testId: "figure-closed" },
          { label: words.openNow, value: formatCount(totals.openNow), hint: words.openNowHint, testId: "figure-open-now" },
        ]}
      />

      <ChartCard
        testId="chart-movement"
        title={fill(words.movement, { split: splitName.toLowerCase() })}
        controls={<Choice label={text.splitBy} options={splits} current={split} labels={text.split} onChoose={onBy} />}
        rows={rowsOf(text, split, lines, (line) => [line.opened, line.closed], labels)}
        series={[words.opened, words.closed]}
        empty={words.movementEmpty}
        table={{
          columns: [splitName, words.opened, words.closed, words.openNow],
          rows: lines.map((line, index) => ({
            id: line.key ?? `none-${index}`,
            cells: [
              lineName(line, noneWord(text, split), labels),
              formatCount(line.opened),
              formatCount(line.closed),
              formatCount(line.openNow),
            ],
          })),
        }}
      />

      <div className="grid gap-4 lg:grid-cols-2">
        <ChartCard
          testId="chart-stage"
          title={words.byStage}
          hint={words.byStageHint}
          rows={rowsOf(text, "status", data.byStatus, (line) => [line.count], t.caseStatus)}
          series={[words.cases]}
          empty={words.noneOpen}
          tableHidden
          table={{
            columns: [words.stage, words.cases],
            rows: data.byStatus.map((line, index) => ({
              id: line.key ?? `none-${index}`,
              cells: [lineName(line, text.noLine.other, t.caseStatus), formatCount(line.count)],
            })),
          }}
        />
        <ChartCard
          testId="chart-age"
          title={words.byAge}
          hint={words.byAgeHint}
          rows={ages}
          series={[words.cases]}
          empty={words.noneOpen}
          tableHidden
          table={{
            columns: [words.age, words.cases],
            rows: ages.map((age) => ({ id: age.id, cells: [age.name, formatCount(age.values[0])] })),
          }}
        />
      </div>
    </div>
  );
}
