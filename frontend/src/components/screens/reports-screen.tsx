"use client";

import { useId, useState, type ReactNode } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { Download } from "lucide-react";
import { toast } from "sonner";
import { cn } from "cn";

import { FilterSelect } from "@/components/lists/filter-select";
import { ViewPills } from "@/components/lists/view-pills";
import { Notice } from "@/components/notice";
import { PageHeader } from "@/components/page-header";
import { AssetsReport } from "@/components/reports/assets-report";
import { BreakdownsReport } from "@/components/reports/breakdowns-report";
import { CasesReport } from "@/components/reports/cases-report";
import { MaintenanceReport } from "@/components/reports/maintenance-report";
import { TurnaroundReport } from "@/components/reports/turnaround-report";
import { WorkloadReport } from "@/components/reports/workload-report";
import { ErrorState } from "@/components/states/error-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Skeleton } from "@/components/ui/skeleton";
import { Spinner } from "@/components/ui/spinner";
import { describeError } from "@/lib/api/error-messages";
import type {
  AssetReport,
  BreakdownReport,
  CaseReport,
  MaintenanceReport as MaintenanceData,
  ReportPeriod,
  ReportScope,
  TurnaroundReport as TurnaroundData,
  WorkloadReport as WorkloadData,
} from "@/lib/api/types";
import { saveBlob } from "@/lib/files/save";
import { formatDay, todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { readChoice, readDay, readId, withListParams } from "@/lib/list-params";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { downloadReport, useReport, type ReportQuery } from "@/lib/reports/queries";
import {
  addDays,
  PERIODS,
  periodDays,
  periodProblem,
  REPORT_TAKES,
  reportsFor,
  seesWholeInstitution,
  type ReportName,
} from "@/lib/reports/rules";
import { routes } from "@/lib/routes";
import { useUnitChoices } from "@/lib/structure/queries";
import { useListParams } from "@/lib/use-list-params";
import { useNow } from "@/lib/use-now";

/**
 * The reports of an institution: one page, one tab per report, and only the tabs this
 * person's role opens. The period and what a report is narrowed to live in the address, so
 * a link shows someone else the very same numbers.
 */
export function ReportsScreen() {
  const t = useT();
  const text = t.reports;
  const id = useId();
  const pathname = usePathname();
  const { institutionId, institution, can } = useWorkspace();
  const { params, set } = useListParams();
  const [downloading, setDownloading] = useState(false);
  const now = useNow();
  // Empty until the page runs in the browser: only there is "today" the reader's today.
  const today = now === 0 ? "" : todayAsDay(new Date(now));

  const reports = reportsFor(can);
  const report = readChoice(params.get("report"), reports) ?? reports[0];
  const takes = report ? REPORT_TAKES[report] : { period: false, units: false };
  const whole = report ? seesWholeInstitution(report, can) : false;

  const period = readChoice(params.get("period"), PERIODS) ?? "30d";
  const own = { from: readDay(params.get("from")), to: readDay(params.get("to")) };
  const problem = takes.period && period === "own" && today ? periodProblem(own.from, own.to, today) : null;
  // A reader kept to their own department is given it without asking; asking would be refused.
  const department = takes.units && whole ? readId(params.get("department")) : null;
  const location = takes.units ? readId(params.get("location")) : null;
  const query: ReportQuery = {
    ...(takes.period && today ? periodDays(period, own, today) : {}),
    ...(department ? { departmentId: department } : {}),
    ...(location ? { locationId: location } : {}),
  };
  const ready = Boolean(report) && today !== "" && !problem;

  const departments = useUnitChoices(institutionId, "departments", Boolean(report) && takes.units && whole);
  const locations = useUnitChoices(institutionId, "locations", Boolean(report) && takes.units);

  if (!report) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }

  async function download(name: ReportName) {
    setDownloading(true);
    try {
      const file = await downloadReport(institutionId, name, query);
      saveBlob(file.blob, file.fileName ?? `civicdesk-${name}.csv`);
      toast.success(file.fileName ? fill(text.downloaded, { file: file.fileName }) : text.downloadedPlain);
    } catch (error) {
      toast.error(text.downloadFailed, { description: describeError(error, t) });
    } finally {
      setDownloading(false);
    }
  }

  const by = params.get("by");
  const measure = params.get("measure");
  const onBy = (value: string) => set({ by: value }, { replace: true });
  const onMeasure = (value: string) => set({ measure: value === "count" ? null : value }, { replace: true });
  const shared = { institutionId, query, enabled: ready, limited: !whole };

  return (
    <>
      <PageHeader
        title={text.title}
        description={fill(text.subtitle, { institution: institution?.name ?? "" })}
        actions={
          <Button variant="outline" disabled={!ready || downloading} onClick={() => download(report)}>
            {downloading ? <Spinner aria-hidden="true" /> : <Download aria-hidden="true" />}
            {downloading ? text.downloading : text.download}
          </Button>
        }
      />

      {reports.length > 1 && (
        <nav aria-label={text.tabs} className="-mx-1 mb-4 overflow-x-auto border-b px-1">
          <ul className="flex gap-1">
            {reports.map((name) => (
              <li key={name}>
                <Link
                  // The period and what is narrowed stay; how one report is split means nothing to the next.
                  href={withListParams(pathname, params.toString(), {
                    report: name === reports[0] ? null : name,
                    by: null,
                    measure: null,
                  })}
                  scroll={false}
                  aria-current={name === report ? "page" : undefined}
                  className={cn(
                    "-mb-px flex h-10 items-center rounded-t-md border-b-2 px-3 text-sm font-medium whitespace-nowrap outline-none focus-visible:ring-3 focus-visible:ring-ring/50",
                    name === report
                      ? "border-primary text-primary"
                      : "border-transparent text-muted-foreground hover:border-border hover:text-foreground",
                  )}
                >
                  {text.tab[name]}
                </Link>
              </li>
            ))}
          </ul>
        </nav>
      )}

      <p className="mb-4 text-sm leading-relaxed text-muted-foreground">{text.about[report]}</p>

      {takes.period && (
        <ViewPills
          label={text.period}
          views={PERIODS}
          current={period}
          labels={text.periods}
          onChoose={(option) => {
            if (option !== "own") {
              set({ period: option === "30d" ? null : option, from: null, to: null });
              return;
            }
            // The fields start at the days on screen now, so choosing changes nothing by itself.
            const shown = periodDays(period, own, today);
            set({ period: option, from: shown.from ?? addDays(shown.to ?? today, -29), to: shown.to ?? today });
          }}
        />
      )}

      {takes.period && period === "own" && (
        <div className="mb-4 space-y-2">
          <div className="flex flex-col gap-2 sm:flex-row sm:items-end">
            <label className="flex flex-col gap-1 text-sm font-medium">
              <span>{text.from}</span>
              <Input
                type="date"
                className="sm:w-44"
                value={own.from ?? ""}
                max={own.to ?? today}
                aria-invalid={problem ? true : undefined}
                aria-describedby={`${id}-period`}
                onChange={(event) => set({ from: event.target.value || null }, { replace: true })}
              />
            </label>
            <label className="flex flex-col gap-1 text-sm font-medium">
              <span>{text.to}</span>
              <Input
                type="date"
                className="sm:w-44"
                value={own.to ?? ""}
                max={today}
                aria-invalid={problem ? true : undefined}
                aria-describedby={`${id}-period`}
                onChange={(event) => set({ to: event.target.value || null }, { replace: true })}
              />
            </label>
          </div>
          <p id={`${id}-period`} className={cn("text-xs", problem ? "font-medium text-destructive" : "text-muted-foreground")}>
            {problem ? <span role="alert">{text.periodProblem[problem]}</span> : text.ownHint}
          </p>
        </div>
      )}

      {takes.units && (
        <div role="group" aria-label={text.filters} className="mb-4 flex flex-col gap-2 sm:flex-row sm:flex-wrap">
          {whole && (
            <FilterSelect
              label={text.departmentFilter}
              value={department}
              onChange={(value) => set({ department: value })}
              anyLabel={text.anyDepartment}
              options={(departments.data?.content ?? []).map((unit) => ({ value: unit.id, label: unit.name }))}
            />
          )}
          <FilterSelect
            label={text.locationFilter}
            value={location}
            onChange={(value) => set({ location: value })}
            anyLabel={text.anyLocation}
            options={(locations.data?.content ?? []).map((unit) => ({ value: unit.id, label: unit.name }))}
          />
        </div>
      )}

      {!problem && report === "cases" && (
        <ReportBody<CaseReport> key={report} report={report} {...shared}>
          {(data) => <CasesReport data={data} by={by} onBy={onBy} />}
        </ReportBody>
      )}
      {!problem && report === "repair-turnaround" && (
        <ReportBody<TurnaroundData> key={report} report={report} {...shared}>
          {(data) => <TurnaroundReport data={data} />}
        </ReportBody>
      )}
      {!problem && report === "breakdowns" && (
        <ReportBody<BreakdownReport> key={report} report={report} {...shared}>
          {(data) => (
            <BreakdownsReport
              data={data}
              by={by}
              onBy={onBy}
              institutionId={institutionId}
              linkAssets={can("institution.asset.view") || can("institution.asset.view-department")}
            />
          )}
        </ReportBody>
      )}
      {!problem && report === "workload" && (
        <ReportBody<WorkloadData> key={report} report={report} {...shared}>
          {(data) => <WorkloadReport data={data} />}
        </ReportBody>
      )}
      {!problem && report === "assets" && (
        <ReportBody<AssetReport> key={report} report={report} {...shared}>
          {(data) => <AssetsReport data={data} by={by} onBy={onBy} measure={measure} onMeasure={onMeasure} />}
        </ReportBody>
      )}
      {!problem && report === "maintenance" && (
        <ReportBody<MaintenanceData> key={report} report={report} {...shared}>
          {(data) => <MaintenanceReport data={data} by={by} onBy={onBy} measure={measure} onMeasure={onMeasure} />}
        </ReportBody>
      )}
    </>
  );
}

