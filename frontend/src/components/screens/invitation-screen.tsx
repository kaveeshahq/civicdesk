"use client";

import { useEffect, useId, useState } from "react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Check, MailWarning } from "lucide-react";
import { useForm, useWatch } from "react-hook-form";
import { toast } from "sonner";
import { cn } from "cn";

import { PasswordInput } from "@/components/auth/password-input";
import { Notice } from "@/components/notice";
import { ErrorState } from "@/components/states/error-state";
import { Button } from "@/components/ui/button";
import { Field, FieldDescription, FieldError, FieldGroup, FieldLabel } from "@/components/ui/field";
import { Skeleton } from "@/components/ui/skeleton";
import { Spinner } from "@/components/ui/spinner";
import { api, isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import type { AcceptedInvitation, CurrentUser, InvitationPreview } from "@/lib/api/types";
import { useCurrentUser, useSignIn, useSignOut } from "@/lib/auth/session";
import { newPasswordSchema, PASSWORD_MIN, type NewPasswordValues } from "@/lib/auth/sign-in-schema";
import { formatDateTime } from "@/lib/format";
import { invitationStore, readInvitationToken } from "@/lib/invitation-token";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { queryKeys } from "@/lib/query-keys";
import { loginPath, routes } from "@/lib/routes";

/**
 * Where an invitation link leads. A new person chooses a password here; someone who
 * already has an account signs in to it and joins with one click.
 */
export function InvitationScreen() {
  const t = useT();
  const searchParams = useSearchParams();

  // The token comes from the link, or from this tab's memory after a trip to sign in.
  const [token, setToken] = useState(() => {
    if (typeof window === "undefined") {
      return null;
    }
    return (
      readInvitationToken(window.location.hash, searchParams.toString()) ?? invitationStore.read()?.token ?? null
    );
  });

  // Take the token out of the address bar at once, so it is not left in the browser's
  // history or copied along by accident. This tab remembers it until it is used.
  useEffect(() => {
    if (!token) {
      return;
    }
    if (invitationStore.read()?.token !== token) {
      invitationStore.save({ token, email: null });
    }
    if (window.location.hash || window.location.search) {
      window.history.replaceState(null, "", routes.invitation);
    }
  }, [token]);

  // A link pasted into a tab that already shows this page changes only the part after the #,
  // which does not reload the page. Read it then, too.
  useEffect(() => {
    const readAgain = () => {
      const pasted = readInvitationToken(window.location.hash, window.location.search);
      if (pasted) {
        setToken(pasted);
      }
    };
    window.addEventListener("hashchange", readAgain);
    return () => window.removeEventListener("hashchange", readAgain);
  }, []);

  const lookup = useQuery({
    queryKey: queryKeys.invitation(token ?? ""),
    queryFn: () => api.post<InvitationPreview>("/invitations/lookup", { token }),
    enabled: Boolean(token),
    staleTime: Infinity,
    gcTime: 0,
  });
  const me = useCurrentUser();

  const linkIsDead = isApiError(lookup.error, "invitation.invalid");
  useEffect(() => {
    if (linkIsDead) {
      invitationStore.clear();
    }
  }, [linkIsDead]);

  if (!token) {
    return (
      <Problem title={t.invitation.missingTitle} action={t.invitation.goToSignIn}>
        {t.invitation.missingBody}
      </Problem>
    );
  }
  if (lookup.isPending || me.isPending) {
    return (
      <div className="space-y-4" role="status" aria-live="polite">
        <span className="sr-only">{t.invitation.checking}</span>
        <Skeleton className="h-8 w-3/4" />
        <Skeleton className="h-4 w-full" />
        <Skeleton className="h-4 w-5/6" />
        <Skeleton className="mt-6 h-10 w-full" />
        <Skeleton className="h-10 w-full" />
        <Skeleton className="h-11 w-full" />
      </div>
    );
  }
  if (lookup.isError) {
    if (linkIsDead) {
      return (
        <Problem title={t.invitation.invalidTitle} action={t.invitation.goToSignIn}>
          {describeError(lookup.error, t)}
        </Problem>
      );
    }
    return <ErrorState error={lookup.error} onRetry={() => void lookup.refetch()} retrying={lookup.isFetching} />;
  }

  const invitation = lookup.data;
  return (
    <div className="space-y-6">
      <div className="space-y-2">
        <p className="text-sm font-medium text-primary">{fill(t.invitation.greeting, { name: invitation.displayName })}</p>
        <h1 className="text-2xl font-semibold tracking-tight text-balance">
          {fill(t.invitation.title, { institution: invitation.institutionName })}
        </h1>
        <p className="text-sm leading-relaxed text-muted-foreground">
          {fill(invitation.passwordRequired ? t.invitation.newAccountIntro : t.invitation.existingIntro, {
            institution: invitation.institutionName,
          })}
        </p>
      </div>

      <dl className="rounded-lg border bg-muted/40 px-3 py-2.5 text-sm">
        <dt className="text-xs text-muted-foreground">{t.invitation.account}</dt>
        <dd className="font-medium break-all">{invitation.email}</dd>
      </dl>

      {invitation.passwordRequired ? (
        <NewAccount token={token} invitation={invitation} />
      ) : (
        <ExistingAccount token={token} invitation={invitation} user={me.data ?? null} />
      )}

      <p className="text-xs text-muted-foreground">
        {fill(t.invitation.expires, { date: formatDateTime(invitation.expiresAt) })}
      </p>
    </div>
  );
}

function Problem({ title, action, children }: { title: string; action: string; children: string }) {
  return (
    <div className="space-y-5 text-center">
      <span className="mx-auto flex size-12 items-center justify-center rounded-full bg-muted text-muted-foreground">
        <MailWarning aria-hidden="true" className="size-6" />
      </span>
      <div className="space-y-2">
        <h1 className="text-xl font-semibold text-balance">{title}</h1>
        <p className="text-sm leading-relaxed text-pretty text-muted-foreground">{children}</p>
      </div>
      <Button asChild variant="outline">
        <Link href={routes.login}>{action}</Link>
      </Button>
    </div>
  );
}

function useAccept() {
  return useMutation({
    mutationFn: (request: { token: string; password?: string }) =>
      api.post<AcceptedInvitation>("/invitations/accept", request),
  });
}

/** A person new to CivicDesk: choose a password, and the account is ready. */
function NewAccount({ token, invitation }: { token: string; invitation: InvitationPreview }) {
  const t = useT();
  const accept = useAccept();
  const signIn = useSignIn();
  const [formError, setFormError] = useState<string | null>(null);
  const [finishing, setFinishing] = useState(false);
  const id = useId();

  const form = useForm<NewPasswordValues>({
    resolver: zodResolver(newPasswordSchema(t)),
    defaultValues: { password: "", confirm: "" },
  });
  const { errors } = form.formState;
  const typed = Array.from(useWatch({ control: form.control, name: "password" })).length;
  const longEnough = typed >= PASSWORD_MIN;

  function submit(values: NewPasswordValues) {
    setFormError(null);
    accept.mutate(
      { token, password: values.password },
      {
        onSuccess: (accepted) => {
          invitationStore.clear();
          setFinishing(true);
          // The account now exists. Sign straight in, so the person does not have to type
          // the same password a third time. A full page load starts them off cleanly.
          signIn.mutate(
            { email: accepted.email, password: values.password },
            {
              onSuccess: () => window.location.assign(routes.workspace(accepted.institutionId)),
              onError: () => window.location.assign(routes.login),
            },
          );
        },
        onError: (error) => {
          setFormError(
            isApiError(error, "validation.failed")
              ? applyServerErrors(error, form.setError, ["password"], t)
              : describeError(error, t),
          );
        },
      },
    );
  }

  const busy = accept.isPending || finishing;

  return (
    <form onSubmit={form.handleSubmit(submit)} noValidate>
      <FieldGroup>
        {formError && <Notice tone="danger">{formError}</Notice>}
        {/* Lets a password manager save the new password under the right account. */}
        <input type="text" name="username" autoComplete="username" value={invitation.email} readOnly hidden />

        <Field data-invalid={errors.password ? true : undefined}>
          <FieldLabel htmlFor={`${id}-password`}>{t.invitation.password}</FieldLabel>
          <PasswordInput
            id={`${id}-password`}
            autoComplete="new-password"
            autoFocus
            aria-invalid={errors.password ? true : undefined}
            aria-describedby={`${id}-hint ${id}-meter`}
            {...form.register("password")}
          />
          <FieldDescription id={`${id}-hint`}>{t.invitation.passwordHint}</FieldDescription>
          <p
            id={`${id}-meter`}
            aria-live="polite"
            className={cn(
              "flex items-center gap-1.5 text-xs font-medium",
              longEnough ? "text-emerald-700 dark:text-emerald-300" : "text-muted-foreground",
            )}
          >
            {longEnough && <Check aria-hidden="true" className="size-3.5" />}
            {longEnough ? t.invitation.lengthOk : fill(t.invitation.lengthMeter, { count: typed })}
          </p>
          <FieldError errors={[errors.password]} />
        </Field>

        <Field data-invalid={errors.confirm ? true : undefined}>
          <FieldLabel htmlFor={`${id}-confirm`}>{t.invitation.confirm}</FieldLabel>
          <PasswordInput
            id={`${id}-confirm`}
            autoComplete="new-password"
            aria-invalid={errors.confirm ? true : undefined}
            aria-describedby={errors.confirm ? `${id}-confirm-error` : undefined}
            {...form.register("confirm")}
          />
          <FieldError id={`${id}-confirm-error`} errors={[errors.confirm]} />
        </Field>

        <Button type="submit" size="lg" className="w-full" disabled={busy}>
          {busy && <Spinner aria-hidden="true" />}
          {busy ? t.invitation.creating : t.invitation.createAccount}
        </Button>
      </FieldGroup>
    </form>
  );
}

/** Someone who already has an account: they must be signed in to it, then one click joins. */
function ExistingAccount({
  token,
  invitation,
  user,
}: {
  token: string;
  invitation: InvitationPreview;
  user: CurrentUser | null;
}) {
  const t = useT();
  const router = useRouter();
  const queryClient = useQueryClient();
  const accept = useAccept();
  const signOut = useSignOut();
  const institution = invitation.institutionName;

  if (!user) {
    return (
      <div className="space-y-4">
        <Notice>{fill(t.invitation.signInFirstBody, { email: invitation.email })}</Notice>
        <Button
          size="lg"
          className="w-full"
          onClick={() => {
            invitationStore.save({ token, email: invitation.email });
            router.push(loginPath({ next: routes.invitation }));
          }}
        >
          {t.invitation.signInFirst}
        </Button>
      </div>
    );
  }

  if (user.email.toLowerCase() !== invitation.email.toLowerCase()) {
    return (
      <div className="space-y-4">
        <Notice tone="warning" title={t.invitation.wrongAccountTitle}>
          {fill(t.invitation.wrongAccountBody, { invited: invitation.email, current: user.email })}
        </Notice>
        <Button
          size="lg"
          variant="outline"
          className="w-full"
          disabled={signOut.isPending}
          onClick={() => {
            invitationStore.save({ token, email: invitation.email });
            signOut.mutate({ next: routes.invitation });
          }}
        >
          {signOut.isPending && <Spinner aria-hidden="true" />}
          {t.invitation.signOutAndSwitch}
        </Button>
      </div>
    );
  }

  return (
    <div className="space-y-4">
      {accept.isError && <Notice tone="danger">{describeError(accept.error, t)}</Notice>}
      <Button
        size="lg"
        className="w-full"
        disabled={accept.isPending || accept.isSuccess}
        onClick={() =>
          accept.mutate(
            { token },
            {
              onSuccess: async (accepted) => {
                invitationStore.clear();
                await queryClient.invalidateQueries({ queryKey: queryKeys.myInstitutions });
                toast.success(fill(t.invitation.accepted, { institution: accepted.institutionName }));
                router.replace(routes.workspace(accepted.institutionId));
              },
            },
          )
        }
      >
        {(accept.isPending || accept.isSuccess) && <Spinner aria-hidden="true" />}
        {accept.isPending || accept.isSuccess ? t.invitation.joining : fill(t.invitation.join, { institution })}
      </Button>
    </div>
  );
}
