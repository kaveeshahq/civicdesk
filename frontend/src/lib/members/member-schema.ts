import { z } from "zod";

import type { InstitutionRole, Member } from "@/lib/api/types";
import { requiredEmail, requiredText } from "@/lib/forms/rules";
import type { Messages } from "@/lib/messages/en";

import { ROLES, sortRoles } from "./rules";

const roles = (t: Messages) =>
  z.array(z.enum(ROLES as [InstitutionRole, ...InstitutionRole[]])).min(1, t.members.form.rolesRequired);

/** A department or location chosen from a list; the empty string means "none". */
const placement = z.string();

export function inviteMemberSchema(t: Messages) {
  const f = t.members.form;
  return z.object({
    displayName: requiredText(t, 150, f.displayNameRequired),
    email: requiredEmail(t, f.emailRequired),
    roles: roles(t),
    departmentId: placement,
    locationId: placement,
  });
}

export type InviteMemberValues = z.infer<ReturnType<typeof inviteMemberSchema>>;

export function memberAccessSchema(t: Messages) {
  return z.object({
    roles: roles(t),
    departmentId: placement,
    locationId: placement,
  });
}

export type MemberAccessValues = z.infer<ReturnType<typeof memberAccessSchema>>;

/**
 * What the "invite again" form starts with: the person as they were, but placed only where
 * placing is still possible. A department that is no longer in use cannot be chosen anew.
 */
export function inviteAgainValues(member: Member): InviteMemberValues {
  return {
    displayName: member.displayName,
    email: member.email,
    roles: sortRoles(member.roles),
    departmentId: member.department?.active ? member.department.id : "",
    locationId: member.location?.active ? member.location.id : "",
  };
}

export function memberAccessValues(member: Member): MemberAccessValues {
  return {
    roles: sortRoles(member.roles),
    departmentId: member.department?.id ?? "",
    locationId: member.location?.id ?? "",
  };
}

/** The empty choice becomes "no placement", which is what the backend expects. */
export function placementId(value: string): string | null {
  return value === "" ? null : value;
}
