"use client";

import { useEffect, useState } from "react";
import { Ban, MailPlus, Pencil, RotateCcw, SearchX, UserMinus, UserPlus, Users, type LucideIcon } from "lucide-react";
import { toast } from "sonner";

import { ConfirmDialog } from "@/components/confirm-dialog";
import { InvitationLinkDialog, type IssuedLink } from "@/components/invitation-link-dialog";
import { FilterSelect } from "@/components/lists/filter-select";
import { ListFrame } from "@/components/lists/list-frame";
import { Pager } from "@/components/lists/pager";
import { RowActions, type RowAction } from "@/components/lists/row-actions";
import { Notice } from "@/components/notice";
import { PageHeader } from "@/components/page-header";
import { InviteMemberSheet, MemberAccessSheet } from "@/components/screens/member-form-sheet";
import { EmptyState } from "@/components/states/empty-state";
import { SectionNotFound } from "@/components/states/section-not-found";
import { StatusBadge, type BadgeTone } from "@/components/status-badge";
import { Avatar, AvatarFallback } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { describeError } from "@/lib/api/error-messages";
import type { Member, UnitRef } from "@/lib/api/types";
import { formatDate, formatDateTime, initials } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { readChoice, readId, readPage } from "@/lib/list-params";
import { useChangeMemberStatus, useMemberList, type MemberStatusAction } from "@/lib/members/queries";
import {
  MEMBER_STATUSES,
  memberActions,
  memberStanding,
  ROLES,
  sortRoles,
  type MemberAction,
  type MemberStanding,
} from "@/lib/members/rules";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes } from "@/lib/routes";
import { useUnitChoices } from "@/lib/structure/queries";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { useListParams } from "@/lib/use-list-params";
import { useNow } from "@/lib/use-now";
import { usePanel } from "@/lib/use-panel";

const standingTone: Record<MemberStanding, BadgeTone> = {
  ACTIVE: "success",
  INVITED: "info",
  INVITATION_EXPIRED: "warning",
  SUSPENDED: "warning",
  REMOVED: "neutral",
};

const actionIcon: Record<MemberAction, LucideIcon> = {
  edit: Pencil,
  inviteAgain: MailPlus,
  suspend: Ban,
  reinstate: RotateCcw,
  remove: UserMinus,
};

interface Confirming {
  action: MemberStatusAction;
  member: Member;
}

/** The people of the institution: who they are, what they may do, and where they work. */
export function MembersScreen() {
  const { institutionId, can } = useWorkspace();
  if (!can("institution.member.view") && !can("institution.member.manage")) {
    return <SectionNotFound home={routes.workspace(institutionId)} />;
  }
  return <People />;
}

