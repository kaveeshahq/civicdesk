import type { BadgeTone } from "@/components/status-badge";
import type {
  Asset,
  AssetAway,
  AssetCategory,
  AssetCondition,
  AssetStatus,
  AssetStoryEntry,
  AssetUnit,
  DisposalMethod,
  HeldAsset,
  MaintenanceKind,
  WarrantyState,
} from "@/lib/api/types";
import { daysBetween } from "@/lib/format";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";

/**
 * What the asset screens show and offer. This mirrors the backend's rules so that people are
 * not offered what would be refused; the backend still decides. Change the two together.
 */

export const ASSET_STATUSES = ["IN_USE", "IN_STORE", "UNDER_REPAIR", "DISPOSED", "WITHDRAWN"] as const;
/** What an asset the institution still has can be said to be. */
export const OPEN_STATUSES = ["IN_USE", "IN_STORE", "UNDER_REPAIR"] as const satisfies readonly AssetStatus[];
export const ASSET_CATEGORIES = [
  "DESKTOP",
  "LAPTOP",
  "MONITOR",
  "PRINTER",
  "SCANNER",
  "UPS",
  "NETWORK_DEVICE",
  "SERVER",
  "PROJECTOR",
  "OTHER",
] as const satisfies readonly AssetCategory[];
export const ASSET_CONDITIONS = ["GOOD", "FAIR", "POOR", "NOT_WORKING"] as const satisfies readonly AssetCondition[];
export const WARRANTY_STATES = ["UNDER_WARRANTY", "EXPIRED", "NOT_RECORDED"] as const satisfies readonly WarrantyState[];
export const DISPOSAL_METHODS = [
  "CONDEMNED",
  "SOLD",
  "DONATED",
  "TRANSFERRED_OUT",
  "LOST",
  "OTHER",
] as const satisfies readonly DisposalMethod[];
export const MAINTENANCE_KINDS = ["REPAIR", "SERVICE", "UPGRADE", "INSPECTION"] as const satisfies readonly MaintenanceKind[];

/** Neither disposed of nor withdrawn as a mistake: the institution still has it. */
export function inRegister(status: AssetStatus): boolean {
  return status !== "DISPOSED" && status !== "WITHDRAWN";
}

export function assetStatusTone(status: AssetStatus): BadgeTone {
  switch (status) {
    case "IN_USE":
      return "success";
    case "IN_STORE":
      return "info";
    case "UNDER_REPAIR":
      return "warning";
    default:
      return "neutral";
  }
}

export function conditionTone(condition: AssetCondition): BadgeTone {
  switch (condition) {
    case "GOOD":
      return "success";
    case "FAIR":
      return "info";
    case "POOR":
      return "warning";
    default:
      return "danger";
  }
}

// --- the list ----------------------------------------------------------------------------

/** The quick views of the register. The first is what it opens on. */
export const ASSET_VIEWS = ["register", "inUse", "inStore", "underRepair", "unassigned", "all"] as const;
export type AssetView = (typeof ASSET_VIEWS)[number];

/** What a quick view asks the backend for. Only "all" shows what the institution no longer has. */
export function assetViewQuery(view: AssetView): { inRegister?: true; status?: AssetStatus; assigned?: false } {
  switch (view) {
    case "register":
      return { inRegister: true };
    case "inUse":
      return { status: "IN_USE" };
    case "inStore":
      return { status: "IN_STORE" };
    case "underRepair":
      return { status: "UNDER_REPAIR" };
    case "unassigned":
      return { inRegister: true, assigned: false };
    case "all":
      return {};
  }
}

export const ASSET_SORTS = ["newest", "number", "name", "warranty"] as const;
export type AssetSort = (typeof ASSET_SORTS)[number];

/** The ways the backend can order the register. Without a warranty day an asset comes last. */
export function assetSortParam(sort: AssetSort): string {
  switch (sort) {
    case "number":
      return "assetNumber,asc";
    case "name":
      return "description,asc";
    case "warranty":
      return "warrantyUntil,asc";
    case "newest":
      return "createdAt,desc";
  }
}

