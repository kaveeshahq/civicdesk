"use client";

import { useState } from "react";
import {
  BatteryCharging,
  Boxes,
  Computer,
  Laptop,
  Monitor,
  Printer,
  Projector,
  Router,
  ScanLine,
  Server,
  type LucideIcon,
} from "lucide-react";

import { StatusBadge } from "@/components/status-badge";
import type { AssetCategory, AssetCondition, AssetStatus } from "@/lib/api/types";
import { assetStatusTone, conditionTone, warrantyStanding } from "@/lib/assets/rules";
import { todayAsDay } from "@/lib/format";
import { useT } from "@/lib/messages";

const ICONS: Record<AssetCategory, LucideIcon> = {
  DESKTOP: Computer,
  LAPTOP: Laptop,
  MONITOR: Monitor,
  PRINTER: Printer,
  SCANNER: ScanLine,
  UPS: BatteryCharging,
  NETWORK_DEVICE: Router,
  SERVER: Server,
  PROJECTOR: Projector,
  OTHER: Boxes,
};

/** A small picture for a kind of equipment. It decorates; the words beside it say what it is. */
export function AssetIcon({ category, className }: { category: string; className?: string }) {
  const Icon = ICONS[category as AssetCategory] ?? Boxes;
  return <Icon aria-hidden="true" className={className} />;
}

/** What an asset is being used for, in a word. */
export function AssetStatusBadge({ status }: { status: AssetStatus }) {
  const t = useT();
  return <StatusBadge tone={assetStatusTone(status)}>{t.assetStatus[status] ?? status}</StatusBadge>;
}

/** The state an asset is in. */
export function ConditionBadge({ condition }: { condition: AssetCondition }) {
  const t = useT();
  return <StatusBadge tone={conditionTone(condition)}>{t.assetConditions[condition] ?? condition}</StatusBadge>;
}

/**
 * A warranty that is about to end, or has ended. One that is simply running, or that was
 * never recorded, shows nothing: a list is easier to read when only what needs a look stands out.
 */
export function WarrantyBadge({ warrantyUntil, showEnded = false }: { warrantyUntil: string | null; showEnded?: boolean }) {
  const t = useT();
  const [today] = useState(() => todayAsDay());
  const { standing } = warrantyStanding(warrantyUntil, today);
  if (standing === "soon") {
    return <StatusBadge tone="warning">{t.assets.warrantyBadge.soon}</StatusBadge>;
  }
  if (standing === "ended" && showEnded) {
    return <StatusBadge tone="neutral">{t.assets.warrantyBadge.ended}</StatusBadge>;
  }
  return null;
}
