"use client";

import { useId, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { zodResolver } from "@hookform/resolvers/zod";
import { Controller, useForm, useWatch, type Control, type FieldPath, type FieldValues } from "react-hook-form";

import { SelectField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import type { IssuedLink } from "@/components/invitation-link-dialog";
import { Notice } from "@/components/notice";
import { Checkbox } from "@/components/ui/checkbox";
import { FieldError, FieldGroup, FieldLegend, FieldSet } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { InstitutionRole, Member, UnitRef } from "@/lib/api/types";
import { useWorkspace } from "@/lib/institutions/workspace";
import {
  inviteAgainValues,
  inviteMemberSchema,
  memberAccessSchema,
  memberAccessValues,
  placementId,
  type InviteMemberValues,
  type MemberAccessValues,
} from "@/lib/members/member-schema";
import { useInviteMember, useUpdateMember } from "@/lib/members/queries";
import { ROLES } from "@/lib/members/rules";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { queryKeys } from "@/lib/query-keys";
import { CHOICES_LIMIT, useUnitChoices } from "@/lib/structure/queries";

/**
 * Invites a person, or invites one again. Give it a new `key` at every opening.
 *
 * @param again the person to invite again; their name and address are fixed, and only the
 * roles and placement can be changed before the new link is made
 */
export function InviteMemberSheet({
  open,
  onClose,
  again,
  onIssued,
}: {
  open: boolean;
  onClose: () => void;
  again: Member | null;
  onIssued: (link: IssuedLink) => void;
}) {
  const t = useT();
  const f = t.members.form;
  const { institutionId, institution } = useWorkspace();
  const invite = useInviteMember(institutionId);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<InviteMemberValues>({
    resolver: zodResolver(inviteMemberSchema(t)),
    defaultValues: again
      ? inviteAgainValues(again)
      : { displayName: "", email: "", roles: [], departmentId: "", locationId: "" },
  });
  const { errors, isDirty } = form.formState;

  function submit(values: InviteMemberValues) {
    setFormError(null);
    invite.mutate(
      {
        email: values.email,
        displayName: values.displayName,
        roles: values.roles,
        departmentId: placementId(values.departmentId),
        locationId: placementId(values.locationId),
      },
      {
        onSuccess: (issued) =>
          onIssued({
            token: issued.token,
            email: issued.email,
            name: values.displayName,
            expiresAt: issued.expiresAt,
            institutionName: institution?.name ?? "",
          }),
        onError: (error) => {
          if (
            isApiError(error, "membership.already-exists") ||
            isApiError(error, "membership.platform-administrator-not-allowed")
          ) {
            form.setError("email", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
            return;
          }
          if (placementRefused(error, form.setError, t)) {
            return;
          }
          setFormError(
            applyServerErrors(error, form.setError, ["displayName", "email", "roles", "departmentId", "locationId"], t),
          );
        },
      },
    );
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={again ? fill(f.againTitle, { name: again.displayName }) : f.inviteTitle}
      description={again ? f.againBody : f.inviteBody}
      // Inviting again is worth sending even with nothing changed, but closing it loses nothing.
      dirty={isDirty}
      busy={invite.isPending}
      error={formError}
      submitLabel={f.submitInvite}
      busyLabel={f.submittingInvite}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextField
          label={f.displayName}
          placeholder={f.displayNamePlaceholder}
          hint={again ? undefined : f.displayNameHint}
          autoComplete="off"
          autoFocus={!again}
          readOnly={Boolean(again)}
          className={again ? "bg-muted" : undefined}
          error={errors.displayName?.message}
          {...form.register("displayName")}
        />
        <TextField
          label={f.email}
          hint={again ? undefined : f.emailHint}
          type="email"
          inputMode="email"
          autoComplete="off"
          autoCapitalize="none"
          spellCheck={false}
          placeholder={t.login.emailPlaceholder}
          readOnly={Boolean(again)}
          className={again ? "bg-muted" : undefined}
          error={errors.email?.message}
          {...form.register("email")}
        />
        <AccessFields control={form.control} current={null} />
      </FieldGroup>
    </FormSheet>
  );
}

/** Changes what a member may do and where they are placed. Give it a new `key` at every opening. */
export function MemberAccessSheet({
  open,
  onClose,
  member,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  member: Member;
  onSaved: (saved: Member) => void;
}) {
  const t = useT();
  const f = t.members.form;
  const queryClient = useQueryClient();
  const { institutionId, membership } = useWorkspace();
  const update = useUpdateMember(institutionId);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<MemberAccessValues>({
    resolver: zodResolver(memberAccessSchema(t)),
    defaultValues: memberAccessValues(member),
  });
  const { isDirty } = form.formState;
  const self = member.id === membership.membershipId;
  const roles = useWatch({ control: form.control, name: "roles" });
  const removingOwnAdmin = self && member.roles.includes("INSTITUTION_ADMIN") && !roles.includes("INSTITUTION_ADMIN");

  function submit(values: MemberAccessValues) {
    setFormError(null);
    update.mutate(
      {
        memberId: member.id,
        roles: values.roles,
        departmentId: placementId(values.departmentId),
        locationId: placementId(values.locationId),
      },
      {
        onSuccess: (saved) => {
          if (self) {
            // The person's own menu and buttons follow their new roles at once.
            void queryClient.invalidateQueries({ queryKey: queryKeys.membership(institutionId) });
          }
          onSaved(saved);
        },
        onError: (error) => {
          if (placementRefused(error, form.setError, t)) {
            return;
          }
          setFormError(applyServerErrors(error, form.setError, ["roles", "departmentId", "locationId"], t));
        },
      },
    );
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(f.editTitle, { name: member.displayName })}
      description={f.editBody}
      dirty={isDirty}
      busy={update.isPending}
      error={formError}
      notice={removingOwnAdmin ? <Notice tone="warning">{f.removingOwnAdmin}</Notice> : null}
      submitLabel={f.submitEdit}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <div className="rounded-lg border bg-muted/40 px-3 py-2.5">
          <p className="truncate text-sm font-medium">{member.displayName}</p>
          <p className="truncate text-sm text-muted-foreground">{member.email}</p>
        </div>
        <AccessFields control={form.control} current={member} />
      </FieldGroup>
    </FormSheet>
  );
}

/** A department or location that is no longer in use was refused: say so at its own field. */
function placementRefused(
  error: unknown,
  setError: (name: "departmentId" | "locationId", error: { type: string; message: string }) => void,
  t: ReturnType<typeof useT>,
): boolean {
  if (isApiError(error, "department.inactive") || isApiError(error, "department.not-found")) {
    setError("departmentId", { type: "server", message: describeError(error, t) });
    return true;
  }
  if (isApiError(error, "location.inactive") || isApiError(error, "location.not-found")) {
    setError("locationId", { type: "server", message: describeError(error, t) });
    return true;
  }
  return false;
}

interface AccessShape extends FieldValues {
  roles: InstitutionRole[];
  departmentId: string;
  locationId: string;
}

/** The part both forms share: which roles, which department, which location. */
function AccessFields<T extends AccessShape>({ control, current }: { control: Control<T>; current: Member | null }) {
  const t = useT();
  const f = t.members.form;
  const id = useId();
  const { institutionId } = useWorkspace();
  const departments = useUnitChoices(institutionId, "departments");
  const locations = useUnitChoices(institutionId, "locations");

  return (
    <>
      <Controller
        control={control}
        name={"roles" as FieldPath<T>}
        render={({ field, fieldState }) => {
          const chosen = (field.value ?? []) as InstitutionRole[];
          return (
            <FieldSet aria-describedby={`${id}-roles-hint ${id}-roles-error`}>
              <FieldLegend variant="label">
                {f.roles}
              </FieldLegend>
              <p id={`${id}-roles-hint`} className="-mt-1.5 text-sm text-muted-foreground">
                {f.rolesHint}
              </p>
              <div className="space-y-2">
                {ROLES.map((role, index) => {
                  const checked = chosen.includes(role);
                  return (
                    <label
                      key={role}
                      className="flex cursor-pointer gap-3 rounded-lg border bg-card p-3 has-data-checked:border-primary/40 has-data-checked:bg-primary/5 has-[:focus-visible]:ring-3 has-[:focus-visible]:ring-ring/50"
                    >
                      <Checkbox
                        ref={index === 0 ? field.ref : undefined}
                        checked={checked}
                        onCheckedChange={(next) =>
                          field.onChange(
                            next === true ? ROLES.filter((r) => r === role || chosen.includes(r)) : chosen.filter((r) => r !== role),
                          )
                        }
                        onBlur={field.onBlur}
                        // Named by the role alone; what it allows is read after it, once.
                        aria-labelledby={`${id}-role-name-${role}`}
                        aria-describedby={`${id}-role-${role}`}
                        aria-invalid={fieldState.error ? true : undefined}
                        className="mt-0.5"
                      />
                      <span className="min-w-0 space-y-0.5">
                        <span id={`${id}-role-name-${role}`} className="block text-sm font-medium">
                          {t.roles[role]}
                        </span>
                        <span id={`${id}-role-${role}`} className="block text-sm leading-relaxed text-muted-foreground">
                          {t.roleDescriptions[role]}
                        </span>
                      </span>
                    </label>
                  );
                })}
              </div>
              <FieldError
                id={`${id}-roles-error`}
                errors={fieldState.error ? [{ message: fieldState.error.message }] : undefined}
              />
            </FieldSet>
          );
        }}
      />

      <FieldSet>
        <FieldLegend variant="label">
          {f.placement}
        </FieldLegend>
        <p className="-mt-1.5 text-sm text-muted-foreground">{f.placementHint}</p>
        <ManagerHint control={control} />
        <FieldGroup className="gap-4">
          <PlacementField
            control={control}
            name="departmentId"
            label={f.department}
            noneLabel={f.noDepartment}
            emptyHint={f.noDepartmentsYet}
            choices={departments.data?.content}
            total={departments.data?.page.totalElements}
            current={current?.department ?? null}
          />
          <PlacementField
            control={control}
            name="locationId"
            label={f.location}
            noneLabel={f.noLocation}
            emptyHint={f.noLocationsYet}
            choices={locations.data?.content}
            total={locations.data?.page.totalElements}
            current={current?.location ?? null}
          />
        </FieldGroup>
      </FieldSet>
    </>
  );
}

/** A Department Manager without a department sees nothing. Say so before it is saved. */
function ManagerHint<T extends AccessShape>({ control }: { control: Control<T> }) {
  const t = useT();
  const roles = useWatch({ control, name: "roles" as FieldPath<T> }) as InstitutionRole[] | undefined;
  const departmentId = useWatch({ control, name: "departmentId" as FieldPath<T> }) as string | undefined;
  if (!roles?.includes("DEPARTMENT_MANAGER") || departmentId) {
    return null;
  }
  return <Notice tone="warning">{t.members.form.managerNeedsDepartment}</Notice>;
}

function PlacementField<T extends AccessShape>({
  control,
  name,
  label,
  noneLabel,
  emptyHint,
  choices,
  total,
  current,
}: {
  control: Control<T>;
  name: "departmentId" | "locationId";
  label: string;
  noneLabel: string;
  emptyHint: string;
  choices: readonly { id: string; name: string; code: string }[] | undefined;
  total: number | undefined;
  /** Where the member is now. Offered even if it is no longer in use, so it is not lost by editing. */
  current: UnitRef | null;
}) {
  const t = useT();
  const f = t.members.form;
  const listed = choices ?? [];
  const keepCurrent = current !== null && !listed.some((choice) => choice.id === current.id);
  const hint =
    choices !== undefined && listed.length === 0 && !keepCurrent
      ? emptyHint
      : total !== undefined && total > CHOICES_LIMIT
        ? fill(f.tooManyUnits, { count: CHOICES_LIMIT })
        : undefined;

  return (
    <Controller
      control={control}
      name={name as FieldPath<T>}
      render={({ field, fieldState }) => (
        <SelectField
          label={label}
          optional
          hint={hint}
          error={fieldState.error?.message}
          name={field.name}
          ref={field.ref}
          value={(field.value as string) ?? ""}
          onChange={field.onChange}
          onBlur={field.onBlur}
        >
          <option value="">{noneLabel}</option>
          {keepCurrent && current && (
            <option value={current.id}>
              {current.active ? current.name : fill(t.members.unitInactive, { name: current.name })}
            </option>
          )}
          {listed.map((choice) => (
            <option key={choice.id} value={choice.id}>
              {choice.name}
            </option>
          ))}
        </SelectField>
      )}
    />
  );
}
