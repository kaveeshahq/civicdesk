"use client";

import { useId } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { ArrowRight, BellOff, LifeBuoy, Plus } from "lucide-react";
import { toast } from "sonner";

import { HeldRow } from "@/components/assets/held-row";
import { CaseFormSheet } from "@/components/cases/case-form-sheet";
import { CaseRow, CaseRowSkeleton } from "@/components/cases/case-row";
import { DisruptionNotice } from "@/components/incidents/disruption-notice";
import { NotificationRow, NotificationRowSkeleton } from "@/components/notifications/notification-row";
import { EmptyState } from "@/components/states/empty-state";
import { StatusBadge } from "@/components/status-badge";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import type { Notification } from "@/lib/api/types";
import { useHeldEquipment } from "@/lib/assets/queries";
import { inRegister } from "@/lib/assets/rules";
import { useSessionUser } from "@/lib/auth/session-context";
import { useCasePreview, useOverview } from "@/lib/cases/queries";
import { caseReader, viewsFor, type CaseView } from "@/lib/cases/rules";
import { badgeCount, firstName, formatDay, partOfDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useMarkRead, useNotifications } from "@/lib/notifications/queries";
import { routes } from "@/lib/routes";
import { useNow } from "@/lib/use-now";
import { usePanel } from "@/lib/use-panel";

/**
 * The first screen inside an institution. It shows what this person came to do: someone
 * who reports problems gets a big button and their own cases; IT staff get their queue;
 * whoever approves gets what waits for their decision.
 */
