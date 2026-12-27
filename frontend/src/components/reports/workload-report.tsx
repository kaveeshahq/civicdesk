"use client";

import { Users } from "lucide-react";

import { ChartCard, Headlines } from "@/components/reports/figures";
import { ReportEmpty } from "@/components/reports/report-parts";
import type { WorkloadReport as WorkloadData } from "@/lib/api/types";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { chartRows, formatCount, formatDays } from "@/lib/reports/rules";

/** Who has how much work right now, and how much each person closed in the period. */
export function WorkloadReport({ data }: { data: WorkloadData }) {
  const t = useT();
  const text = t.reports;
  const words = text.workload;
  const { members, unassigned } = data;

  if (members.length === 0 && unassigned.openNow === 0 && unassigned.closed === 0) {
    return (
      <ReportEmpty icon={Users} title={words.emptyTitle}>
        {words.empty}
      </ReportEmpty>
    );
  }

  const people = [
    ...members.map((line) => ({
      key: line.member.membershipId,
      name: line.member.active ? line.member.displayName : fill(words.left, { name: line.member.displayName }),
      openNow: line.openNow,
      closed: line.closed,
      average: line.averageDaysToClose,
    })),
    // The work nobody has is a line of its own: it is somebody's to hand out.
    { key: "unassigned", name: words.unassigned, openNow: unassigned.openNow, closed: unassigned.closed, average: null },
  ];
  const withSomeone = members.reduce((sum, line) => sum + line.openNow, 0);
  const closed = people.reduce((sum, line) => sum + line.closed, 0);

  return (
    <div className="space-y-4">
      <Headlines
        label={text.tab.workload}
        items={[
          { label: words.withSomeone, value: formatCount(withSomeone), hint: words.withSomeoneHint, testId: "figure-with-someone" },
          { label: words.withNoOne, value: formatCount(unassigned.openNow), hint: words.withNoOneHint, testId: "figure-with-no-one" },
          { label: words.closed, value: formatCount(closed), hint: words.closedHint, testId: "figure-closed" },
        ]}
      />

      <ChartCard
        testId="chart-workload"
        title={words.perPerson}
        hint={words.perPersonHint}
        rows={chartRows(people, (line) => [line.openNow, line.closed], {
          none: text.noLine.other,
          others: (count) => fill(text.others, { count }),
        }, 14)}
        series={[words.openNow, words.closedInPeriod]}
        empty={words.perPersonHint}
        table={{
          columns: [words.person, words.openNow, words.closedInPeriod, words.averageToClose],
          rows: people.map((line) => ({
            id: line.key,
            cells: [
              line.name,
              formatCount(line.openNow),
              formatCount(line.closed),
              formatDays(line.average, { day: text.day, days: text.days, none: text.noTime }),
            ],
          })),
        }}
      />
    </div>
  );
}
