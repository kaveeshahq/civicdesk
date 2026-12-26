"use client";

import { useEffect, useState } from "react";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";

import { TextareaField, TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { LaterSelect } from "@/components/forms/later-select";
import { RadioCards } from "@/components/forms/radio-cards";
import { FieldGroup } from "@/components/ui/field";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Asset } from "@/lib/api/types";
import {
  GIVE_FIELDS,
  giveSchema,
  giving,
  HOLDER_KINDS,
  NAME_MAX,
  NOTE_MAX,
  type GiveValues,
} from "@/lib/assets/asset-schema";
import { HOLDER_CHOICES_LIMIT, useGiveAsset, useHolderChoices } from "@/lib/assets/queries";
import { todayAsDay } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useUnitChoices } from "@/lib/structure/queries";

/**
 * Gives an asset to someone: a member, a person without an account, or a department as a
 * whole. Whoever held it before no longer does, from the same day.
 */
export function GiveSheet({
  open,
  onClose,
  asset,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  asset: Asset;
  onSaved: (saved: Asset) => void;
}) {
  const t = useT();
  const g = t.assets.give;
  const { institutionId } = useWorkspace();
  const give = useGiveAsset(institutionId, asset.id);

  // Decided when the panel opens: once saved, the asset has its new holder at once, and the
  // panel must not change its title and words while it slides shut.
  const [before] = useState(() => asset.assignment);
  const [today] = useState(() => todayAsDay());
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<GiveValues>({
    resolver: zodResolver(giveSchema(t, today, before?.assignedOn ?? null)),
    defaultValues: { kind: "MEMBER", departmentId: "", membershipId: "", holderName: "", assignedOn: today, note: "" },
  });
  const { errors, isDirty } = form.formState;
  const [kind, departmentId, membershipId] = useWatch({
    control: form.control,
    name: ["kind", "departmentId", "membershipId"],
  });

  const departments = useUnitChoices(institutionId, "departments", open);
  const people = useHolderChoices(institutionId, departmentId || null, open && kind === "MEMBER");
  // Whoever has it already is not offered: passing it on means to somebody else.
  const members = (people.data?.members ?? []).filter((member) => member.id !== before?.holder?.membershipId);
  const chosen = members.find((member) => member.id === membershipId) ?? null;

  // Another department lists other people: whoever was picked from the old list is let go.
  useEffect(() => {
    form.setValue("membershipId", "");
  }, [departmentId, form]);

  function submit(values: GiveValues) {
    setFormError(null);
    give.mutate(giving(values, chosen?.department?.id ?? null), {
      onSuccess: onSaved,
      onError: (error) => {
        const at = (field: keyof GiveValues) =>
          form.setError(field, { type: "server", message: describeError(error, t) }, { shouldFocus: true });
        if (isApiError(error, "asset.holder-not-active") || isApiError(error, "membership.not-found")) {
          at("membershipId");
          return;
        }
        if (isApiError(error, "asset.date-in-future") || isApiError(error, "asset.ended-before-assigned")) {
          at("assignedOn");
          return;
        }
        if (isApiError(error, "department.inactive") || isApiError(error, "department.not-found")) {
          at("departmentId");
          return;
        }
        setFormError(applyServerErrors(error, form.setError, GIVE_FIELDS, t));
      },
    });
  }

  const departmentChoices = (departments.data?.content ?? []).map((choice) => ({ value: choice.id, label: choice.name }));
  const holderNow = before?.holder?.name ?? before?.department?.name ?? "";

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(before ? g.passOnTitle : g.title, { number: asset.assetNumber })}
      description={before ? fill(g.passOnBody, { holder: holderNow }) : g.body}
      dirty={isDirty}
      busy={give.isPending}
      error={formError}
      submitLabel={g.submit}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <RadioCards
          legend={g.kind}
          options={HOLDER_KINDS.map((option) => ({ value: option, label: g.kinds[option], hint: g.kindHints[option] }))}
          registration={form.register("kind")}
          error={errors.kind?.message}
        />

        {kind === "MEMBER" && (
          <>
            <LaterSelect
              control={form.control}
              name="departmentId"
              label={g.narrow}
              optional
              hint={g.narrowHint}
              noneLabel={g.narrowAny}
              choices={departmentChoices}
              loading={departments.isPending}
            />
            <LaterSelect
              control={form.control}
              name="membershipId"
              label={g.member}
              placeholder={people.isPending ? g.loading : g.memberPlaceholder}
              hint={
                people.isError
                  ? g.peopleFailed
                  : chosen?.department
                    ? fill(g.alsoDepartment, { department: chosen.department.name })
                    : people.data?.more
                      ? fill(g.morePeople, { count: HOLDER_CHOICES_LIMIT })
                      : people.isSuccess && members.length === 0
                        ? g.noPeople
                        : undefined
              }
              choices={members.map((member) => ({ value: member.id, label: member.displayName }))}
              loading={people.isPending}
            />
          </>
        )}

        {kind === "NAME" && (
          <>
            <TextField
              label={g.name}
              placeholder={g.namePlaceholder}
              autoComplete="off"
              maxLength={NAME_MAX}
              error={errors.holderName?.message}
              {...form.register("holderName")}
            />
            <LaterSelect
              control={form.control}
              name="departmentId"
              label={g.theirDepartment}
              optional
              noneLabel={g.noDepartment}
              choices={departmentChoices}
              loading={departments.isPending}
            />
          </>
        )}

        {kind === "DEPARTMENT" && (
          <LaterSelect
            control={form.control}
            name="departmentId"
            label={g.department}
            placeholder={g.departmentPlaceholder}
            choices={departmentChoices}
            loading={departments.isPending}
          />
        )}

        <TextField
          label={g.assignedOn}
          type="date"
          min={before?.assignedOn}
          max={today}
          error={errors.assignedOn?.message}
          {...form.register("assignedOn")}
        />
        <TextareaField
          label={g.note}
          optional
          hint={g.noteHint}
          rows={2}
          maxLength={NOTE_MAX}
          error={errors.note?.message}
          {...form.register("note")}
        />
      </FieldGroup>
    </FormSheet>
  );
}
