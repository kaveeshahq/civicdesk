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
