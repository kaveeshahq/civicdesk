/** Shapes the backend answers with. Kept next to the API client so they change together. */

export interface Page<T> {
  content: T[];
  page: {
    size: number;
    number: number;
    totalElements: number;
    totalPages: number;
  };
}

export interface CurrentUser {
  id: string;
  email: string;
  displayName: string;
  platformAdministrator: boolean;
}

export type InstitutionStatus = "PENDING" | "ACTIVE" | "SUSPENDED" | "DEACTIVATED";

export interface MyInstitution {
  id: string;
  code: string;
  name: string;
  status: InstitutionStatus;
}

export type InstitutionRole =
  | "INSTITUTION_ADMIN"
  | "IT_OFFICER"
  | "ASSET_MANAGER"
  | "DEPARTMENT_MANAGER"
  | "STAFF";

/** What the signed-in person is and may do in one institution. */
export interface Membership {
  institutionId: string;
  membershipId: string;
  departmentId: string | null;
  locationId: string | null;
  roles: InstitutionRole[];
  permissions: string[];
}

export interface InvitationPreview {
  institutionName: string;
  email: string;
  displayName: string;
  passwordRequired: boolean;
  expiresAt: string;
}

export interface AcceptedInvitation {
  institutionId: string;
  institutionName: string;
  email: string;
}

export type NotificationSubjectType =
  | "CASE"
  | "TRANSFER"
  | "INCIDENT"
  | "PROBLEM"
  | "PROCUREMENT_REQUEST"
  | "ASSET";

export interface NotificationSubject {
  type: NotificationSubjectType;
  id: string;
  reference: string;
  partId: string | null;
}

export interface Notification {
  id: string;
  kind: string;
  reminder: boolean;
  subject: NotificationSubject;
  message: string;
  actor: { membershipId: string; displayName: string } | null;
  occurredAt: string;
  read: boolean;
  readAt: string | null;
}

export type InstitutionType =
  | "MINISTRY"
  | "DEPARTMENT"
  | "STATUTORY_BODY"
  | "DISTRICT_SECRETARIAT"
  | "HOSPITAL"
  | "EDUCATION"
  | "OTHER";