export function HomeScreen() {
  const t = useT();
  const user = useSessionUser();
  const router = useRouter();
  const { institutionId, institution, membership, roles, can } = useWorkspace();
  const now = useNow();
  const id = useId();
  const unread = useNotifications(institutionId, "unread", 5);
  const markRead = useMarkRead(institutionId);
  const waiting = unread.data?.pages[0]?.content ?? [];
  const reportForm = usePanel<null>();

  const mayReport = can("institution.case.report");
  const reader = caseReader(membership.membershipId, can);
  const mayCount = can("institution.report.view");
  const showCaseNumbers = mayReport && reader.seesOthers && mayCount;
  const seesRegister = can("institution.asset.view");
  const showAssetNumbers = mayCount && (seesRegister || can("institution.asset.view-department"));
  const handlesIncidents = can("institution.incident.view");
  const decidesProcurement =
    can("institution.procurement.approve") || can("institution.procurement.approve-department");
  const greeting = now > 0 ? t.home[partOfDay(new Date(now).getHours())] : t.home.morning;

  function follow(notification: Notification) {
    markRead.mutate(notification.id);
  }

  const reportButton = (
    <Button onClick={() => reportForm.show(null)}>
      <Plus aria-hidden="true" />
      {t.home.report}
    </Button>
  );

  return (
    <div className="space-y-8">
      <header className="flex flex-wrap items-start justify-between gap-x-6 gap-y-4">
        <div className="min-w-0 space-y-2">
          <h1 className="text-2xl font-semibold tracking-tight text-balance sm:text-3xl">
            {fill(greeting, { name: firstName(user.displayName) })}
          </h1>
          <p className="text-sm leading-relaxed text-muted-foreground">
            {fill(t.home.subtitle, { institution: institution?.name ?? t.app.name })}
          </p>
          <ul className="flex flex-wrap gap-1.5 pt-1" aria-label={t.userMenu.roles}>
            {roles.map((role) => (
              <li key={role}>
                <StatusBadge tone="info">{t.roles[role] ?? role}</StatusBadge>
              </li>
            ))}
          </ul>
        </div>
        {/* IT staff report now and then; for everyone else it is the main thing, and gets a box of its own below. */}
        {mayReport && reader.canManage && reportButton}
      </header>

      {/* Before anyone reports: what IT staff already know about. They themselves get it as numbers below. */}
      {!handlesIncidents && <DisruptionNotice where="home" />}

      {mayReport && !reader.canManage && (
        <section className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-primary/30 bg-primary/5 p-4 sm:p-5">
          <div className="flex min-w-0 items-start gap-3">
            <span
              aria-hidden="true"
              className="flex size-10 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary"
            >
              <LifeBuoy className="size-5" />
            </span>
            <p className="max-w-xl text-sm leading-relaxed">{t.home.reportBody}</p>
          </div>
          {reportButton}
        </section>
      )}

      {handlesIncidents && mayCount && <IncidentNumbers />}
      {showCaseNumbers && <CaseNumbers />}
      {can("institution.transfer.view") && mayCount && <TransferNumbers />}
      {showAssetNumbers && <AssetNumbers alone={!showCaseNumbers} />}
      {mayCount && (decidesProcurement || can("institution.procurement.manage")) && <ProcurementNumbers />}

      {mayReport && (
        <div className="grid items-start gap-5 xl:grid-cols-2">
          {reader.seesOthers && reader.canApprove && (
            <CasePreview view="approval" title={t.home.lists.approval} empty={t.home.lists.approvalEmpty} />
          )}
          {reader.canManage && (
            <>
              <CasePreview view="assigned" title={t.home.lists.assigned} empty={t.home.lists.assignedEmpty} />
              <CasePreview view="unassigned" title={t.home.lists.unassigned} empty={t.home.lists.unassignedEmpty} />
            </>
          )}
          {!reader.canManage && <CasePreview view="mine" title={t.home.lists.mine} empty={t.home.lists.mineEmpty} />}
        </div>
      )}

      {/* Whoever keeps the register finds their own equipment there; everyone else finds it here. */}
      {can("institution.asset.view-own") && !seesRegister && <YourEquipment />}

      <section aria-labelledby={`${id}-new`} className="overflow-hidden rounded-xl border bg-card">
        <div className="flex items-center justify-between gap-3 border-b px-4 py-3">
          <h2 id={`${id}-new`} className="text-base font-semibold">
            {t.home.newForYou}
          </h2>
          <Button asChild variant="ghost" size="sm">
            <Link href={routes.notifications(institutionId)}>
              {t.home.seeAll}
              <ArrowRight aria-hidden="true" />
            </Link>
          </Button>
        </div>
        {unread.isPending ? (
          <div role="status" aria-label={t.app.loading} className="divide-y">
            <NotificationRowSkeleton />
            <NotificationRowSkeleton />
          </div>
        ) : waiting.length === 0 ? (
          <EmptyState icon={BellOff} title={t.home.nothingNew} className="py-10">
            {t.home.nothingNewBody}
          </EmptyState>
        ) : (
          <ul className="divide-y">
            {waiting.map((notification) => (
              <li key={notification.id}>
                <NotificationRow institutionId={institutionId} notification={notification} onOpen={follow} />
              </li>
            ))}
          </ul>
        )}
      </section>

      {mayReport && (
        <CaseFormSheet
          key={reportForm.seq}
          open={reportForm.open}
          onClose={reportForm.hide}
          existing={null}
          onSaved={(saved) => {
            reportForm.hide();
            toast.success(fill(t.cases.form.reported, { number: saved.caseNumber }));
            router.push(routes.case(institutionId, saved.id));
          }}
        />
      )}
    </div>
  );
}

/** The headline numbers about cases. Each one leads to exactly the cases it counts. */
function CaseNumbers() {
  const t = useT();
  const id = useId();
  const { institutionId, membership, can } = useWorkspace();
  const views = viewsFor(caseReader(membership.membershipId, can));
  const overview = useOverview(institutionId);
  const numbers = overview.data?.cases;

  if (overview.isSuccess && !numbers) {
    // Somebody who manages a department but is placed in none has nothing to count.
    return null;
  }
  const tiles: Tile[] = [
    { key: "open", label: t.home.open, value: numbers?.open, href: routes.cases(institutionId) },
    {
      key: "unassigned",
      label: t.home.unassigned,
      value: numbers?.unassigned,
      href: views.includes("unassigned") ? routes.casesWith(institutionId, { view: "unassigned" }) : null,
    },
    {
      key: "approval",
      label: t.home.awaitingApproval,
      value: numbers?.awaitingApproval,
      href: views.includes("approval") ? routes.casesWith(institutionId, { view: "approval" }) : null,
    },
  ];

  return (
    <section aria-labelledby={`${id}-numbers`} className="space-y-3">
      <h2 id={`${id}-numbers`} className="text-base font-semibold">
        {numbers?.department ? fill(t.home.numbersOf, { department: numbers.department.name }) : t.home.numbers}
      </h2>
      {overview.isError ? (
        <p role="alert" className="flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
          {t.home.numbersFailed}
          <Button variant="outline" size="sm" className="h-8" onClick={() => void overview.refetch()}>
            {t.common.tryAgain}
          </Button>
        </p>
      ) : (
        <Tiles tiles={tiles} />
      )}
    </section>
  );
}

