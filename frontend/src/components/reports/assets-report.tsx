"use client";

import { Package } from "lucide-react";

import { ChartCard, Choice, Headlines, type Headline } from "@/components/reports/figures";
import { noneWord, ReportEmpty, rowsOf } from "@/components/reports/report-parts";
import type { AssetReport } from "@/lib/api/types";
import { formatRupees } from "@/lib/format";
import { readChoice } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { formatAmountShort, formatCount, lineName, share, splitField, splitsFor } from "@/lib/reports/rules";

const MEASURES = ["count", "value"] as const;

/** The asset register as it is today: how much there is, where, in what state, and what it cost. */
export function AssetsReport({
  data,
  by,
  onBy,
  measure,
  onMeasure,
}: {
  data: AssetReport;
  by: string | null;
  onBy: (by: string) => void;
  /** What the bars measure: how many, or what they cost. */
  measure: string | null;
  onMeasure: (measure: string) => void;
}) {
  const t = useT();
  const text = t.reports;
  const words = text.assets;
  const { totals, warranty } = data;

  if (totals.inRegister === 0 && totals.disposed === 0) {
    return (
      <ReportEmpty icon={Package} title={words.emptyTitle}>
        {data.scope.department || data.scope.location ? words.empty : words.emptyAll}
      </ReportEmpty>
    );
  }

  // Someone who sees only their department's equipment is given counts, not money.
  const withMoney = totals.purchaseValue !== null;
  const shown = withMoney ? (readChoice(measure, MEASURES) ?? "count") : "count";
  const splits = splitsFor("assets", data.scope);
  const split = readChoice(by, splits) ?? splits[0];
  const lines = data[splitField(split)];
  const splitName = text.split[split];
  const labels = { status: t.assetStatus, category: t.assetCategories, condition: t.assetConditions }[split as string];

  const headlines: Headline[] = [
    { label: words.inRegister, value: formatCount(totals.inRegister), hint: words.inRegisterHint, testId: "figure-in-register" },
    { label: words.disposed, value: formatCount(totals.disposed), hint: words.disposedHint, testId: "figure-disposed" },
  ];
  if (withMoney) {
    const missing = totals.withoutCost ?? 0;
    headlines.push({
      label: words.value,
      value: formatRupees(totals.purchaseValue),
      hint:
        missing === 0
          ? words.valueComplete
          : missing === 1
            ? words.valueMissingOne
            : fill(words.valueMissing, { count: formatCount(missing) }),
      testId: "figure-value",
    });
  }

  const warranties = warranty
    ? [
        { id: "expired", name: words.warranties.expired, values: [warranty.expired] },
        { id: "endingSoon", name: fill(words.warranties.endingSoon, { days: warranty.soonDays }), values: [warranty.endingSoon] },
        { id: "later", name: words.warranties.later, values: [warranty.later] },
        { id: "notRecorded", name: words.warranties.notRecorded, values: [warranty.notRecorded] },
      ]
    : null;

  return (
    <div className="space-y-4">
      <Headlines label={text.tab.assets} items={headlines} />

      <ChartCard
        testId="chart-assets"
        title={fill(words.bySplit, { split: splitName.toLowerCase() })}
        controls={
          <div className="space-y-2">
            <Choice label={text.splitBy} options={splits} current={split} labels={text.split} onChoose={onBy} />
            {withMoney && (
              <Choice label={text.show} options={MEASURES} current={shown} labels={words.measure} onChoose={onMeasure} />
            )}
          </div>
        }
        rows={rowsOf(text, split, lines, (line) => [shown === "value" ? (line.purchaseValue ?? 0) : line.assets], labels)}
        series={[words.measure[shown]]}
        format={shown === "value" ? formatAmountShort : formatCount}
        empty={shown === "value" ? words.noValue : words.emptyTitle}
        table={{
          columns: [splitName, words.count, text.share, ...(withMoney ? [words.value] : [])],
          rows: lines.map((line, index) => ({
            id: line.key ?? `none-${index}`,
            cells: [
              lineName(line, noneWord(text, split), labels),
              formatCount(line.assets),
              share(line.assets, totals.inRegister),
              ...(withMoney ? [formatRupees(line.purchaseValue ?? 0)] : []),
            ],
          })),
        }}
      />

      {warranties && (
        <ChartCard
          testId="chart-warranty"
          title={words.warranty}
          hint={words.warrantyHint}
          rows={warranties}
          series={[words.count]}
          empty={words.emptyTitle}
          tableHidden
          table={{
            columns: [words.warrantyState, words.count],
            rows: warranties.map((line) => ({ id: line.id, cells: [line.name, formatCount(line.values[0])] })),
          }}
        />
      )}
    </div>
  );
}
