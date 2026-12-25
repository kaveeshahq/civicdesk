"use client";

import { useState, type ReactNode } from "react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { zodResolver } from "@hookform/resolvers/zod";
import { ArrowLeft, Check, Pencil, UserPlus } from "lucide-react";
import { useForm } from "react-hook-form";
import { toast } from "sonner";
import { cn } from "cn";

import { ConfirmDialog } from "@/components/confirm-dialog";
import { TextField } from "@/components/forms/fields";
import { FormSheet } from "@/components/forms/form-sheet";
import { InvitationLinkDialog, type IssuedLink } from "@/components/invitation-link-dialog";
import { InstitutionFormSheet } from "@/components/screens/platform/institution-form-sheet";
import { ErrorState } from "@/components/states/error-state";
import { institutionStatusTone, StatusBadge } from "@/components/status-badge";
import { Button } from "@/components/ui/button";
import { FieldGroup } from "@/components/ui/field";
import { Skeleton } from "@/components/ui/skeleton";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { Institution, InstitutionStatusChange } from "@/lib/api/types";
import { formatDateTime } from "@/lib/format";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { administratorSchema, type AdministratorValues } from "@/lib/platform/institution-schema";
import {
  canEditInstitution,
  canInviteAdministrator,
  institutionActions,
  useChangeInstitutionStatus,
  useInstitution,
  useInstitutionHistory,
  useInviteAdministrator,
  type InstitutionStatusAction,
} from "@/lib/platform/institutions";
import { routes } from "@/lib/routes";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { usePanel } from "@/lib/use-panel";

/** One institution, as the Platform Administrator looks after it. */
export function InstitutionDetailScreen() {
  const t = useT();
  const text = t.platformInstitutions;
  const { id } = useParams<{ id: string }>();
  const institution = useInstitution(id);

  const back = (
    <Link
      href={routes.platformInstitutions}
      className="mb-4 inline-flex items-center gap-1.5 rounded-md text-sm font-medium text-muted-foreground outline-none hover:text-foreground focus-visible:ring-3 focus-visible:ring-ring/50"
    >
      <ArrowLeft aria-hidden="true" className="size-4" />
      {text.backToList}
    </Link>
  );

  if (institution.isPending) {
    return (
      <>
        {back}
        <div role="status" aria-label={t.app.loading} className="space-y-4">
          <Skeleton className="h-8 w-1/2" />
          <Skeleton className="h-4 w-1/4" />
          <Skeleton className="mt-6 h-40 w-full rounded-xl" />
          <Skeleton className="h-56 w-full rounded-xl" />
        </div>
      </>
    );
  }
  if (!institution.data) {
    const missing = isApiError(institution.error) && [400, 404].includes(institution.error.status);
    return (
      <>
        {back}
        <ErrorState
          error={institution.error}
          title={missing ? text.notFoundTitle : undefined}
          message={missing ? text.notFoundBody : undefined}
          onRetry={missing ? undefined : () => void institution.refetch()}
          retrying={institution.isFetching}
        />
      </>
    );
  }
  return (
    <>
      {back}
      <Loaded institution={institution.data} />
    </>
  );
}