interface Tile {
  key: string;
  label: string;
  value: number | undefined;
  /** Where the number leads: exactly the records it counts. None when this person has no such list. */
  href: string | null;
}

function Tiles({ tiles }: { tiles: readonly Tile[] }) {
  return (
    <ul className="grid gap-3 sm:grid-cols-3">
      {tiles.map((tile) => {
        const body = (
          <>
            <span className="block text-3xl font-semibold tabular-nums" data-testid={`number-${tile.key}`}>
              {tile.value === undefined ? <Skeleton className="h-9 w-12" /> : tile.value}
            </span>
            <span className="mt-1 block text-sm text-muted-foreground">{tile.label}</span>
          </>
        );
        return (
          <li key={tile.key}>
            {tile.href ? (
              <Link
                href={tile.href}
                className="block h-full rounded-xl border bg-card p-4 outline-none transition-colors hover:border-primary/40 hover:bg-accent/40 focus-visible:ring-3 focus-visible:ring-ring/50"
              >
                {body}
              </Link>
            ) : (
              <div className="h-full rounded-xl border bg-card p-4">{body}</div>
            )}
          </li>
        );
      })}
    </ul>
  );
}

/** What is disrupted right now, for IT staff. Each number leads to exactly those incidents. */
function IncidentNumbers() {
  const t = useT();
  const id = useId();
  const { institutionId } = useWorkspace();
  const overview = useOverview(institutionId);
  const numbers = overview.data?.incidents;

  // When the numbers cannot be loaded at all, the cases below already say so.
  if (overview.isError || (overview.isSuccess && !numbers)) {
    return null;
  }
  return (
    <section aria-labelledby={`${id}-incidents`} className="space-y-3">
      <h2 id={`${id}-incidents`} className="text-base font-semibold">
        {t.home.incidentNumbers}
      </h2>
      <Tiles
        tiles={[
          {
            key: "incidents-current",
            label: t.home.incidentsCurrent,
            value: numbers?.current,
            href: routes.incidents(institutionId),
          },
          {
            key: "incidents-major",
            label: t.home.incidentsMajor,
            value: numbers?.major,
            href: routes.incidentsWith(institutionId, { major: "yes" }),
          },
        ]}
      />
    </section>
  );
}

/** Equipment on the move, for those who look after transfers. Each number leads to its list. */
function TransferNumbers() {
  const t = useT();
  const id = useId();
  const { institutionId } = useWorkspace();
  const overview = useOverview(institutionId);
  const numbers = overview.data?.transfers;

  // When the numbers cannot be loaded at all, the cases above already say so.
  if (overview.isError || (overview.isSuccess && !numbers)) {
    return null;
  }
  return (
    <section aria-labelledby={`${id}-transfers`} className="space-y-3">
      <h2 id={`${id}-transfers`} className="text-base font-semibold">
        {t.home.transferNumbers}
      </h2>
      <Tiles
        tiles={[
          {
            key: "transfers-waiting",
            label: t.home.transfersWaiting,
            value: numbers?.waitingToLeave,
            href: routes.transfersWith(institutionId, { view: "waiting" }),
          },
          {
            key: "transfers-on-the-way",
            label: t.home.transfersOnTheWay,
            value: numbers?.onTheWay,
            href: routes.transfersWith(institutionId, { view: "onTheWay" }),
          },
        ]}
      />
    </section>
  );
}