function People() {
  const t = useT();
  const text = t.members;
  const { institutionId, institution, membership, can } = useWorkspace();
  const canManage = can("institution.member.manage");
  const institutionName = institution?.name ?? "";
  const now = useNow();

  const { params, set } = useListParams();
  const filters = {
    status: readChoice(params.get("status"), MEMBER_STATUSES),
    role: readChoice(params.get("role"), ROLES),
    departmentId: readId(params.get("department")),
    locationId: readId(params.get("location")),
    page: readPage(params.get("page")),
  };
  const list = useMemberList(institutionId, filters);
  const departments = useUnitChoices(institutionId, "departments");
  const locations = useUnitChoices(institutionId, "locations");
  const changeStatus = useChangeMemberStatus(institutionId);

  const inviteForm = usePanel<Member | null>();
  const accessForm = usePanel<Member>();
  const [confirming, setConfirming] = useState<Confirming | null>(null);
  const [issued, setIssued] = useState<IssuedLink | null>(null);
  // The link's secret is not kept once the page is left.
  useCloseOnLeave(() => {
    setIssued(null);
    setConfirming(null);
  });

  const rows = list.data?.content ?? [];
  const filtered = Boolean(filters.status || filters.role || filters.departmentId || filters.locationId);

  const totalPages = list.data?.page.totalPages;
  useEffect(() => {
    if (!list.isPlaceholderData && totalPages !== undefined && totalPages > 0 && filters.page > totalPages) {
      set({ page: totalPages }, { replace: true });
    }
  }, [list.isPlaceholderData, totalPages, filters.page, set]);

  function ask(action: MemberStatusAction, member: Member) {
    changeStatus.reset();
    setConfirming({ action, member });
  }

  function confirm() {
    if (!confirming) {
      return;
    }
    const { action, member } = confirming;
    const done = action === "remove" && member.status === "INVITED" ? "cancel" : action;
    changeStatus.mutate(
      { memberId: member.id, action },
      {
        onSuccess: () => {
          setConfirming(null);
          toast.success(fill(text.confirm.done[done], { name: member.displayName }));
        },
      },
    );
  }

  function rowActions(member: Member): RowAction[] {
    return memberActions(member, membership.membershipId).map(({ action, blocked }) => {
      const cancelling = action === "remove" && member.status === "INVITED";
      return {
        key: action,
        label: cancelling ? text.actions.cancelInvitation : text.actions[action],
        icon: actionIcon[action],
        destructive: action === "suspend" || action === "remove",
        blockedReason: blocked === "self" ? text.actions.selfBlocked : undefined,
        onSelect: () => {
          if (action === "edit") {
            accessForm.show(member);
          } else if (action === "inviteAgain") {
            inviteForm.show(member);
          } else {
            ask(action, member);
          }
        },
      };
    });
  }

  const inviteButton = canManage ? (
    <Button onClick={() => inviteForm.show(null)}>
      <UserPlus aria-hidden="true" />
      {text.invite}
    </Button>
  ) : null;

  const unitOptions = (units: readonly { id: string; name: string }[] | undefined) =>
    (units ?? []).map((unit) => ({ value: unit.id, label: unit.name }));

  const confirmKind = confirming
    ? confirming.action === "remove" && confirming.member.status === "INVITED"
      ? "cancel"
      : confirming.action
    : null;
  const confirmNames = { name: confirming?.member.displayName ?? "", institution: institutionName };

  return (
    <>
      <PageHeader
        title={text.title}
        description={fill(text.subtitle, { institution: institutionName })}
        actions={inviteButton}
      />

      {!canManage && (
        <Notice className="mb-4">{text.readOnly}</Notice>
      )}

      <div role="group" aria-label={text.filters} className="mb-4 flex flex-col gap-2 sm:flex-row sm:flex-wrap">
        <FilterSelect
          label={text.statusFilter}
          value={filters.status}
          onChange={(status) => set({ status })}
          anyLabel={text.currentOnly}
          options={MEMBER_STATUSES.map((status) => ({ value: status, label: t.memberStatus[status] }))}
        />
        <FilterSelect
          label={text.roleFilter}
          value={filters.role}
          onChange={(role) => set({ role })}
          anyLabel={text.anyRole}
          options={ROLES.map((role) => ({ value: role, label: t.roles[role] }))}
        />
        {(departments.data?.content.length ?? 0) > 0 && (
          <FilterSelect
            label={text.departmentFilter}
            value={filters.departmentId}
            onChange={(department) => set({ department })}
            anyLabel={text.anyDepartment}
            options={unitOptions(departments.data?.content)}
          />
        )}
        {(locations.data?.content.length ?? 0) > 0 && (
          <FilterSelect
            label={text.locationFilter}
            value={filters.locationId}
            onChange={(location) => set({ location })}
            anyLabel={text.anyLocation}
            options={unitOptions(locations.data?.content)}
          />
        )}
      </div>

      <ListFrame
        label={text.title}
        pending={list.isPending}
        error={list.isError && !list.data ? list.error : null}
        loadFailedTitle={text.loadFailed}
        onRetry={() => void list.refetch()}
        retrying={list.isFetching}
        updating={list.isPlaceholderData}
        empty={
          rows.length > 0 ? null : filtered ? (
            <EmptyState
              icon={SearchX}
              title={text.noMatchTitle}
              action={
                <Button
                  variant="outline"
                  onClick={() => set({ status: null, role: null, department: null, location: null })}
                >
                  {t.common.clearFilters}
                </Button>
              }
            >
              {text.noMatchBody}
            </EmptyState>
          ) : (
            <EmptyState icon={Users} title={text.emptyTitle} action={inviteButton}>
              {text.emptyBody}
            </EmptyState>
          )
        }
      >
        <ul className="divide-y">
          {rows.map((member) => (
            <MemberRow
              key={member.id}
              member={member}
              standing={memberStanding(member, now)}
              self={member.id === membership.membershipId}
              actions={canManage ? rowActions(member) : []}
            />
          ))}
        </ul>
      </ListFrame>

      {list.data && <Pager page={list.data.page} shown={rows.length} onPage={(page) => set({ page })} />}

      <InviteMemberSheet
        key={`invite-${inviteForm.seq}`}
        open={inviteForm.open}
        onClose={inviteForm.hide}
        again={inviteForm.target}
        onIssued={(link) => {
          inviteForm.hide();
          setIssued(link);
        }}
      />

      {accessForm.target && (
        <MemberAccessSheet
          key={`access-${accessForm.seq}`}
          open={accessForm.open}
          onClose={accessForm.hide}
          member={accessForm.target}
          onSaved={(saved) => {
            accessForm.hide();
            toast.success(fill(text.form.saved, { name: saved.displayName }));
          }}
        />
      )}

      <InvitationLinkDialog issued={issued} onClose={() => setIssued(null)} />

      <ConfirmDialog
        open={confirming !== null}
        onClose={() => setConfirming(null)}
        title={confirmKind ? fill(text.confirm[`${confirmKind}Title`], confirmNames) : ""}
        confirmLabel={confirmKind ? text.confirm[`${confirmKind}Confirm`] : ""}
        dismissLabel={confirmKind === "cancel" ? text.confirm.cancelKeep : undefined}
        busyLabel={text.confirm.working}
        destructive={confirmKind !== "reinstate"}
        pending={changeStatus.isPending}
        error={changeStatus.isError ? describeError(changeStatus.error, t) : null}
        onConfirm={confirm}
      >
        {confirmKind ? fill(text.confirm[`${confirmKind}Body`], confirmNames) : ""}
      </ConfirmDialog>
    </>
  );
}

