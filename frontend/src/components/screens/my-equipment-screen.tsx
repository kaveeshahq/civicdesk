"use client";

import { useId, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Boxes, LifeBuoy, PackageOpen } from "lucide-react";
import { toast } from "sonner";

import { HeldRow } from "@/components/assets/held-row";
import { CaseFormSheet } from "@/components/cases/case-form-sheet";
import type { ChosenEquipment } from "@/components/cases/equipment-picker";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { PageHeader } from "@/components/page-header";
import { EmptyState } from "@/components/states/empty-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { Button } from "@/components/ui/button";
import { useDepartmentEquipment, useHeldEquipment } from "@/lib/assets/queries";
import { inRegister } from "@/lib/assets/rules";
import { formatDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { usePanel } from "@/lib/use-panel";

/**
 * The equipment in a person's own care, with a button to report a problem right next to
 * each piece. A Department Manager also sees what was given out to their department.
 */
export function MyEquipmentScreen() {
  const t = useT();
  const text = t.assets.mine;
  const router = useRouter();
  const { institutionId, institution, can } = useWorkspace();
  const mayHold = can("institution.asset.view-own");
  const seesDepartment = can("institution.asset.view-department");
  const seesRegister = can("institution.asset.view");
  const mayReport = can("institution.case.report");
  const held = useHeldEquipment(institutionId, mayHold);
  const reportForm = usePanel<ChosenEquipment>();

  if (!mayHold && !seesDepartment) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }

  const rows = (held.data ?? []).filter((asset) => inRegister(asset.status));

  return (
    <>
      <PageHeader
        title={text.title}
        description={fill(text.subtitle, { institution: institution?.name ?? "" })}
        actions={
          seesRegister ? (
            <Button asChild variant="outline">
              <Link href={routes.assets(institutionId)}>
                <Boxes aria-hidden="true" />
                {text.register}
              </Link>
            </Button>
          ) : undefined
        }
      />

      {mayHold && (
        <ListFrame
          label={text.listLabel}
          pending={held.isPending}
          error={held.isError && !held.data ? held.error : null}
          loadFailedTitle={text.loadFailed}
          onRetry={() => void held.refetch()}
          retrying={held.isFetching}
          updating={false}
          empty={
            rows.length > 0 ? null : (
              <EmptyState icon={PackageOpen} title={text.emptyTitle}>
                {text.emptyBody}
              </EmptyState>
            )
          }
        >
          <ul className="divide-y">
            {rows.map((item) => (
              <li key={item.id}>
                <HeldRow
                  item={item}
                  href={seesRegister ? routes.asset(institutionId, item.id) : null}
                  since={fill(text.since, { day: formatDay(item.assignedOn) })}
                  action={
                    mayReport ? (
                      <Button
                        variant="outline"
                        size="sm"
                        className="h-9"
                        aria-label={fill(text.reportNamed, { name: item.description })}
                        onClick={() =>
                          reportForm.show({ id: item.id, assetNumber: item.assetNumber, description: item.description })
                        }
                      >
                        <LifeBuoy aria-hidden="true" />
                        {text.report}
                      </Button>
                    ) : undefined
                  }
                />
              </li>
            ))}
          </ul>
        </ListFrame>
      )}

      {seesDepartment && <DepartmentEquipment />}

      {mayReport && (
        <CaseFormSheet
          key={reportForm.seq}
          open={reportForm.open}
          onClose={reportForm.hide}
          existing={null}
          about={reportForm.target}
          onSaved={(saved) => {
            reportForm.hide();
            toast.success(fill(t.cases.form.reported, { number: saved.caseNumber }));
            router.push(routes.case(institutionId, saved.id));
          }}
        />
      )}
    </>
  );
}

/** What was given out to the reader's own department, a page at a time. */
function DepartmentEquipment() {
  const t = useT();
  const text = t.assets.mine.department;
  const id = useId();
  const { institutionId, can } = useWorkspace();
  const seesRegister = can("institution.asset.view");
  // Kept here, not in the address: it is the second list of the page, and the address belongs to the page.
  const [page, setPage] = useState(1);
  const list = useDepartmentEquipment(institutionId, page);
  const rows = list.data?.content ?? [];

  return (
    <section aria-labelledby={`${id}-title`} className="mt-8" data-testid="department-equipment">
      <h2 id={`${id}-title`} className="text-lg font-semibold tracking-tight">
        {text.title}
      </h2>
      <p className="mt-1 mb-4 max-w-2xl text-sm leading-relaxed text-muted-foreground">{text.body}</p>
      <ListFrame
        label={text.title}
        pending={list.isPending}
        error={list.isError && !list.data ? list.error : null}
        loadFailedTitle={text.loadFailed}
        onRetry={() => void list.refetch()}
        retrying={list.isFetching}
        updating={list.isPlaceholderData}
        empty={rows.length > 0 ? null : <p className="px-4 py-6 text-sm text-muted-foreground">{text.empty}</p>}
      >
        <ul className="divide-y">
          {rows.map((item) => (
            <li key={item.id}>
              <HeldRow
                item={item}
                href={seesRegister ? routes.asset(institutionId, item.id) : null}
                who={item.holder?.name ?? text.shared}
                since={fill(text.since, { day: formatDay(item.assignedOn) })}
              />
            </li>
          ))}
        </ul>
      </ListFrame>
      {list.data && <Pager page={list.data.page} shown={rows.length} onPage={setPage} />}
    </section>
  );
}