/** An institution as the Platform Administrator sees it. */
export interface Institution {
  id: string;
  code: string;
  name: string;
  nameSi: string | null;
  nameTa: string | null;
  type: InstitutionType;
  status: InstitutionStatus;
  contactEmail: string | null;
  contactPhone: string | null;
  address: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface InstitutionStatusChange {
  id: string;
  fromStatus: InstitutionStatus | null;
  toStatus: InstitutionStatus;
  reason: string | null;
  changedAt: string;
  changedBy: string | null;
}

/** What comes back when somebody is invited. The token is given this once and never again. */
export interface IssuedInvitation {
  membershipId: string;
  email: string;
  roles: InstitutionRole[];
  token: string;
  expiresAt: string;
}

export type MembershipStatus = "INVITED" | "ACTIVE" | "SUSPENDED" | "REMOVED";

/** The few facts about a department or location that travel with other records. */
export interface UnitRef {
  id: string;
  code: string;
  name: string;
  active: boolean;
}

export interface Member {
  /** The membership, not the person: one person has one of these per institution. */
  id: string;
  userId: string;
  email: string;
  displayName: string;
  status: MembershipStatus;
  roles: InstitutionRole[];
  department: UnitRef | null;
  location: UnitRef | null;
  invitationExpiresAt: string | null;
  acceptedAt: string | null;
  createdAt: string;
}

export interface Department {
  id: string;
  code: string;
  name: string;
  nameSi: string | null;
  nameTa: string | null;
  active: boolean;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export type LocationType = "HEAD_OFFICE" | "DISTRICT_OFFICE" | "CENTRE" | "OTHER";

export interface Location extends Department {
  type: LocationType;
  address: string | null;
  district: string | null;
  contactPhone: string | null;
}

/** A person on a record, by their membership of the institution. */
export interface PersonRef {
  membershipId: string;
  displayName: string;
}

export type CaseType = "SERVICE_REQUEST" | "EQUIPMENT_REPAIR";

export type CaseCategory = "COMPUTER" | "PRINTER" | "NETWORK" | "SOFTWARE" | "EMAIL_ACCOUNT" | "OTHER";

export type CasePriority = "LOW" | "NORMAL" | "HIGH" | "URGENT";

export type CaseStatus =
  | "REPORTED"
  | "IN_PROGRESS"
  | "WAITING"
  | "RESOLVED"
  | "LETTER_PREPARED"
  | "AWAITING_TRANSFER"
  | "DISPATCHED"
  | "RECEIVED"
  | "UNDER_INSPECTION"
  | "AWAITING_APPROVAL"
  | "REPAIRING"
  | "RETURNED"
  | "CLOSED"
  | "CANCELLED";

/** A case as shown to someone who may see it. */
export interface Case {
  id: string;
  caseNumber: string;
  type: CaseType;
  category: CaseCategory;
  priority: CasePriority;
  status: CaseStatus;
  /** The stages the case could move to from here; empty once it is finished. */
  nextStatuses: CaseStatus[];
  title: string;
  description: string;
  equipmentDescription: string | null;
  equipmentIdentifier: string | null;
  /** The asset in the register the case is about, if it names one. */
  asset: { id: string; assetNumber: string } | null;
  reportedBy: PersonRef | null;
  assignedTo: PersonRef | null;
  department: UnitRef | null;
  location: UnitRef | null;
  nextAction: string | null;
  resolution: string | null;
  closedAt: string | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** One entry of a case's history. Which parts are filled in depends on the kind of entry. */
export interface CaseTimelineEntry {
  id: string;
  /** REPORTED, STATUS_CHANGED, COMMENT and so on. Other modules add kinds of their own. */
  type: string;
  actor: PersonRef | null;
  occurredAt: string;
  fromStatus: CaseStatus | null;
  toStatus: CaseStatus | null;
  fromAssignee: PersonRef | null;
  toAssignee: PersonRef | null;
  /** The comment itself, what was written about a move, or the new next action. */
  note: string | null;
}

/** A piece of equipment, as much as is needed to choose it. */
export interface EquipmentChoice {
  id: string;
  assetNumber: string;
  description: string;
  category: string;
  status: string;
  serialNumber: string | null;
  inventoryNumber: string | null;
}

/** The headline numbers. A part is absent for a reader who may not see that kind of record. */
export interface Overview {
  asOf: string;
  cases: {
    /** Set when the numbers are those of one department only. */
    department: { id: string; code: string; name: string } | null;
    open: number;
    unassigned: number;
    awaitingApproval: number;
  } | null;
  assets?: {
    /** Set when the numbers are those of one department only. */
    department: { id: string; code: string; name: string } | null;
    inRegister: number;
    underRepair: number;
    /** Absent for a reader who sees only their department's equipment: warranties are not shown to them. */
    warrantyEndingSoon: number | null;
  } | null;
  transfers?: { waitingToLeave: number; onTheWay: number } | null;
  /** Disruptions going on right now, and how many of them are major. */
  incidents?: { current: number; major: number } | null;
  procurement?: {
    /** Set when the numbers are those of one department only. */
    department: { id: string; code: string; name: string } | null;
    awaitingDecision: number;
    awaitingOrder: number;
    awaitingDelivery: number;
  } | null;
}

/** A case as other records name it. */
export interface CaseRef {
  id: string;
  caseNumber: string;
  title: string;
  status: CaseStatus;
}

/** One entry of the history of a letter or a transfer. */
export interface RecordHistoryEntry {
  id: string;
  type: string;
  actor: PersonRef | null;
  occurredAt: string;
  /** What changed, or the reason given; absent when the kind of entry says it all. */
  note: string | null;
}

/** A scanned copy or other paper kept with a letter or a transfer. */
export interface StoredFile {
  id: string;
  fileName: string;
  contentType: string;
  sizeBytes: number;
  sha256: string;
  uploadedBy: PersonRef | null;
  uploadedAt: string;
  withdrawn: boolean;
  withdrawnReason: string | null;
  withdrawnBy: PersonRef | null;
  withdrawnAt: string | null;
}

export type LetterDirection = "INCOMING" | "OUTGOING";

export type LetterStatus = "RECEIVED" | "PREPARED" | "SENT" | "WITHDRAWN";

export type DeliveryMethod = "POST" | "BY_HAND" | "EMAIL" | "FAX" | "OTHER";

/** An entry in the correspondence register. Dates are days (`2026-12-19`), not moments. */
export interface Letter {
  id: string;
  registerNumber: string;
  direction: LetterDirection;
  status: LetterStatus;
  /** The official reference written on the letter itself. */
  referenceNumber: string | null;
  subject: string;
  letterDate: string;
  /** Who it is from (incoming) or to (outgoing), in words. */
  correspondent: string;
  receivedOn: string | null;
  sentOn: string | null;
  deliveryMethod: DeliveryMethod | null;
  summary: string | null;
  withdrawnReason: string | null;
  recordedBy: PersonRef | null;
  cases: CaseRef[];
  /** Files not withdrawn. */
  fileCount: number;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** What someone who can see a case is shown of a letter linked to it. */
export type CaseLetter = Pick<
  Letter,
  | "id"
  | "registerNumber"
  | "direction"
  | "status"
  | "referenceNumber"
  | "subject"
  | "letterDate"
  | "correspondent"
  | "receivedOn"
  | "sentOn"
>;

export type TransferStatus = "REQUESTED" | "DISPATCHED" | "RECEIVED" | "CANCELLED" | "WITHDRAWN";

/** One end of a journey: a location of the institution, or an outside place in words. */
export interface TransferPlace {
  locationId: string | null;
  code: string | null;
  name: string;
  outside: boolean;
}

export type WhereaboutsState = "AT_ORIGIN" | "IN_TRANSIT" | "AT_DESTINATION" | "RETURNING" | "RETURNED";

/** Where the item of a transfer is right now, worked out by the backend. */
export interface Whereabouts {
  state: WhereaboutsState;
  place: TransferPlace | null;
  heldBy: string | null;
  since: string | null;
  summary: string;
}

export interface TransferRef {
  id: string;
  transferNumber: string;
  status: TransferStatus;
}

/** One piece of equipment moving from one place to another. */
export interface Transfer {
  id: string;
  transferNumber: string;
  status: TransferStatus;
  itemDescription: string;
  itemIdentifier: string | null;
  asset: { id: string; assetNumber: string } | null;
  accessories: string | null;
  reason: string;
  from: TransferPlace;
  to: TransferPlace;
  requestedBy: PersonRef | null;
  dispatch: { dispatchedOn: string; handedOverBy: string; carriedBy: string | null; note: string | null } | null;
  receipt: { receivedOn: string; receivedBy: string; handedBackTo: string | null; note: string | null } | null;
  /** Why it was cancelled or withdrawn. */
  closedReason: string | null;
  linkedCase: CaseRef | null;
  /** Set on a return: the transfer whose item it takes back. */
  returnOf: TransferRef | null;
  /** Set on a transfer whose item is being sent back. */
  returnTransfer: TransferRef | null;
  /** Absent for a withdrawn transfer. */
  whereabouts: Whereabouts | null;
  fileCount: number;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** What someone following a case is shown of one of its transfers. */
export interface CaseTransfer {
  id: string;
  transferNumber: string;
  status: TransferStatus;
  itemDescription: string;
  itemIdentifier: string | null;
  asset: { id: string; assetNumber: string } | null;
  from: TransferPlace;
  to: TransferPlace;
  dispatchedOn: string | null;
  receivedOn: string | null;
  returnOf: TransferRef | null;
  whereabouts: Whereabouts | null;
}

export type AssetStatus = "IN_USE" | "IN_STORE" | "UNDER_REPAIR" | "DISPOSED" | "WITHDRAWN";

export type AssetCategory =
  | "DESKTOP"
  | "LAPTOP"
  | "MONITOR"
  | "PRINTER"
  | "SCANNER"
  | "UPS"
  | "NETWORK_DEVICE"
  | "SERVER"
  | "PROJECTOR"
  | "OTHER";

export type AssetCondition = "GOOD" | "FAIR" | "POOR" | "NOT_WORKING";

export type WarrantyState = "NOT_RECORDED" | "UNDER_WARRANTY" | "EXPIRED";

export type DisposalMethod = "CONDEMNED" | "SOLD" | "DONATED" | "TRANSFERRED_OUT" | "LOST" | "OTHER";

export type MaintenanceKind = "REPAIR" | "SERVICE" | "UPGRADE" | "INSPECTION";

/** A department or location as an asset names it. */
export interface AssetUnit {
  id: string;
  code: string;
  name: string;
}

/** Where an asset is while it is not at the location it is kept at. */
export interface AssetAway {
  state: "IN_TRANSIT" | "OUTSIDE";
  /** Where it is going, or the outside place it is at, in words. */
  place: string;
  /** The record that says so, such as a transfer number. */
  reference: string;
}

/** Who holds an asset: a member, or a name in words for someone who has no account. */
export interface AssetHolder {
  membershipId: string | null;
  name: string;
}

/** One period during which an asset was held by someone. */
export interface AssetAssignment {
  id: string;
  /** Absent when only a department has the asset. */
  holder: AssetHolder | null;
  department: AssetUnit | null;
  assignedOn: string;
  assignedBy: PersonRef | null;
  note: string | null;
  /** Absent for whoever holds the asset now. */
  endedOn: string | null;
  endedBy: PersonRef | null;
}

export interface AssetDisposal {
  disposedOn: string;
  method: DisposalMethod;
  reason: string;
  reference: string | null;
}

/** An asset as shown to someone who may see the register. */
export interface Asset {
  id: string;
  assetNumber: string;
  status: AssetStatus;
  category: AssetCategory;
  description: string;
  inventoryNumber: string | null;
  serialNumber: string | null;
  condition: AssetCondition;
  location: AssetUnit | null;
  away: AssetAway | null;
  /** Who holds it now; absent when nobody does. */
  assignment: AssetAssignment | null;
  purchasedOn: string | null;
  supplier: string | null;
  /** In rupees. */
  purchaseCost: number | null;
  purchaseReference: string | null;
  warrantyUntil: string | null;
  warrantyState: WarrantyState;
  notes: string | null;
  registeredBy: PersonRef | null;
  withdrawnReason: string | null;
  disposal: AssetDisposal | null;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/**
 * What someone is shown of equipment that they, or their department, hold: what it is and
 * where, and nothing about what it cost.
 */
export interface HeldAsset {
  id: string;
  assetNumber: string;
  status: AssetStatus;
  category: AssetCategory;
  description: string;
  inventoryNumber: string | null;
  serialNumber: string | null;
  condition: AssetCondition;
  location: AssetUnit | null;
  away: AssetAway | null;
  holder: AssetHolder | null;
  department: AssetUnit | null;
  assignedOn: string;
}

/** A piece of work done on an asset. */
export interface AssetWork {
  id: string;
  performedOn: string;
  kind: MaintenanceKind;
  description: string;
  performedBy: string;
  /** In rupees. */
  cost: number | null;
  linkedCase: { id: string; caseNumber: string; title: string } | null;
  recordedBy: PersonRef | null;
  withdrawn: boolean;
  withdrawnReason: string | null;
  withdrawnBy: PersonRef | null;
  recordedAt: string;
}

export type AssetStoryKind =
  | "ASSIGNMENT"
  | "MAINTENANCE"
  | "CASE"
  | "TRANSFER"
  | "INCIDENT"
  | "PROBLEM"
  | "PROCUREMENT";

/** One line of everything that was done with an asset. */
export interface AssetStoryEntry {
  kind: AssetStoryKind;
  /** The day it happened or began. */
  date: string;
  /** The record itself: an assignment, a maintenance record, a case, a transfer and so on. */
  id: string;
  /** What people quote for it, such as a case or transfer number; for work, the case it was done under. */
  reference: string | null;
  summary: string;
  /** The stage the record is at, or whether a holder still has the asset; absent for work. */
  status: string | null;
}

// --- incidents ---------------------------------------------------------------------------

/** A location as another record names it. */
export interface PlaceRef {
  id: string;
  code: string;
  name: string;
}

/** An asset as another record names it: the way the register describes it now. */
export interface AssetRef {
  id: string;
  assetNumber: string;
  description: string | null;
}

export type IncidentStatus = "OPEN" | "INVESTIGATING" | "MITIGATED" | "RESOLVED" | "CLOSED" | "WITHDRAWN";

export type IncidentCategory =
  | "NETWORK"
  | "INTERNET"
  | "EMAIL"
  | "SERVER"
  | "SOFTWARE"
  | "SECURITY"
  | "POWER"
  | "OTHER";

export type IncidentSeverity = "LOW" | "MEDIUM" | "HIGH" | "CRITICAL";

/** A disruption in short: as much as every member may know about it. */
export interface CurrentIncident {
  id: string;
  incidentNumber: string;
  status: IncidentStatus;
  category: IncidentCategory;
  severity: IncidentSeverity;
  major: boolean;
  title: string;
  startedAt: string;
  /** When things worked again; absent while they do not. */
  restoredAt: string | null;
  locations: PlaceRef[];
}

/** An incident in full, as IT staff see it. */
export interface Incident extends CurrentIncident {
  description: string;
  /** From the start until things worked again, in whole minutes; absent while they do not. */
  downtimeMinutes: number | null;
  asset: AssetRef | null;
  assignedTo: PersonRef | null;
  recordedBy: PersonRef | null;
  resolution: string | null;
  withdrawnReason: string | null;
  caseCount: number;
  /** The stages the incident could move to from here; empty once it is finished. */
  nextStatuses: IncidentStatus[];
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** One entry of the timeline of an incident or a problem. */
export interface ActivityEntry {
  id: string;
  type: string;
  actor: PersonRef | null;
  occurredAt: string;
  fromStatus: string | null;
  toStatus: string | null;
  /** The update itself, what was written about a move, or what changed. */
  note: string | null;
}

/** A case that is part of an incident, or that a problem is behind. */
export interface LinkedCase extends CaseRef {
  linkedAt: string;
}

/** An incident as other records name it. */
export interface IncidentRef {
  id: string;
  incidentNumber: string;
  title: string;
  status: IncidentStatus;
  startedAt: string;
}

/** An incident a problem is behind. */
export interface LinkedIncident extends IncidentRef {
  linkedAt: string;
}

// --- problems ----------------------------------------------------------------------------

export type ProblemStatus = "OPEN" | "INVESTIGATING" | "IDENTIFIED" | "RESOLVED" | "CLOSED" | "WITHDRAWN";

export type ProblemCategory =
  | "HARDWARE"
  | "NETWORK"
  | "INTERNET"
  | "EMAIL"
  | "SERVER"
  | "SOFTWARE"
  | "SECURITY"
  | "POWER"
  | "OTHER";

/** The cause behind trouble that keeps coming back, as IT staff see it. */
export interface Problem {
  id: string;
  problemNumber: string;
  status: ProblemStatus;
  category: ProblemCategory;
  title: string;
  description: string;
  /** Absent until the cause is known. */
  rootCause: string | null;
  /** What to do meanwhile, if anything is known to help. */
  workaround: string | null;
  knownIssue: boolean;
  asset: AssetRef | null;
  assignedTo: PersonRef | null;
  recordedBy: PersonRef | null;
  resolution: string | null;
  withdrawnReason: string | null;
  incidentCount: number;
  caseCount: number;
  openActionCount: number;
  nextStatuses: ProblemStatus[];
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** A problem as other records name it. */
export interface ProblemRef {
  id: string;
  problemNumber: string;
  title: string;
  status: ProblemStatus;
}

export type ProblemActionStatus = "OPEN" | "DONE" | "DROPPED";

/** Something to be done about a problem: what, who and by when. */
export interface ProblemAction {
  id: string;
  description: string;
  assignedTo: PersonRef | null;
  dueOn: string;
  status: ProblemActionStatus;
  /** Still open though its day has passed. */
  overdue: boolean;
  addedBy: PersonRef | null;
  closedAt: string | null;
  closedBy: PersonRef | null;
  /** What came of it, or why it was given up. */
  closedNote: string | null;
  version: number;
  createdAt: string;
}

/** An action still to be done, with the problem it belongs to. */
export interface OpenAction {
  problem: ProblemRef;
  action: ProblemAction;
}

/** A problem IT staff should recognise when new trouble comes in. */
export interface KnownIssue {
  id: string;
  problemNumber: string;
  status: ProblemStatus;
  category: ProblemCategory;
  title: string;
  workaround: string | null;
  rootCause: string | null;
  asset: AssetRef | null;
}

/** Where trouble repeats: what might deserve a problem. Worked out each time it is asked for. */
export interface ProblemCandidates {
  since: string;
  threshold: number;
  assets: {
    asset: AssetRef;
    caseCount: number;
    cases: CaseRef[];
    /** The problems that already look at it. */
    problems: ProblemRef[];
  }[];
  incidents: {
    category: IncidentCategory;
    location: PlaceRef;
    incidentCount: number;
    incidents: IncidentRef[];
    problems: ProblemRef[];
  }[];
}

// --- procurement -------------------------------------------------------------------------

export type ProcurementStatus =
  | "DRAFT"
  | "SUBMITTED"
  | "DEPARTMENT_APPROVED"
  | "APPROVED"
  | "ORDERED"
  | "RECEIVED"
  | "CLOSED"
  | "REJECTED"
  | "CANCELLED";

export type ProcurementKind = "EQUIPMENT" | "SOFTWARE" | "REPAIR_SERVICE" | "OTHER";

/** One line of what a request asks for. All amounts are in rupees. */
export interface ProcurementItem {
  lineNumber: number;
  description: string;
  quantity: number;
  estimatedUnitPrice: number;
  estimatedTotal: number;
  /** How many pieces of this line were entered in the asset register. */
  registeredCount: number;
}

/** What one of those who decide said of a request; for a rejection, the note is the reason. */
export interface ProcurementDecision {
  by: PersonRef | null;
  at: string;
  note: string | null;
}

/** The final approval, with the quotation it was given on as it was then. */
export interface ProcurementApproval extends ProcurementDecision {
  quotationId: string | null;
  supplier: string | null;
  amount: number | null;
}

/** An asset that came of a request, as the register describes it now. */
export interface RegisteredAsset {
  lineNumber: number | null;
  id: string;
  assetNumber: string | null;
  description: string | null;
  registeredBy: PersonRef | null;
  registeredAt: string;
}

/** A request to buy something, as shown to those who may see it. */
export interface ProcurementRequest {
  id: string;
  requestNumber: string;
  status: ProcurementStatus;
  kind: ProcurementKind;
  title: string;
  justification: string;
  department: { id: string; code: string; name: string } | null;
  neededBy: string | null;
  /** The case it came from, shown also to a reader who could not open the case itself. */
  linkedCase: { id: string; caseNumber: string; title: string; status: string } | null;
  asset: AssetRef | null;
  requestedBy: PersonRef | null;
  items: ProcurementItem[];
  estimatedTotal: number;
  /** Not counting withdrawn ones. */
  quotationCount: number;
  recommendation: {
    quotationId: string;
    supplier: string;
    amount: number;
    reason: string | null;
    /** Whether no other quotation of the request is cheaper now. */
    cheapest: boolean;
  } | null;
  /** Absent while it is a draft. */
  submittedAt: string | null;
  departmentApproval: ProcurementDecision | null;
  approval: ProcurementApproval | null;
  rejection: ProcurementDecision | null;
  order: { reference: string; orderedOn: string; expectedOn: string | null } | null;
  receipt: { receivedOn: string; reference: string | null } | null;
  registeredAssets: RegisteredAsset[];
  cancelledReason: string | null;
  closingNote: string | null;
  nextStatuses: ProcurementStatus[];
  /** Whether whoever is reading may approve or reject it now. */
  canDecide: boolean;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/** What a supplier offered for a request. */
export interface Quotation {
  id: string;
  supplier: string;
  supplierReference: string | null;
  quotedOn: string;
  amount: number;
  validUntil: string | null;
  /** Its validity has run out. It still counts; the mark is there for whoever decides. */
  expired: boolean;
  note: string | null;
  /** No other quotation of the request undercuts it; equal offers share this. */
  cheapest: boolean;
  recommended: boolean;
  recommendationReason: string | null;
  fileCount: number;
  addedBy: PersonRef | null;
  withdrawn: boolean;
  withdrawnReason: string | null;
  withdrawnBy: PersonRef | null;
  withdrawnAt: string | null;
  version: number;
  createdAt: string;
}

// --- reports -------------------------------------------------------------------------------

/** The days a report covers, both included. */
export interface ReportPeriod {
  from: string;
  to: string;
}

export interface ReportUnit {
  id: string;
  code: string;
  name: string;
}

/** What a report was narrowed to; `null` means "not narrowed". */
export interface ReportScope {
  department: ReportUnit | null;
  location: ReportUnit | null;
}

/** A line of a report: `key` is for programs, `name` for people. Both are null for records that have none. */
export interface ReportLine {
  key: string | null;
  name: string | null;
}

export interface CountLine extends ReportLine {
  count: number;
}

export interface CaseLine extends ReportLine {
  opened: number;
  closed: number;
  openNow: number;
}

export interface CaseReport {
  period: ReportPeriod;
  scope: ReportScope;
  totals: { opened: number; closed: number; openNow: number };
  /** The cases open now, by the stage they are at. */
  byStatus: CountLine[];
  byType: CaseLine[];
  byCategory: CaseLine[];
  byPriority: CaseLine[];
  byDepartment: CaseLine[];
  byLocation: CaseLine[];
  /** The cases open now, by how long ago they were reported. */
  openByAge: { underSevenDays: number; sevenToThirtyDays: number; overThirtyDays: number };
}

/** How long repairs took, in days with one decimal. The three figures are null when none was closed. */
export interface TurnaroundFigures {
  closed: number;
  averageDays: number | null;
  medianDays: number | null;
  longestDays: number | null;
}

export interface TurnaroundLine extends ReportLine, TurnaroundFigures {}

export interface TurnaroundReport {
  period: ReportPeriod;
  scope: ReportScope;
  overall: TurnaroundFigures;
  byCategory: TurnaroundLine[];
}

export interface BreakdownReport {
  period: ReportPeriod;
  scope: ReportScope;
  /** Equipment repairs reported in the period, leaving out those that were cancelled. */
  repairs: number;
  byCategory: CountLine[];
  byDepartment: CountLine[];
  byLocation: CountLine[];
  /** The ten assets named most often, the most first. */
  mostRepaired: { asset: { id: string; assetNumber: string; description: string | null }; repairs: number }[];
}

export interface WorkloadLine {
  member: { membershipId: string; displayName: string; active: boolean };
  openNow: number;
  closed: number;
  averageDaysToClose: number | null;
}

export interface WorkloadReport {
  period: ReportPeriod;
  members: WorkloadLine[];
  unassigned: { openNow: number; closed: number };
}

export interface AssetLine extends ReportLine {
  assets: number;
  /** Null for a reader who is not shown money. */
  purchaseValue: number | null;
}

export interface AssetReport {
  asOf: string;
  scope: ReportScope;
  totals: { inRegister: number; disposed: number; purchaseValue: number | null; withoutCost: number | null };
  byStatus: AssetLine[];
  byCategory: AssetLine[];
  byCondition: AssetLine[];
  byDepartment: AssetLine[];
  byLocation: AssetLine[];
  /** Null for a reader who is not shown warranties. */
  warranty: { soonDays: number; expired: number; endingSoon: number; later: number; notRecorded: number } | null;
}

export interface MaintenanceLine extends ReportLine {
  records: number;
  cost: number | null;
}

export interface MaintenanceReport {
  period: ReportPeriod;
  scope: ReportScope;
  totals: { records: number; cost: number | null; withoutCost: number };
  byKind: MaintenanceLine[];
  byCategory: MaintenanceLine[];
  byDepartment: MaintenanceLine[];
  byLocation: MaintenanceLine[];
}

// --- audit log -----------------------------------------------------------------------------

/** What an institution's audit log keeps apart: one kind of thing each. */
export type AuditArea =
  | "MEMBER"
  | "STRUCTURE"
  | "CASE"
  | "LETTER"
  | "TRANSFER"
  | "ASSET"
  | "INCIDENT"
  | "PROBLEM"
  | "PROCUREMENT"
  | "REPORT"
  | "AUDIT";

/** One line of an institution's audit log: who did what, and when. Never changed, never removed. */
export interface AuditEntry {
  id: string;
  occurredAt: string;
  /** Null for what the platform's administration did. */
  actor: { membershipId: string; displayName: string } | null;
  area: AuditArea;
  areaLabel: string;
  /** As it stands in the log: `STATUS_CHANGED`. */
  action: string;
  /** The record it was done to. Its id is null for a downloaded report; all of it for a download of the log. */
  subject: { id: string | null; reference: string | null } | null;
  /** A sentence: the action in words, then what there is to add. */
  summary: string;
}

export type PlatformAuditAction =
  | "SIGNED_IN"
  | "SIGNED_OUT"
  | "SIGN_IN_FAILED"
  | "SIGN_IN_BLOCKED"
  | "INSTITUTION_CREATED"
  | "INSTITUTION_CHANGED"
  | "INSTITUTION_ACTIVATED"
  | "INSTITUTION_SUSPENDED"
  | "INSTITUTION_REINSTATED"
  | "INSTITUTION_DEACTIVATED"
  | "ADMINISTRATOR_INVITED";

/** One line of the platform's audit log: what belongs to no institution. */
export interface PlatformAuditEntry {
  id: string;
  occurredAt: string;
  /** Null when nobody was signed in: a sign-in that failed. */
  actor: { id: string; email: string; displayName: string } | null;
  action: PlatformAuditAction;
  /** An account or an institution. Null for a sign-in with an address no account has. */
  subject: { type: string; id: string; reference: string } | null;
  summary: string;
  /** Given for signing in and out only. */
  ipAddress: string | null;
}