function Loaded({ institution }: { institution: Institution }) {
  const t = useT();
  const text = t.platformInstitutions;
  const latest = useInstitution(institution.id);
  const changeStatus = useChangeInstitutionStatus(institution.id);
  const editForm = usePanel<null>();
  const inviteForm = usePanel<null>();
  const [confirming, setConfirming] = useState<InstitutionStatusAction | null>(null);
  const [issued, setIssued] = useState<IssuedLink | null>(null);
  /** Remembered only while this page is open: the backend does not say who was invited. */
  const [invitedEmail, setInvitedEmail] = useState<string | null>(null);

  // The link's secret is not kept once the page is left.
  useCloseOnLeave(() => {
    setIssued(null);
    setConfirming(null);
  });

  const actions = institutionActions(institution.status);
  const mayInvite = canInviteAdministrator(institution.status);
  const name = institution.name;

  function ask(action: InstitutionStatusAction) {
    changeStatus.reset();
    setConfirming(action);
  }

  function confirm(reason: string) {
    if (!confirming) {
      return;
    }
    const action = confirming;
    const needsReason = action === "suspend" || action === "deactivate";
    changeStatus.mutate(
      { action, reason: needsReason ? reason : undefined },
      {
        onSuccess: () => {
          setConfirming(null);
          toast.success(fill(text.status.done[action], { name }));
        },
      },
    );
  }

  const invite = mayInvite ? (
    <Button variant="outline" onClick={() => inviteForm.show(null)}>
      <UserPlus aria-hidden="true" />
      {text.administrator.invite}
    </Button>
  ) : null;

  return (
    <>
      <div className="mb-6 flex flex-wrap items-start justify-between gap-x-6 gap-y-3">
        <div className="min-w-0 space-y-1.5">
          <h1 className="text-2xl font-semibold tracking-tight text-balance">{name}</h1>
          <p className="flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
            <span className="font-mono text-xs">{institution.code}</span>
            <StatusBadge tone={institutionStatusTone(institution.status)}>
              {t.institutionStatus[institution.status] ?? institution.status}
            </StatusBadge>
          </p>
        </div>
        {canEditInstitution(institution.status) && (
          <Button variant="outline" onClick={() => editForm.show(null)}>
            <Pencil aria-hidden="true" />
            {t.common.edit}
          </Button>
        )}
      </div>

      <div className="space-y-5">
        {institution.status === "PENDING" && (
          <Card title={fill(text.setup.title, { name })} accent>
            <ol className="space-y-4">
              <Step
                number={1}
                done={invitedEmail !== null}
                title={text.setup.stepInvite}
                body={
                  invitedEmail
                    ? fill(text.setup.stepInviteDone, { email: invitedEmail })
                    : text.setup.stepInviteBody
                }
                action={invite}
              />
              <Step
                number={2}
                done={false}
                title={text.setup.stepActivate}
                body={text.setup.stepActivateBody}
                action={
                  <Button variant={invitedEmail ? "default" : "outline"} onClick={() => ask("activate")}>
                    {text.status.activate}
                  </Button>
                }
              />
            </ol>
          </Card>
        )}

        <Card title={text.details.title}>
          <dl className="grid gap-x-8 gap-y-4 sm:grid-cols-2">
            <Detail label={text.details.code} value={institution.code} mono />
            <Detail label={text.details.type} value={t.institutionTypes[institution.type] ?? institution.type} />
            <Detail label={text.details.nameSi} value={institution.nameSi} lang="si" />
            <Detail label={text.details.nameTa} value={institution.nameTa} lang="ta" />
            <Detail label={text.details.contactEmail} value={institution.contactEmail} />
            <Detail label={text.details.contactPhone} value={institution.contactPhone} />
            <Detail label={text.details.address} value={institution.address} wide />
            <Detail label={text.details.created} value={formatDateTime(institution.createdAt)} />
            <Detail label={text.details.updated} value={formatDateTime(institution.updatedAt)} />
          </dl>
        </Card>

        {institution.status !== "PENDING" && (
          <Card title={text.administrator.title}>
            <div className="flex flex-wrap items-center justify-between gap-4">
              <p className="max-w-xl text-sm leading-relaxed text-muted-foreground">
                {mayInvite ? text.administrator.body : text.administrator.bodyClosed}
              </p>
              {invite}
            </div>
          </Card>
        )}

        <Card title={text.status.title}>
          <div className="flex flex-wrap items-center justify-between gap-4">
            <p className="max-w-xl text-sm leading-relaxed text-muted-foreground">
              {text.status.explain[institution.status]}
            </p>
            {actions.length > 0 && (
              <div className="flex flex-wrap gap-2">
                {actions
                  // While being set up, "Switch on" is offered in the steps above instead.
                  .filter((action) => !(institution.status === "PENDING" && action === "activate"))
                  .map((action) => (
                    <Button
                      key={action}
                      variant={action === "deactivate" || action === "suspend" ? "destructive" : "outline"}
                      onClick={() => ask(action)}
                    >
                      {text.status[action]}
                    </Button>
                  ))}
              </div>
            )}
          </div>
        </Card>

        <History institutionId={institution.id} />
      </div>

      <InstitutionFormSheet
        key={`edit-${editForm.seq}`}
        open={editForm.open}
        onClose={editForm.hide}
        institution={institution}
        onSaved={(saved) => {
          editForm.hide();
          toast.success(fill(text.form.saved, { name: saved.name }));
        }}
        onReload={async () => (await latest.refetch()).data}
      />

      <InviteAdministratorSheet
        key={`invite-${inviteForm.seq}`}
        open={inviteForm.open}
        onClose={inviteForm.hide}
        institution={institution}
        onIssued={(link) => {
          inviteForm.hide();
          setInvitedEmail(link.email);
          setIssued(link);
        }}
      />

      <InvitationLinkDialog issued={issued} onClose={() => setIssued(null)} />

      <ConfirmDialog
        open={confirming !== null}
        onClose={() => setConfirming(null)}
        title={confirming ? fill(text.status[`${confirming}Title`], { name }) : ""}
        confirmLabel={confirming ? text.status[`${confirming}Confirm`] : ""}
        busyLabel={text.status.working}
        destructive={confirming === "suspend" || confirming === "deactivate"}
        pending={changeStatus.isPending}
        error={changeStatus.isError ? describeError(changeStatus.error, t) : null}
        reason={
          confirming === "suspend" || confirming === "deactivate"
            ? { label: text.status.reason, hint: text.status.reasonHint }
            : undefined
        }
        typeToConfirm={confirming === "deactivate" ? institution.code : undefined}
        onConfirm={confirm}
      >
        {confirming ? text.status[`${confirming}Body`] : ""}
      </ConfirmDialog>
    </>
  );
}

