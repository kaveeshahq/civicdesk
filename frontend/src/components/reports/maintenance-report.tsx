"use client";

import { Hammer } from "lucide-react";

import { ChartCard, Choice, Headlines } from "@/components/reports/figures";
import { noneWord, ReportEmpty, rowsOf } from "@/components/reports/report-parts";
import type { MaintenanceReport as MaintenanceData } from "@/lib/api/types";
import { formatRupees } from "@/lib/format";
import { readChoice } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { formatAmountShort, formatCount, lineName, splitField, splitsFor } from "@/lib/reports/rules";

const MEASURES = ["count", "value"] as const;

/** The maintenance work done in the period, and what it cost. */
export function MaintenanceReport({
  data,
  by,
  onBy,
  measure,
  onMeasure,
}: {
  data: MaintenanceData;
  by: string | null;
  onBy: (by: string) => void;
  /** What the bars measure: how many records, or what the work cost. */
  measure: string | null;
  onMeasure: (measure: string) => void;
}) {
  const t = useT();
  const text = t.reports;
  const words = text.maintenance;
  const { totals } = data;

  if (totals.records === 0) {
    return (
      <ReportEmpty icon={Hammer} title={words.emptyTitle}>
        {words.empty}
      </ReportEmpty>
    );
  }

  const shown = readChoice(measure, MEASURES) ?? "count";
  const splits = splitsFor("maintenance", data.scope);
  const split = readChoice(by, splits) ?? splits[0];
  const lines = data[splitField(split)];
  const splitName = text.split[split];
  const labels = { kind: t.maintenanceKinds, category: t.assetCategories }[split as string];
  const missing = totals.withoutCost;

  return (
    <div className="space-y-4">
      <Headlines
        label={text.tab.maintenance}
        items={[
          { label: words.records, value: formatCount(totals.records), hint: words.recordsHint, testId: "figure-records" },
          {
            label: words.cost,
            value: formatRupees(totals.cost ?? 0),
            hint:
              missing === 0
                ? words.costComplete
                : missing === 1
                  ? words.costMissingOne
                  : fill(words.costMissing, { count: formatCount(missing) }),
            testId: "figure-cost",
          },
        ]}
      />

      <ChartCard
        testId="chart-maintenance"
        title={fill(words.bySplit, { split: splitName.toLowerCase() })}
        controls={
          <div className="space-y-2">
            <Choice label={text.splitBy} options={splits} current={split} labels={text.split} onChoose={onBy} />
            <Choice label={text.show} options={MEASURES} current={shown} labels={words.measure} onChoose={onMeasure} />
          </div>
        }
        rows={rowsOf(text, split, lines, (line) => [shown === "value" ? (line.cost ?? 0) : line.records], labels)}
        series={[words.measure[shown]]}
        format={shown === "value" ? formatAmountShort : formatCount}
        empty={shown === "value" ? words.noCost : words.empty}
        note={words.note}
        table={{
          columns: [splitName, words.count, words.cost],
          rows: lines.map((line, index) => ({
            id: line.key ?? `none-${index}`,
            cells: [lineName(line, noneWord(text, split), labels), formatCount(line.records), formatRupees(line.cost ?? 0)],
          })),
        }}
      />
    </div>
  );
}
