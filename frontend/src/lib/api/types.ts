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
  transfers?: { waitingToLeave: number; onTheWay: number } | null;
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