function Card({ title, accent = false, children }: { title: string; accent?: boolean; children: ReactNode }) {
  return (
    <section className={cn("rounded-xl border bg-card", accent && "border-primary/30 bg-primary/[0.03]")}>
      <h2 className="border-b px-4 py-3 text-sm font-semibold sm:px-5">{title}</h2>
      <div className="p-4 sm:p-5">{children}</div>
    </section>
  );
}

function Step({
  number,
  done,
  title,
  body,
  action,
}: {
  number: number;
  done: boolean;
  title: string;
  body: string;
  action: ReactNode;
}) {
  return (
    <li className="flex flex-wrap items-center gap-x-4 gap-y-3">
      <span
        aria-hidden="true"
        className={cn(
          "flex size-8 shrink-0 items-center justify-center rounded-full text-sm font-semibold",
          done ? "bg-emerald-600 text-white" : "bg-primary/10 text-primary",
        )}
      >
        {done ? <Check className="size-4" /> : number}
      </span>
      <div className="min-w-0 flex-1 basis-56">
        <p className="text-sm font-medium">{title}</p>
        <p className="text-sm leading-relaxed text-muted-foreground">{body}</p>
      </div>
      {action}
    </li>
  );
}

function Detail({
  label,
  value,
  mono = false,
  wide = false,
  lang,
}: {
  label: string;
  value: string | null;
  mono?: boolean;
  wide?: boolean;
  lang?: string;
}) {
  const t = useT();
  return (
    <div className={cn("min-w-0", wide && "sm:col-span-2")}>
      <dt className="text-xs font-medium text-muted-foreground">{label}</dt>
      <dd
        lang={value ? lang : undefined}
        className={cn("mt-0.5 text-sm break-words whitespace-pre-line", mono && "font-mono", !value && "text-muted-foreground")}
      >
        {value || t.common.notSet}
      </dd>
    </div>
  );
}

function historyLabel(change: InstitutionStatusChange, labels: Record<string, string>, reinstated: string): string {
  if (change.fromStatus === "SUSPENDED" && change.toStatus === "ACTIVE") {
    return reinstated;
  }
  return labels[change.toStatus] ?? change.toStatus;
}