/**
 * The register in three numbers, for those who keep it. Someone who manages a department
 * gets the numbers of that department's equipment instead.
 */
function AssetNumbers({ alone }: { /** No other numbers are shown, so this section says when they cannot be loaded. */ alone: boolean }) {
  const t = useT();
  const id = useId();
  const { institutionId, can } = useWorkspace();
  const seesRegister = can("institution.asset.view");
  const overview = useOverview(institutionId);
  const numbers = overview.data?.assets;

  if ((overview.isError && !alone) || (overview.isSuccess && !numbers)) {
    // Somebody who manages a department but is placed in none has nothing to count.
    return null;
  }
  const tiles: Tile[] = [
    {
      key: "assets-in-register",
      label: t.home.assetsInRegister,
      value: numbers?.inRegister,
      href: routes.assets(institutionId),
    },
    {
      key: "assets-under-repair",
      label: t.home.assetsUnderRepair,
      value: numbers?.underRepair,
      href: seesRegister ? routes.assetsWith(institutionId, { view: "underRepair" }) : routes.assets(institutionId),
    },
    // Warranties are the business of those who keep the register: the nearest to their end come first.
    ...(seesRegister
      ? [
          {
            key: "assets-warranty-soon",
            label: t.home.assetsWarrantySoon,
            value: overview.isSuccess ? (numbers?.warrantyEndingSoon ?? 0) : undefined,
            href: routes.assetsWith(institutionId, { warranty: "UNDER_WARRANTY", sort: "warranty" }),
          },
        ]
      : []),
  ];

  return (
    <section aria-labelledby={`${id}-assets`} className="space-y-3">
      <h2 id={`${id}-assets`} className="text-base font-semibold">
        {numbers?.department ? fill(t.home.assetNumbersOf, { department: numbers.department.name }) : t.home.assetNumbers}
      </h2>
      {overview.isError ? (
        <p role="alert" className="flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
          {t.home.numbersFailed}
          <Button variant="outline" size="sm" className="h-8" onClick={() => void overview.refetch()}>
            {t.common.tryAgain}
          </Button>
        </p>
      ) : (
        <Tiles tiles={tiles} />
      )}
    </section>
  );
}

/**
 * Procurement for those who have something to do about it: whoever decides gets what waits
 * for a decision, whoever looks after procurement what is to be ordered and what is on its
 * way. Each number leads to exactly the requests it counts.
 */
function ProcurementNumbers() {
  const t = useT();
  const id = useId();
  const { institutionId, can } = useWorkspace();
  const decides = can("institution.procurement.approve") || can("institution.procurement.approve-department");
  const manages = can("institution.procurement.manage");
  const overview = useOverview(institutionId);
  const numbers = overview.data?.procurement;

  // When the numbers cannot be loaded at all, the sections above already say so. Somebody
  // who manages a department but is placed in none has nothing to count.
  if (overview.isError || (overview.isSuccess && !numbers)) {
    return null;
  }
  const tiles: Tile[] = [
    ...(decides
      ? [
          {
            key: "procurement-deciding",
            label: t.home.procurementDeciding,
            value: numbers?.awaitingDecision,
            href: routes.procurementWith(institutionId, { view: "deciding" }),
          },
        ]
      : []),
    ...(manages
      ? [
          {
            key: "procurement-to-order",
            label: t.home.procurementToOrder,
            value: numbers?.awaitingOrder,
            href: routes.procurementWith(institutionId, { view: "toOrder" }),
          },
          {
            key: "procurement-on-order",
            label: t.home.procurementOnOrder,
            value: numbers?.awaitingDelivery,
            href: routes.procurementWith(institutionId, { view: "onOrder" }),
          },
        ]
      : []),
  ];

  return (
    <section aria-labelledby={`${id}-procurement`} className="space-y-3">
      <h2 id={`${id}-procurement`} className="text-base font-semibold">
        {numbers?.department
          ? fill(t.home.procurementNumbersOf, { department: numbers.department.name })
          : t.home.procurementNumbers}
      </h2>
      <Tiles tiles={tiles} />
    </section>
  );
}

