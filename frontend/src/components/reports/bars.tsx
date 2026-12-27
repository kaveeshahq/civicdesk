"use client";

import { useEffect, useRef, useState } from "react";
import { Bar, BarChart, LabelList, Tooltip, XAxis, YAxis } from "recharts";

import { formatCount, nameLines, type ChartRow } from "@/lib/reports/rules";

/** The colours of the first and the second series; set for light and dark in globals.css. */
const SERIES_COLOURS = ["var(--series-1)", "var(--series-2)"];

/** How wide an element is on screen, kept up to date as the window changes. */
function useWidth() {
  const ref = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(0);
  useEffect(() => {
    const element = ref.current;
    if (!element) {
      return;
    }
    const observer = new ResizeObserver(([entry]) => setWidth(Math.floor(entry.contentRect.width)));
    observer.observe(element);
    return () => observer.disconnect();
  }, []);
  return [ref, width] as const;
}

interface Datum {
  id: string;
  name: string;
  s0: number;
  s1?: number;
}

/**
 * Bars lying down, one row per line of a report, the largest on top as the report gives
 * them. One series, or two next to each other (opened and closed). Every bar has its number
 * written at its end, so nothing has to be read off an axis.
 *
 * The drawing is one picture to a screen reader: the table that goes with every chart is
 * where the numbers are read.
 */
export function Bars({
  label,
  rows,
  series,
  format = formatCount,
}: {
  /** Says what the picture shows, for screen readers. */
  label: string;
  rows: readonly ChartRow[];
  /** The names of the series; more than one gets a legend. */
  series: readonly string[];
  /** How a number is written at the end of its bar. */
  format?: (value: number) => string;
}) {
  const [box, width] = useWidth();
  const pair = series.length > 1;
  const height = rows.length * (pair ? 48 : 34) + 8;

  // Names get a third of the width: enough on a desk, and still room for bars on a phone.
  const namesWidth = Math.round(Math.min(210, Math.max(96, width * 0.34)));
  const nameRoom = Math.floor((namesWidth - 12) / 6.3);
  // Written with spaces that do not break, so "4.5 days" stays on one line at the end of its bar.
  const tip = (value: number) => format(value).replace(/ /g, "\u00a0");
  const longest = Math.max(1, ...rows.flatMap((row) => row.values.map((value) => tip(value).length)));
  const data: Datum[] = rows.map((row) => ({ id: row.id, name: row.name, s0: row.values[0], s1: row.values[1] }));
  const names = new Map(rows.map((row) => [row.id, row.name]));

  return (
    <div>
      {pair && (
        <ul className="mb-3 flex flex-wrap gap-x-4 gap-y-1 text-xs text-muted-foreground">
          {series.map((name, index) => (
            <li key={name} className="flex items-center gap-1.5">
              <span aria-hidden="true" className="size-2.5 rounded-xs" style={{ background: SERIES_COLOURS[index] }} />
              {name}
            </li>
          ))}
        </ul>
      )}
      <div ref={box} role="img" aria-label={label} data-testid="chart" style={{ height }}>
        {width > 0 && (
          <BarChart
            layout="vertical"
            width={width}
            height={height}
            data={data}
            accessibilityLayer={false}
            barGap={2}
            margin={{ top: 4, right: longest * 7 + 14, bottom: 4, left: 0 }}
          >
            <XAxis type="number" hide domain={[0, "dataMax"]} />
            <YAxis
              type="category"
              dataKey="id"
              width={namesWidth}
              interval={0}
              tickLine={false}
              axisLine={{ stroke: "var(--border)" }}
              tick={({ x, y, payload }) => {
                const name = names.get(String(payload.value)) ?? "";
                const lines = nameLines(name, nameRoom);
                return (
                  <text x={x} y={y} textAnchor="end" fontSize={12} fill="var(--foreground)">
                    <title>{name}</title>
                    {lines.map((line, index) => (
                      <tspan key={index} x={x} dy={index === 0 ? (lines.length > 1 ? "-0.28em" : "0.32em") : "1.2em"}>
                        {line}
                      </tspan>
                    ))}
                  </text>
                );
              }}
            />
            <Tooltip
              cursor={{ fill: "var(--muted)" }}
              isAnimationActive={false}
              content={({ active, payload }) => {
                const row = payload?.[0]?.payload as Datum | undefined;
                if (!active || !row) {
                  return null;
                }
                return (
                  <div className="max-w-64 rounded-lg border bg-popover px-3 py-2 text-xs text-popover-foreground shadow-md">
                    <p className="mb-1 font-medium">{row.name}</p>
                    <ul className="space-y-0.5">
                      {series.map((name, index) => (
                        <li key={name} className="flex items-center gap-1.5">
                          <span
                            aria-hidden="true"
                            className="size-2 rounded-xs"
                            style={{ background: SERIES_COLOURS[index] }}
                          />
                          <span className="text-muted-foreground">{name}</span>
                          <span className="ml-auto pl-3 font-medium tabular-nums">
                            {format((index === 0 ? row.s0 : row.s1) ?? 0)}
                          </span>
                        </li>
                      ))}
                    </ul>
                  </div>
                );
              }}
            />
            {series.map((name, index) => (
              <Bar
                key={name}
                name={name}
                dataKey={`s${index}`}
                fill={SERIES_COLOURS[index]}
                barSize={pair ? 14 : 18}
                // A zero is a number too: a sliver keeps its row, and its "0", on the chart.
                minPointSize={2}
                radius={[0, 4, 4, 0]}
                isAnimationActive={false}
              >
                <LabelList
                  dataKey={`s${index}`}
                  position="right"
                  offset={6}
                  fontSize={12}
                  fill="var(--foreground)"
                  formatter={(value: unknown) => tip(Number(value ?? 0))}
                />
              </Bar>
            ))}
          </BarChart>
        )}
      </div>
    </div>
  );
}
