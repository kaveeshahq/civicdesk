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