/** How many pieces of equipment the home page shows before it points to the full list. */
const EQUIPMENT_SHOWN = 3;

/**
 * The equipment in this person's care. Shown only when there is some: most people come to
 * the home page for something else.
 */
function YourEquipment() {
  const t = useT();
  const id = useId();
  const { institutionId } = useWorkspace();
  const held = useHeldEquipment(institutionId);
  const rows = (held.data ?? []).filter((asset) => inRegister(asset.status));

  if (rows.length === 0) {
    return null;
  }
  return (
    <section aria-labelledby={`${id}-equipment`} className="overflow-hidden rounded-xl border bg-card" data-testid="your-equipment">
      <div className="flex items-center justify-between gap-3 border-b px-4 py-3">
        <h2 id={`${id}-equipment`} className="flex min-w-0 items-center gap-2 text-base font-semibold">
          {t.home.equipment.title}
          {badgeCount(rows.length) && <StatusBadge tone="info">{badgeCount(rows.length)}</StatusBadge>}
        </h2>
        <Button asChild variant="ghost" size="sm" className="shrink-0">
          <Link href={routes.assets(institutionId)}>
            {t.home.equipment.seeAll}
            <span className="sr-only">: {t.home.equipment.title}</span>
            <ArrowRight aria-hidden="true" />
          </Link>
        </Button>
      </div>
      <ul className="divide-y">
        {rows.slice(0, EQUIPMENT_SHOWN).map((item) => (
          <li key={item.id}>
            <HeldRow item={item} since={fill(t.assets.mine.since, { day: formatDay(item.assignedOn) })} />
          </li>
        ))}
      </ul>
    </section>
  );
}

/** The first few cases of one kind, with the way to all of them. */
function CasePreview({ view, title, empty }: { view: CaseView; title: string; empty: string }) {
  const t = useT();
  const id = useId();
  const { institutionId, membership, can } = useWorkspace();
  const reader = caseReader(membership.membershipId, can);
  const preview = useCasePreview(institutionId, membership.membershipId, view);
  const rows = preview.data?.content ?? [];
  const total = preview.data?.page.totalElements ?? 0;
  // Someone who only sees their own cases has no view called "mine": the plain list is theirs already.
  const all = viewsFor(reader).includes(view) ? routes.casesWith(institutionId, { view }) : routes.cases(institutionId);

  return (
    <section aria-labelledby={`${id}-title`} className="overflow-hidden rounded-xl border bg-card" data-testid={`preview-${view}`}>
      <div className="flex items-center justify-between gap-3 border-b px-4 py-3">
        <h2 id={`${id}-title`} className="flex min-w-0 items-center gap-2 text-base font-semibold">
          <span className="min-w-0 text-balance">{title}</span>
          {badgeCount(total) && <StatusBadge tone="info">{badgeCount(total)}</StatusBadge>}
        </h2>
        <Button asChild variant="ghost" size="sm" className="shrink-0">
          <Link href={all}>
            {t.home.lists.seeAll}
            <span className="sr-only">: {title}</span>
            <ArrowRight aria-hidden="true" />
          </Link>
        </Button>
      </div>
      {preview.isPending ? (
        <div role="status" aria-label={t.app.loading} className="divide-y">
          <CaseRowSkeleton />
          <CaseRowSkeleton />
        </div>
      ) : preview.isError ? (
        <p role="alert" className="flex flex-wrap items-center gap-3 px-4 py-6 text-sm text-muted-foreground">
          {t.home.lists.loadFailed}
          <Button variant="outline" size="sm" className="h-8" onClick={() => void preview.refetch()}>
            {t.common.tryAgain}
          </Button>
        </p>
      ) : rows.length === 0 ? (
        <p className="px-4 py-6 text-sm leading-relaxed text-muted-foreground">{empty}</p>
      ) : (
        <ul className="divide-y">
          {rows.map((item) => (
            <li key={item.id}>
              <CaseRow institutionId={institutionId} item={item} showPeople={reader.seesOthers} />
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
