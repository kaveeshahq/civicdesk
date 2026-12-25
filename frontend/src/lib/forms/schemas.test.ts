import { describe, expect, it } from "vitest";

import type { Member } from "@/lib/api/types";
import { inviteAgainValues, inviteMemberSchema, memberAccessValues, placementId } from "@/lib/members/member-schema";
import { en } from "@/lib/messages/en";
import {
  administratorSchema,
  institutionDetails,
  institutionFormValues,
  institutionSchema,
} from "@/lib/platform/institution-schema";
import { canEditInstitution, canInviteAdministrator, institutionActions } from "@/lib/platform/institutions";
import { unitDetails, unitFormValues, unitSchema } from "@/lib/structure/unit-schema";

/** The message each field would show: the first one found for it, as the form does. */
function messages(result: { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } }) {
  const shown: Record<string, string> = {};
  for (const issue of result.error?.issues ?? []) {
    shown[String(issue.path[0])] ??= issue.message;
  }
  return shown;
}

describe("the institution form", () => {
  const schema = institutionSchema(en);
  const good = { ...institutionFormValues(), name: "Bureau of Rehabilitation", code: "BOR", type: "STATUTORY_BODY" };

  it("accepts the least that is needed, and trims it", () => {
    const result = schema.safeParse({ ...good, name: "  Bureau of Rehabilitation  " });
    expect(result.success).toBe(true);
    expect(result.data?.name).toBe("Bureau of Rehabilitation");
  });

  it("asks for a name, a code and a kind in its own words", () => {
    expect(messages(schema.safeParse(institutionFormValues()))).toEqual({
      name: en.platformInstitutions.form.nameRequired,
      code: en.platformInstitutions.form.codeRequired,
      type: en.platformInstitutions.form.typeRequired,
    });
  });

  it("explains the shape of a code", () => {
    expect(messages(schema.safeParse({ ...good, code: "DS-" }))).toEqual({ code: en.errors.field.code });
    expect(messages(schema.safeParse({ ...good, code: "1A" }))).toEqual({ code: en.errors.field.code });
  });

  it("lets the contact details stay empty, but not be wrong", () => {
    expect(schema.safeParse({ ...good, contactEmail: "" }).success).toBe(true);
    expect(schema.safeParse({ ...good, contactEmail: "info@bor.gov.lk" }).success).toBe(true);
    expect(messages(schema.safeParse({ ...good, contactEmail: "info@" }))).toEqual({
      contactEmail: en.errors.field.email,
    });
    expect(messages(schema.safeParse({ ...good, contactPhone: "0".repeat(31) }))).toHaveProperty("contactPhone");
  });

  it("keeps to the backend's limits", () => {
    expect(schema.safeParse({ ...good, name: "x".repeat(200) }).success).toBe(true);
    expect(messages(schema.safeParse({ ...good, name: "x".repeat(201) }))).toHaveProperty("name");
    expect(messages(schema.safeParse({ ...good, address: "x".repeat(501) }))).toHaveProperty("address");
  });

  it("starts an edit from the institution as it is", () => {
    const values = institutionFormValues({
      id: "1",
      code: "BOR",
      name: "Bureau",
      nameSi: null,
      nameTa: "x",
      type: "HOSPITAL",
      status: "ACTIVE",
      contactEmail: null,
      contactPhone: "011",
      address: null,
      version: 3,
      createdAt: "",
      updatedAt: "",
    });
    expect(values).toEqual({
      name: "Bureau",
      code: "BOR",
      type: "HOSPITAL",
      nameSi: "",
      nameTa: "x",
      contactEmail: "",
      contactPhone: "011",
      address: "",
    });
    expect(institutionDetails(values).type).toBe("HOSPITAL");
  });
});

describe("what can be done to an institution", () => {
  it("follows its status, as the backend allows", () => {
    expect(institutionActions("PENDING")).toEqual(["activate", "deactivate"]);
    expect(institutionActions("ACTIVE")).toEqual(["suspend", "deactivate"]);
    expect(institutionActions("SUSPENDED")).toEqual(["reinstate", "deactivate"]);
    expect(institutionActions("DEACTIVATED")).toEqual([]);
  });

  it("lets people be invited only while it is being set up or in use", () => {
    expect(canInviteAdministrator("PENDING")).toBe(true);
    expect(canInviteAdministrator("ACTIVE")).toBe(true);
    expect(canInviteAdministrator("SUSPENDED")).toBe(false);
    expect(canInviteAdministrator("DEACTIVATED")).toBe(false);
  });

  it("lets everything but a closed institution be edited", () => {
    expect(canEditInstitution("SUSPENDED")).toBe(true);
    expect(canEditInstitution("DEACTIVATED")).toBe(false);
  });
});

