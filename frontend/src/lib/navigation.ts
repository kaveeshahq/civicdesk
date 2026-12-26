import {
  ArrowLeftRight,
  BarChart3,
  Building2,
  Boxes,
  ClipboardList,
  HeartPulse,
  Home,
  Landmark,
  Mail,
  MapPin,
  ScrollText,
  SearchCheck,
  ShoppingCart,
  Users,
  type LucideIcon,
} from "lucide-react";

import type { Messages } from "@/lib/messages/en";
import { routes } from "@/lib/routes";

export interface NavItem {
  /** Stable name of the section; also the last part of its address. */
  key: string;
  label: string;
  href: string;
  icon: LucideIcon;
  /** Only the exact address counts as "here" (for Home, which every address starts with). */
  exact?: boolean;
  description?: string;
}

export interface NavGroup {
  key: string;
  /** No label for the first group: it needs no heading. */
  label?: string;
  items: NavItem[];
}

type Permissions = ReadonlySet<string> | readonly string[];

function has(permissions: Permissions, ...anyOf: string[]): boolean {
  const set = permissions instanceof Set ? permissions : new Set(permissions as readonly string[]);
  return anyOf.some((permission) => set.has(permission));
}

/**
 * The menu of an institution for one person: only what their permissions allow.
 *
 * This decides what is shown, nothing more. The backend checks every request again, so an
 * entry hidden here is also refused there.
 */
export function institutionNav(institutionId: string, permissions: Permissions, t: Messages): NavGroup[] {
  const may = (...anyOf: string[]) => has(permissions, ...anyOf);
  const to = (section: string) => routes.workspaceSection(institutionId, section);
  const describe = t.home.describe;
  const groups: NavGroup[] = [];

  const work: NavItem[] = [
    { key: "home", label: t.nav.home, href: routes.workspace(institutionId), icon: Home, exact: true },
  ];
  if (may("institution.case.report")) {
    const seesOthers = may("institution.case.view-all", "institution.case.view-department");
    work.push({
      key: "cases",
      label: seesOthers ? t.nav.cases : t.nav.myCases,
      href: to("cases"),
      icon: ClipboardList,
      description: describe.cases,
    });
  }
  if (may("institution.correspondence.view")) {
    work.push({ key: "letters", label: t.nav.letters, href: to("letters"), icon: Mail, description: describe.letters });
  }
  if (may("institution.transfer.view")) {
    work.push({
      key: "transfers",
      label: t.nav.transfers,
      href: to("transfers"),
      icon: ArrowLeftRight,
      description: describe.transfers,
    });
  }
  groups.push({ key: "work", items: work });

  const equipment: NavItem[] = [];
  if (may("institution.asset.view", "institution.asset.view-department", "institution.asset.view-own")) {
    // Only the register is called "Assets". Everyone else gets what they hold, and a
    // department's manager what the department holds as well.
    const seesRegister = may("institution.asset.view");
    equipment.push({
      key: "assets",
      label: seesRegister ? t.nav.assets : t.nav.myEquipment,
      href: to("assets"),
      icon: Boxes,
      description: seesRegister
        ? describe.assets
        : may("institution.asset.view-department")
          ? describe.departmentEquipment
          : describe.myEquipment,
    });
  }
  if (
    may(
      "institution.procurement.request",
      "institution.procurement.manage",
      "institution.procurement.view-department",
      "institution.procurement.approve",
      "institution.procurement.approve-department",
    )
  ) {
    equipment.push({
      key: "procurement",
      label: t.nav.procurement,
      href: to("procurement"),
      icon: ShoppingCart,
      description: describe.procurement,
    });
  }
  if (equipment.length > 0) {
    groups.push({ key: "equipment", label: t.nav.groups.equipment, items: equipment });
  }

  const reliability: NavItem[] = [];
  if (may("institution.incident.view", "institution.incident.view-current")) {
    reliability.push({
      key: "incidents",
      label: may("institution.incident.view") ? t.nav.incidents : t.nav.serviceStatus,
      href: to("incidents"),
      icon: HeartPulse,
      description: may("institution.incident.view") ? describe.incidents : describe.serviceStatus,
    });
  }
  if (may("institution.problem.view")) {
    reliability.push({
      key: "problems",
      label: t.nav.problems,
      href: to("problems"),
      icon: SearchCheck,
      description: describe.problems,
    });
  }
  if (reliability.length > 0) {
    groups.push({ key: "reliability", label: t.nav.groups.reliability, items: reliability });
  }

  if (may("institution.report.view")) {
    groups.push({
      key: "insight",
      label: t.nav.groups.insight,
      items: [
        { key: "reports", label: t.nav.reports, href: to("reports"), icon: BarChart3, description: describe.reports },
      ],
    });
  }

  const administration: NavItem[] = [];
  if (may("institution.member.view", "institution.member.manage")) {
    administration.push({
      key: "members",
      label: t.nav.members,
      href: to("members"),
      icon: Users,
      description: describe.members,
    });
  }
  // Whoever can see the people can also see where they are placed. Staff keep a short menu;
  // for them the two lists are still there to read, at their address.
  if (may("institution.structure.manage", "institution.member.view")) {
    administration.push(
      {
        key: "departments",
        label: t.nav.departments,
        href: to("departments"),
        icon: Building2,
        description: describe.departments,
      },
      {
        key: "locations",
        label: t.nav.locations,
        href: to("locations"),
        icon: MapPin,
        description: describe.locations,
      },
    );
  }
  if (may("institution.audit.view")) {
    administration.push({
      key: "audit-log",
      label: t.nav.auditLog,
      href: to("audit-log"),
      icon: ScrollText,
      description: describe.auditLog,
    });
  }
  if (administration.length > 0) {
    groups.push({ key: "administration", label: t.nav.groups.administration, items: administration });
  }

  return groups;
}

/** The menu of the platform console. Only Platform Administrators ever see it. */
export function platformNav(t: Messages): NavGroup[] {
  return [
    {
      key: "platform",
      items: [
        { key: "home", label: t.nav.home, href: routes.platform, icon: Home, exact: true },
        {
          key: "institutions",
          label: t.nav.institutions,
          href: routes.platformSection("institutions"),
          icon: Landmark,
          description: t.platform.describe.institutions,
        },
        {
          key: "audit-log",
          label: t.nav.auditLog,
          href: routes.platformSection("audit-log"),
          icon: ScrollText,
          description: t.platform.describe.auditLog,
        },
      ],
    },
  ];
}

/** Every section a menu can lead to, flattened. Home is left out: it is where one already is. */
export function navSections(groups: NavGroup[]): NavItem[] {
  return groups.flatMap((group) => group.items).filter((item) => item.key !== "home");
}
