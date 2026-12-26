"use client";

import { KeyRound, Monitor, Package, Wrench, type LucideIcon } from "lucide-react";

import { StatusBadge } from "@/components/status-badge";
import type { ProcurementKind, ProcurementStatus } from "@/lib/api/types";
import { useT } from "@/lib/messages";
import { procurementStatusTone } from "@/lib/procurement/rules";

const ICONS: Record<ProcurementKind, LucideIcon> = {
  EQUIPMENT: Monitor,
  SOFTWARE: KeyRound,
  REPAIR_SERVICE: Wrench,
  OTHER: Package,
};

/** The picture for a kind of purchase. It only decorates: the kind is always written out too. */
export function ProcurementIcon({ kind, className }: { kind: ProcurementKind; className?: string }) {
  const Icon = ICONS[kind] ?? Package;
  return <Icon aria-hidden="true" className={className} />;
}

export function ProcurementStatusBadge({ status }: { status: ProcurementStatus }) {
  const t = useT();
  return <StatusBadge tone={procurementStatusTone(status)}>{t.procurementStatus[status] ?? status}</StatusBadge>;
}

/** Says that the request waits for the person looking at it. It stands out from the stages on purpose. */
export function YourTurnBadge() {
  const t = useT();
  return (
    <span
      data-testid="your-turn"
      className="inline-flex w-fit shrink-0 items-center rounded-full border border-primary bg-primary px-2 py-0.5 text-xs font-medium whitespace-nowrap text-primary-foreground"
    >
      {t.procurement.yourTurn}
    </span>
  );
}