describe("inviting an administrator", () => {
  it("needs a name and a proper email address", () => {
    const schema = administratorSchema(en);
    expect(schema.safeParse({ displayName: "Anura Perera", email: "anura@bor.gov.lk" }).success).toBe(true);
    expect(messages(schema.safeParse({ displayName: " ", email: "" }))).toEqual({
      displayName: en.platformInstitutions.administrator.displayNameRequired,
      email: en.platformInstitutions.administrator.emailRequired,
    });
    expect(messages(schema.safeParse({ displayName: "A", email: "anura" }))).toEqual({ email: en.errors.field.email });
  });
});

describe("inviting a member", () => {
  const schema = inviteMemberSchema(en);
  const good = { displayName: "Nimal Silva", email: "nimal@bor.gov.lk", roles: ["STAFF"], departmentId: "", locationId: "" };

  it("needs at least one role", () => {
    expect(schema.safeParse(good).success).toBe(true);
    expect(messages(schema.safeParse({ ...good, roles: [] }))).toEqual({ roles: en.members.form.rolesRequired });
  });

  it("accepts several roles, and no role the backend does not know", () => {
    expect(schema.safeParse({ ...good, roles: ["STAFF", "IT_OFFICER"] }).success).toBe(true);
    expect(schema.safeParse({ ...good, roles: ["PLATFORM_ADMIN"] }).success).toBe(false);
  });

  it("sends an empty placement as none", () => {
    expect(placementId("")).toBeNull();
    expect(placementId("abc")).toBe("abc");
  });

  const member: Member = {
    id: "m1",
    userId: "u1",
    email: "nimal@bor.gov.lk",
    displayName: "Nimal Silva",
    status: "REMOVED",
    roles: ["STAFF", "INSTITUTION_ADMIN"],
    department: { id: "d1", code: "FIN", name: "Finance", active: false },
    location: { id: "l1", code: "HQ", name: "Head Office", active: true },
    invitationExpiresAt: null,
    acceptedAt: null,
    createdAt: "",
  };

  it("starts an edit from where the member is, even in a department no longer in use", () => {
    expect(memberAccessValues(member)).toEqual({
      roles: ["INSTITUTION_ADMIN", "STAFF"],
      departmentId: "d1",
      locationId: "l1",
    });
  });

  it("starts a new invitation only with places that can still be chosen", () => {
    expect(inviteAgainValues(member)).toEqual({
      displayName: "Nimal Silva",
      email: "nimal@bor.gov.lk",
      roles: ["INSTITUTION_ADMIN", "STAFF"],
      departmentId: "",
      locationId: "l1",
    });
  });
});

describe("the department and location form", () => {
  const values = { ...unitFormValues(), name: "Finance Division", code: "FINANCE" };

  it("asks a department only for a name and a code", () => {
    const schema = unitSchema(en, "departments");
    expect(schema.safeParse(values).success).toBe(true);
    expect(messages(schema.safeParse(unitFormValues()))).toEqual({
      name: en.structure.form.nameRequired,
      code: en.structure.form.codeRequired,
    });
  });

  it("asks a location for its kind as well", () => {
    const schema = unitSchema(en, "locations");
    expect(messages(schema.safeParse(values))).toEqual({ type: en.structure.form.typeRequired });
    expect(schema.safeParse({ ...values, type: "HEAD_OFFICE" }).success).toBe(true);
    expect(schema.safeParse({ ...values, type: "MOON_BASE" }).success).toBe(false);
  });

  it("sends a department without a location's fields", () => {
    expect(unitDetails({ ...values, type: "HEAD_OFFICE", district: "Kandy" }, "departments")).toEqual({
      code: "FINANCE",
      name: "Finance Division",
      nameSi: "",
      nameTa: "",
    });
    expect(unitDetails({ ...values, type: "HEAD_OFFICE", district: "Kandy" }, "locations")).toMatchObject({
      type: "HEAD_OFFICE",
      district: "Kandy",
      address: "",
      contactPhone: "",
    });
  });

  it("starts an edit of a location with all its details", () => {
    expect(
      unitFormValues({
        id: "1",
        code: "HQ",
        name: "Head Office",
        nameSi: null,
        nameTa: null,
        type: "HEAD_OFFICE",
        address: "1 Main St",
        district: null,
        contactPhone: null,
        active: true,
        version: 1,
        createdAt: "",
        updatedAt: "",
      }),
    ).toMatchObject({ type: "HEAD_OFFICE", address: "1 Main St", district: "" });
  });
});