/**
 * One report, from asking for it to showing it: grey bars while it is counted, why and a
 * way to try again when it could not be, and above the numbers what they cover.
 */
function ReportBody<T extends { scope?: ReportScope; period?: ReportPeriod; asOf?: string }>({
  institutionId,
  report,
  query,
  enabled,
  limited,
  children,
}: {
  institutionId: string;
  report: ReportName;
  query: ReportQuery;
  enabled: boolean;
  /** This reader is kept to their own department. */
  limited: boolean;
  children: (data: T) => ReactNode;
}) {
  const t = useT();
  const text = t.reports;
  const result = useReport<T>(institutionId, report, query, enabled);
  const data = result.data;
  // Older numbers stay on screen, dimmed, while the newly chosen ones are counted.
  const updating = result.isPlaceholderData && result.isFetching;
  const own = limited ? data?.scope?.department : null;

  return (
    <section aria-label={text.tab[report]} aria-busy={!data || updating} data-testid="report">
      {data ? (
        <div className={cn("space-y-4 transition-opacity", updating && "opacity-60")}>
          {updating && (
            <p className="sr-only" role="status">
              {text.updating}
            </p>
          )}
          {own && (
            <Notice title={fill(text.ownDepartment, { department: own.name })}>
              {report === "assets" ? text.ownDepartmentAssets : text.ownDepartmentHint}
            </Notice>
          )}
          <p className="text-sm text-muted-foreground" data-testid="report-covers">
            {data.period
              ? fill(text.covers, { from: formatDay(data.period.from), to: formatDay(data.period.to) })
              : fill(text.coversToday, { day: formatDay(data.asOf) })}
          </p>
          {children(data)}
        </div>
      ) : result.isError ? (
        <ErrorState
          title={text.loadFailed}
          error={result.error}
          onRetry={() => result.refetch()}
          retrying={result.isFetching}
        />
      ) : (
        <div role="status" aria-label={t.app.loading} className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            <Skeleton className="h-24 rounded-xl" />
            <Skeleton className="h-24 rounded-xl" />
            <Skeleton className="hidden h-24 rounded-xl lg:block" />
          </div>
          <Skeleton className="h-72 w-full rounded-xl" />
        </div>
      )}
    </section>
  );
}
