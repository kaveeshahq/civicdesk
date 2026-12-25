import type { InstitutionRole, Member, MembershipStatus } from "@/lib/api/types";

/** Roles in the order they are offered: from the widest reach to the narrowest. */
export const ROLES: readonly InstitutionRole[] = [
  "INSTITUTION_ADMIN",
  "IT_OFFICER",
  "ASSET_MANAGER",
  "DEPARTMENT_MANAGER",
  "STAFF",
];

export const MEMBER_STATUSES: readonly MembershipStatus[] = ["ACTIVE", "INVITED", "SUSPENDED", "REMOVED"];

/** Shows roles in one fixed order wherever they are listed, whatever order they arrived in. */
export function sortRoles(roles: readonly InstitutionRole[]): InstitutionRole[] {
  return [...roles].sort((a, b) => ROLES.indexOf(a) - ROLES.indexOf(b));
}

/**
 * How a member's standing is shown. An invitation that has run out is its own case: the
 * person cannot use the link any more, and the administrator needs to see that at a glance.
 */
export type MemberStanding = MembershipStatus | "INVITATION_EXPIRED";

export function memberStanding(member: Pick<Member, "status" | "invitationExpiresAt">, now: number): MemberStanding {
  if (
    member.status === "INVITED" &&
    member.invitationExpiresAt &&
    now > 0 &&
    new Date(member.invitationExpiresAt).getTime() <= now
  ) {
    return "INVITATION_EXPIRED";
  }
  return member.status;
}

export type MemberAction = "edit" | "inviteAgain" | "suspend" | "reinstate" | "remove";

export interface MemberActionState {
  action: MemberAction;
  /** Why it cannot be done right now. The button is shown anyway, with this next to it. */
  blocked: "self" | null;
}

/**
 * What an administrator can do with one member, following the backend's rules:
 *  - roles and placement can be set for anyone who has not been removed;
 *  - an invited or removed person can be invited again, which makes a new link;
 *  - only a working member can be suspended, only a suspended one reinstated;
 *  - nobody can suspend or remove themself.
 */
export function memberActions(member: Pick<Member, "id" | "status">, ownMembershipId: string): MemberActionState[] {
  const self = member.id === ownMembershipId;
  const blockedForSelf = self ? ("self" as const) : null;
  switch (member.status) {
    case "ACTIVE":
      return [
        { action: "edit", blocked: null },
        { action: "suspend", blocked: blockedForSelf },
        { action: "remove", blocked: blockedForSelf },
      ];
    case "INVITED":
      return [
        { action: "edit", blocked: null },
        { action: "inviteAgain", blocked: null },
        { action: "remove", blocked: null },
      ];
    case "SUSPENDED":
      return [
        { action: "edit", blocked: null },
        { action: "reinstate", blocked: null },
        { action: "remove", blocked: null },
      ];
    case "REMOVED":
      return [{ action: "inviteAgain", blocked: null }];
    default:
      return [];
  }
}