// --- what can be done --------------------------------------------------------------------

export interface AssetActions {
  /** Give it to someone, or pass it on from whoever holds it. */
  give: boolean;
  /** Take it back from whoever holds it. */
  takeBack: boolean;
  move: boolean;
  status: boolean;
  condition: boolean;
  correct: boolean;
  /** Write down work done on it, or withdraw such a record. */
  work: boolean;
  dispose: boolean;
  withdraw: boolean;
}

const NOTHING: AssetActions = {
  give: false,
  takeBack: false,
  move: false,
  status: false,
  condition: false,
  correct: false,
  work: false,
  dispose: false,
  withdraw: false,
};

/** Everything is possible while the institution has the asset; nothing once it is gone. */
export function assetActions(asset: Pick<Asset, "status" | "assignment">, canManage: boolean): AssetActions {
  if (!canManage || !inRegister(asset.status)) {
    return NOTHING;
  }
  return {
    give: true,
    takeBack: asset.assignment !== null,
    move: true,
    status: true,
    condition: true,
    correct: true,
    work: true,
    dispose: true,
    withdraw: true,
  };
}

/** An asset somebody holds is not in store: it has to be taken back first. */
export function statusBlocked(asset: Pick<Asset, "assignment">, to: AssetStatus): boolean {
  return to === "IN_STORE" && asset.assignment !== null;
}

// --- warranty ----------------------------------------------------------------------------

/** How far ahead "ends soon" looks. The backend's reminders use the same number of days. */
export const WARRANTY_SOON_DAYS = 30;

export type WarrantyStanding = "none" | "valid" | "soon" | "ended";

/** Where a warranty stands today. It still holds on its last day. */
export function warrantyStanding(
  warrantyUntil: string | null,
  today: string,
): { standing: WarrantyStanding; daysLeft: number | null } {
  const daysLeft = warrantyUntil ? daysBetween(today, warrantyUntil) : null;
  if (daysLeft === null) {
    return { standing: "none", daysLeft: null };
  }
  if (daysLeft < 0) {
    return { standing: "ended", daysLeft };
  }
  return { standing: daysLeft <= WARRANTY_SOON_DAYS ? "soon" : "valid", daysLeft };
}

// --- who has it, and where it is ---------------------------------------------------------

export interface WhereWords {
  heldBy: string;
  heldByIn: string;
  withDepartment: string;
  nobody: string;
  keptAt: string;
  inStoreAt: string;
  placeUnknown: string;
  inTransit: string;
  outside: string;
  outsideNoHome: string;
  disposed: string;
  withdrawn: string;
}

/** What is needed to say where a piece of equipment is: both shapes the backend gives carry it. */
export interface Whereabouts {
  status: AssetStatus;
  location: AssetUnit | null;
  away: AssetAway | null;
  holder: string | null;
  department: string | null;
  disposedOn?: string | null;
  disposalMethod?: string | null;
}

export function whereaboutsOf(asset: Asset, methods: Record<string, string>): Whereabouts {
  return {
    status: asset.status,
    location: asset.location,
    away: asset.away,
    holder: asset.assignment?.holder?.name ?? null,
    department: asset.assignment?.department?.name ?? null,
    disposedOn: asset.disposal?.disposedOn ?? null,
    disposalMethod: asset.disposal ? (methods[asset.disposal.method] ?? asset.disposal.method) : null,
  };
}

export function whereaboutsOfHeld(asset: HeldAsset): Whereabouts {
  return {
    status: asset.status,
    location: asset.location,
    away: asset.away,
    holder: asset.holder?.name ?? null,
    department: asset.department?.name ?? null,
  };
}

/** Who holds it, in a sentence. */
export function holderSentence(where: Pick<Whereabouts, "holder" | "department">, words: WhereWords): string {
  if (where.holder && where.department) {
    return fill(words.heldByIn, { holder: where.holder, department: where.department });
  }
  if (where.holder) {
    return fill(words.heldBy, { holder: where.holder });
  }
  if (where.department) {
    return fill(words.withDepartment, { department: where.department });
  }
  return words.nobody;
}