function MemberRow({
  member,
  standing,
  self,
  actions,
}: {
  member: Member;
  standing: MemberStanding;
  self: boolean;
  actions: RowAction[];
}) {
  const t = useT();
  const text = t.members;
  const roles = sortRoles(member.roles);
  const unit = (ref: UnitRef) => (ref.active ? ref.name : fill(text.unitInactive, { name: ref.name }));
  const placement = [member.department, member.location].filter((ref): ref is UnitRef => ref !== null).map(unit);

  const note =
    standing === "INVITATION_EXPIRED" && member.invitationExpiresAt
      ? fill(text.invitationExpired, { date: formatDateTime(member.invitationExpiresAt) })
      : standing === "INVITED" && member.invitationExpiresAt
        ? fill(text.invitedUntil, { date: formatDateTime(member.invitationExpiresAt) })
        : member.acceptedAt && standing !== "REMOVED"
          ? fill(text.joined, { date: formatDate(member.acceptedAt) })
          : null;

  return (
    <li className="flex items-start gap-3 px-4 py-3.5" data-testid="member-row">
      <Avatar className="mt-0.5 size-9 shrink-0">
        <AvatarFallback className="bg-primary/10 text-sm font-medium text-primary" aria-hidden="true">
          {initials(member.displayName)}
        </AvatarFallback>
      </Avatar>
      <div className="grid min-w-0 flex-1 gap-x-6 gap-y-1.5 md:grid-cols-[minmax(0,1.3fr)_minmax(0,1fr)]">
        <div className="min-w-0">
          <p className="flex flex-wrap items-center gap-x-2 text-sm font-semibold">
            <span className="truncate">{member.displayName}</span>
            {self && <StatusBadge>{text.you}</StatusBadge>}
          </p>
          <p className="truncate text-sm text-muted-foreground">{member.email}</p>
          {note && <p className="mt-0.5 text-xs text-muted-foreground">{note}</p>}
        </div>
        <div className="min-w-0 space-y-1">
          {roles.length > 0 && (
            <ul className="flex flex-wrap gap-1.5" aria-label={text.form.roles}>
              {roles.map((role) => (
                <li key={role}>
                  <StatusBadge tone={role === "INSTITUTION_ADMIN" ? "info" : "neutral"}>{t.roles[role] ?? role}</StatusBadge>
                </li>
              ))}
            </ul>
          )}
          <p className="truncate text-sm text-muted-foreground">
            {placement.length > 0 ? placement.join(" · ") : text.noPlacement}
          </p>
        </div>
      </div>
      <div className="flex shrink-0 items-center gap-1">
        <StatusBadge tone={standingTone[standing]}>{t.memberStatus[standing] ?? standing}</StatusBadge>
        <RowActions name={member.displayName} actions={actions} />
      </div>
    </li>
  );
}