function History({ institutionId }: { institutionId: string }) {
  const t = useT();
  const text = t.platformInstitutions.history;
  const history = useInstitutionHistory(institutionId);
  // The backend lists the oldest change first. The newest is what people look for.
  const changes = [...(history.data ?? [])].reverse();

  return (
    <Card title={text.title}>
      {history.isPending ? (
        <div role="status" aria-label={t.app.loading} className="space-y-3">
          <Skeleton className="h-4 w-1/3" />
          <Skeleton className="h-4 w-1/2" />
        </div>
      ) : history.isError && !history.data ? (
        <ErrorState
          className="border-0 py-6"
          title={text.loadFailed}
          error={history.error}
          onRetry={() => void history.refetch()}
          retrying={history.isFetching}
        />
      ) : changes.length === 0 ? (
        <p className="text-sm text-muted-foreground">{text.empty}</p>
      ) : (
        <ol className="space-y-4">
          {changes.map((change) => (
            <li key={change.id} className="flex gap-3">
              <span aria-hidden="true" className="mt-1.5 size-2 shrink-0 rounded-full bg-primary/50" />
              <div className="min-w-0 space-y-0.5">
                <p className="text-sm">
                  <span className="font-medium">{historyLabel(change, text.to, text.reinstated)}</span>
                  <span className="text-muted-foreground">
                    <span aria-hidden="true"> · </span>
                    <time dateTime={change.changedAt}>{formatDateTime(change.changedAt)}</time>
                  </span>
                </p>
                {change.reason && (
                  <p className="text-sm leading-relaxed break-words text-muted-foreground">
                    {fill(text.reason, { reason: change.reason })}
                  </p>
                )}
              </div>
            </li>
          ))}
        </ol>
      )}
    </Card>
  );
}

function InviteAdministratorSheet({
  open,
  onClose,
  institution,
  onIssued,
}: {
  open: boolean;
  onClose: () => void;
  institution: Institution;
  onIssued: (link: IssuedLink) => void;
}) {
  const t = useT();
  const text = t.platformInstitutions.administrator;
  const invite = useInviteAdministrator(institution.id);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<AdministratorValues>({
    resolver: zodResolver(administratorSchema(t)),
    defaultValues: { displayName: "", email: "" },
  });
  const { errors, isDirty } = form.formState;

  function submit(values: AdministratorValues) {
    setFormError(null);
    invite.mutate(values, {
      onSuccess: (issued) =>
        onIssued({
          token: issued.token,
          email: issued.email,
          name: values.displayName,
          expiresAt: issued.expiresAt,
          institutionName: institution.name,
        }),
      onError: (error) => {
        if (
          isApiError(error, "membership.already-exists") ||
          isApiError(error, "membership.platform-administrator-not-allowed")
        ) {
          form.setError("email", { type: "server", message: describeError(error, t) }, { shouldFocus: true });
          return;
        }
        setFormError(applyServerErrors(error, form.setError, ["displayName", "email"], t));
      },
    });
  }

  return (
    <FormSheet
      open={open}
      onClose={onClose}
      title={fill(text.formTitle, { name: institution.name })}
      description={text.formBody}
      dirty={isDirty}
      busy={invite.isPending}
      error={formError}
      submitLabel={text.submit}
      busyLabel={text.submitting}
      onSubmit={form.handleSubmit(submit)}
    >
      <FieldGroup>
        <TextField
          label={text.displayName}
          placeholder={text.displayNamePlaceholder}
          hint={text.displayNameHint}
          autoComplete="off"
          autoFocus
          error={errors.displayName?.message}
          {...form.register("displayName")}
        />
        <TextField
          label={text.email}
          type="email"
          inputMode="email"
          autoComplete="off"
          autoCapitalize="none"
          spellCheck={false}
          placeholder={t.login.emailPlaceholder}
          error={errors.email?.message}
          {...form.register("email")}
        />
        <p className="text-sm leading-relaxed text-muted-foreground">{text.again}</p>
      </FieldGroup>
    </FormSheet>
  );
}