/** Where it is, in a sentence: at its location, on its way somewhere, or at an outside place. */
export function placeSentence(where: Pick<Whereabouts, "status" | "location" | "away">, words: WhereWords): string {
  if (where.away) {
    const values = { place: where.away.place, reference: where.away.reference, location: where.location?.name ?? "" };
    if (where.away.state === "IN_TRANSIT") {
      return fill(words.inTransit, values);
    }
    return fill(where.location ? words.outside : words.outsideNoHome, values);
  }
  if (!where.location) {
    return words.placeUnknown;
  }
  return fill(where.status === "IN_STORE" ? words.inStoreAt : words.keptAt, { location: where.location.name });
}

/**
 * "Who has it, and where is it?" in one or two sentences. An asset the institution no longer
 * has says that instead.
 */
export function whereSentence(where: Whereabouts, words: WhereWords, formatDay: (day: string) => string): string {
  if (where.status === "WITHDRAWN") {
    return words.withdrawn;
  }
  if (where.status === "DISPOSED") {
    return fill(words.disposed, {
      day: where.disposedOn ? formatDay(where.disposedOn) : "",
      method: where.disposalMethod ?? "",
    });
  }
  return `${holderSentence(where, words)} ${placeSentence(where, words)}`;
}

// --- its whole story ---------------------------------------------------------------------

/** "AWAITING_APPROVAL" as "Awaiting approval", for a stage this app has no words for yet. */
export function plainWords(code: string): string {
  const words = code.replace(/_/g, " ").toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

/**
 * The stage a line of the story is at, in words. Work has none; a past holder needs none,
 * because the sentence already says until when.
 */
export function storyStatus(
  entry: Pick<AssetStoryEntry, "kind" | "status">,
  labels: { caseStatus: Record<string, string>; transferStatus: Record<string, string>; holdsNow: string },
): string | null {
  if (!entry.status) {
    return null;
  }
  switch (entry.kind) {
    case "ASSIGNMENT":
      return entry.status === "CURRENT" ? labels.holdsNow : null;
    case "CASE":
      return labels.caseStatus[entry.status] ?? plainWords(entry.status);
    case "TRANSFER":
      return labels.transferStatus[entry.status] ?? plainWords(entry.status);
    default:
      return plainWords(entry.status);
  }
}

/**
 * Where a line of the story leads, for someone who may open that kind of record. Somebody
 * who keeps the register is not always IT staff, so cases, transfers, incidents and problems
 * may be closed to them. Procurement requests are open to all who look after procurement.
 */
export function storyHref(
  entry: Pick<AssetStoryEntry, "kind" | "id">,
  institutionId: string,
  can: (permission: string) => boolean,
): string | null {
  if (entry.kind === "CASE" && can("institution.case.view-all")) {
    return routes.case(institutionId, entry.id);
  }
  if (entry.kind === "TRANSFER" && can("institution.transfer.view")) {
    return routes.transfer(institutionId, entry.id);
  }
  if (entry.kind === "INCIDENT" && can("institution.incident.view")) {
    return routes.incident(institutionId, entry.id);
  }
  if (entry.kind === "PROBLEM" && can("institution.problem.view")) {
    return routes.problem(institutionId, entry.id);
  }
  // Only those who look after procurement see every request; anyone else might be led to a page that is not theirs.
  if (entry.kind === "PROCUREMENT" && can("institution.procurement.manage")) {
    return routes.procurementRequest(institutionId, entry.id);
  }
  return null;
}

/** The transfer an asset is away with, if the story names it. */
export function awayTransfer(away: AssetAway | null, story: readonly AssetStoryEntry[]): AssetStoryEntry | null {
  if (!away) {
    return null;
  }
  return story.find((entry) => entry.kind === "TRANSFER" && entry.reference === away.reference) ?? null;
}

/** The cases that name an asset, for saying which one a piece of work was done under. */
export function casesOf(story: readonly AssetStoryEntry[]): AssetStoryEntry[] {
  return story.filter((entry) => entry.kind === "CASE");
}
