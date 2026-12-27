"use client";

import Link from "next/link";
import { Wrench } from "lucide-react";

import { DetailCard } from "@/components/detail";
import { ChartCard, Choice, Headlines } from "@/components/reports/figures";
import { noneWord, ReportEmpty, rowsOf } from "@/components/reports/report-parts";
import type { BreakdownReport } from "@/lib/api/types";
import { readChoice } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { formatCount, lineName, share, splitField, splitsFor } from "@/lib/reports/rules";
import { routes } from "@/lib/routes";

/** What breaks, where, and which pieces of equipment most often. */
export function BreakdownsReport({
  data,
  by,
  onBy,
  institutionId,
  linkAssets,
}: {
  data: BreakdownReport;
  by: string | null;
  onBy: (by: string) => void;
  institutionId: string;
  /** Whether this reader can open an asset's page. */
  linkAssets: boolean;
}) {
  const t = useT();
  const text = t.reports;
  const words = text.breakdowns;

  if (data.repairs === 0) {
    return (
      <ReportEmpty icon={Wrench} title={words.emptyTitle}>
        {words.empty}
      </ReportEmpty>
    );
  }

  const splits = splitsFor("breakdowns", data.scope);
  const split = readChoice(by, splits) ?? splits[0];
  const lines = data[splitField(split)];
  const splitName = text.split[split];
  // A repair is a case, so its category is said in the words the cases use.
  const labels = split === "category" ? t.caseCategories : undefined;

  return (
    <div className="space-y-4">
      <Headlines
        label={text.tab.breakdowns}
        items={[{ label: words.repairs, value: formatCount(data.repairs), hint: words.repairsHint, testId: "figure-repairs" }]}
      />

      <ChartCard
        testId="chart-breakdowns"
        title={fill(words.bySplit, { split: splitName.toLowerCase() })}
        controls={<Choice label={text.splitBy} options={splits} current={split} labels={text.split} onChoose={onBy} />}
        rows={rowsOf(text, split, lines, (line) => [line.count], labels)}
        series={[words.count]}
        empty={words.empty}
        table={{
          columns: [splitName, words.count, text.share],
          rows: lines.map((line, index) => ({
            id: line.key ?? `none-${index}`,
            cells: [lineName(line, noneWord(text, split), labels), formatCount(line.count), share(line.count, data.repairs)],
          })),
        }}
      />

      <DetailCard title={words.mostRepaired} testId="most-repaired" flush={data.mostRepaired.length > 0}>
        {data.mostRepaired.length === 0 ? (
          <p className="text-sm text-muted-foreground">{words.noAssetNamed}</p>
        ) : (
          <>
            <p className="border-b px-4 py-3 text-sm leading-relaxed text-muted-foreground sm:px-5">
              {words.mostRepairedHint}
            </p>
            <ol className="divide-y">
              {data.mostRepaired.map(({ asset, repairs }) => (
                <li key={asset.id} className="flex items-center gap-3 px-4 py-3 text-sm sm:px-5">
                  <div className="min-w-0 flex-1">
                    {linkAssets ? (
                      <Link
                        href={routes.asset(institutionId, asset.id)}
                        className="rounded-sm font-medium text-primary underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50"
                      >
                        {asset.assetNumber}
                      </Link>
                    ) : (
                      <span className="font-medium">{asset.assetNumber}</span>
                    )}
                    {asset.description && <p className="truncate text-muted-foreground">{asset.description}</p>}
                  </div>
                  <p className="shrink-0 tabular-nums">
                    <span className="font-semibold">{formatCount(repairs)}</span>{" "}
                    <span className="text-muted-foreground">{repairs === 1 ? words.repairOne : words.repairMany}</span>
                  </p>
                </li>
              ))}
            </ol>
          </>
        )}
      </DetailCard>
    </div>
  );
}
