"use client";

import {
  AppWindow,
  CircleAlert,
  Globe,
  Mail,
  Network,
  Server,
  ShieldAlert,
  Siren,
  Zap,
  type LucideIcon,
} from "lucide-react";

import { StatusBadge } from "@/components/status-badge";
import type { IncidentSeverity, IncidentStatus } from "@/lib/api/types";
import { incidentStatusTone, severityTone } from "@/lib/incidents/rules";
import { useT } from "@/lib/messages";

const ICONS: Record<string, LucideIcon> = {
  NETWORK: Network,
  INTERNET: Globe,
  EMAIL: Mail,
  SERVER: Server,
  SOFTWARE: AppWindow,
  SECURITY: ShieldAlert,
  POWER: Zap,
  HARDWARE: Server,
};

/** A small picture for the kind of disruption, so a list can be scanned by eye. */
export function IncidentIcon({ category, className }: { category: string; className?: string }) {
  const Icon = ICONS[category] ?? CircleAlert;
  return <Icon aria-hidden="true" className={className} />;
}

/** How far an incident is, in a word. */
export function IncidentStatusBadge({ status }: { status: IncidentStatus }) {
  const t = useT();
  return <StatusBadge tone={incidentStatusTone(status)}>{t.incidentStatus[status] ?? status}</StatusBadge>;
}

/** How bad it is. The word carries it; the colour only helps. */
export function SeverityBadge({ severity }: { severity: IncidentSeverity }) {
  const t = useT();
  return <StatusBadge tone={severityTone(severity)}>{t.incidentSeverities[severity] ?? severity}</StatusBadge>;
}

/** Marks a major incident. It is a mark of its own, not a degree of severity. */
export function MajorBadge({ short = false }: { short?: boolean }) {
  const t = useT();
  return (
    <StatusBadge tone="danger">
      <Siren aria-hidden="true" className="size-3" />
      {short ? t.incidents.majorShort : t.incidents.major}
    </StatusBadge>
  );
}
