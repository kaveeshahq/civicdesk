"use client";

import { useEffect, useId, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { zodResolver } from "@hookform/resolvers/zod";
import { useForm } from "react-hook-form";

import { PasswordInput } from "@/components/auth/password-input";
import { Notice } from "@/components/notice";
import { Button } from "@/components/ui/button";
import { Field, FieldError, FieldGroup, FieldLabel } from "@/components/ui/field";
import { Input } from "@/components/ui/input";
import { Spinner } from "@/components/ui/spinner";
import { isApiError } from "@/lib/api/client";
import { applyServerErrors, describeError } from "@/lib/api/error-messages";
import { useCurrentUser, useSignIn } from "@/lib/auth/session";
import { signInSchema, type SignInValues } from "@/lib/auth/sign-in-schema";
import { invitationStore } from "@/lib/invitation-token";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { routes, safeNextPath } from "@/lib/routes";

export function LoginScreen() {
  const t = useT();
  const router = useRouter();
  const searchParams = useSearchParams();
  const next = safeNextPath(searchParams.get("next"));
  const reason = searchParams.get("reason");
  const { data: user } = useCurrentUser();
  const signIn = useSignIn();
  const [formError, setFormError] = useState<string | null>(null);
  const id = useId();

  // Coming from an invitation: say so, and fill in the address it was sent to.
  const [invitedEmail] = useState(() =>
    next === routes.invitation && typeof window !== "undefined" ? (invitationStore.read()?.email ?? null) : null,
  );

  const form = useForm<SignInValues>({
    resolver: zodResolver(signInSchema(t)),
    defaultValues: { email: invitedEmail ?? "", password: "" },
  });
  const { errors } = form.formState;

  // Signed in, just now or already: go on to where the person was heading.
  useEffect(() => {
    if (user) {
      router.replace(next ?? routes.root);
    }
  }, [user, next, router]);

  function submit(values: SignInValues) {
    setFormError(null);
    signIn.mutate(values, {
      onSuccess: () => form.reset({ email: "", password: "" }),
      onError: (error) => {
        if (isApiError(error, "validation.failed")) {
          setFormError(applyServerErrors(error, form.setError, ["email", "password"], t));
          return;
        }
        setFormError(describeError(error, t));
        // The email stays. The password is selected, ready to be typed again.
        form.setFocus("password", { shouldSelect: true });
      },
    });
  }

  const busy = signIn.isPending || Boolean(user);

  return (
    <div className="space-y-6">
      <div className="space-y-2">
        <h1 className="text-2xl font-semibold tracking-tight">{t.login.title}</h1>
        <p className="text-sm leading-relaxed text-muted-foreground">{t.login.subtitle}</p>
      </div>

      {!formError && reason === "signed-out" && <Notice tone="success">{t.login.signedOut}</Notice>}
      {!formError && reason === "expired" && <Notice>{t.login.sessionEnded}</Notice>}
      {!formError && !reason && invitedEmail && (
        <Notice>{fill(t.login.invitationHint, { email: invitedEmail })}</Notice>
      )}
      {!formError && !reason && !invitedEmail && next && <Notice>{t.login.needsSignIn}</Notice>}
      {formError && <Notice tone="danger">{formError}</Notice>}

      <form onSubmit={form.handleSubmit(submit)} noValidate>
        <FieldGroup>
          <Field data-invalid={errors.email ? true : undefined}>
            <FieldLabel htmlFor={`${id}-email`}>{t.login.email}</FieldLabel>
            <Input
              id={`${id}-email`}
              type="email"
              inputMode="email"
              autoComplete="username"
              autoCapitalize="none"
              spellCheck={false}
              autoFocus={!invitedEmail}
              placeholder={t.login.emailPlaceholder}
              aria-invalid={errors.email ? true : undefined}
              aria-describedby={errors.email ? `${id}-email-error` : undefined}
              {...form.register("email")}
            />
            <FieldError id={`${id}-email-error`} errors={[errors.email]} />
          </Field>

          <Field data-invalid={errors.password ? true : undefined}>
            <FieldLabel htmlFor={`${id}-password`}>{t.login.password}</FieldLabel>
            <PasswordInput
              id={`${id}-password`}
              autoComplete="current-password"
              autoFocus={Boolean(invitedEmail)}
              aria-invalid={errors.password ? true : undefined}
              aria-describedby={errors.password ? `${id}-password-error` : undefined}
              {...form.register("password")}
            />
            <FieldError id={`${id}-password-error`} errors={[errors.password]} />
          </Field>

          <Button type="submit" size="lg" className="w-full" disabled={busy}>
            {busy && <Spinner aria-hidden="true" />}
            {busy ? t.login.submitting : t.login.submit}
          </Button>
        </FieldGroup>
      </form>

      <div className="space-y-2 border-t pt-5 text-sm leading-relaxed text-muted-foreground">
        <p>{t.login.forgot}</p>
        <p>{t.login.haveInvitation}</p>
      </div>
    </div>
  );
}
