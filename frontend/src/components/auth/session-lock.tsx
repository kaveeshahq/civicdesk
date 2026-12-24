"use client";

import { useId, useState, type FormEvent } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { LockKeyhole } from "lucide-react";
import { AlertDialog as Lock } from "radix-ui";
import { toast } from "sonner";

import { PasswordInput } from "@/components/auth/password-input";
import { Notice } from "@/components/notice";
import { Button } from "@/components/ui/button";
import { Field, FieldLabel } from "@/components/ui/field";
import { Spinner } from "@/components/ui/spinner";
import { describeError } from "@/lib/api/error-messages";
import type { CurrentUser } from "@/lib/api/types";
import { useSignIn, useSignOut } from "@/lib/auth/session";
import { useT } from "@/lib/messages";

/**
 * Shown over the page when the session has ended while the person was still here.
 *
 * They type their password and carry on exactly where they were: a half-written form is
 * still there underneath. Until then the page behind is covered, so that nothing can be
 * read from an unattended screen.
 */
export function SessionLock({ user }: { user: CurrentUser }) {
  const t = useT();
  const queryClient = useQueryClient();
  const signIn = useSignIn();
  const signOut = useSignOut();
  const [password, setPassword] = useState("");
  const passwordId = useId();

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!password || signIn.isPending) {
      return;
    }
    signIn.mutate(
      { email: user.email, password },
      {
        onSuccess: () => {
          setPassword("");
          // Whatever failed while signed out is asked for again.
          void queryClient.invalidateQueries();
          toast.success(t.sessionExpired.welcomeBack);
        },
      },
    );
  }

  return (
    <Lock.Root open>
      <Lock.Portal>
        <Lock.Overlay className="fixed inset-0 z-50 bg-background/95 backdrop-blur-md" />
        <Lock.Content
          onEscapeKeyDown={(event) => event.preventDefault()}
          className="fixed top-1/2 left-1/2 z-50 w-[calc(100%-2rem)] max-w-md -translate-x-1/2 -translate-y-1/2 rounded-2xl border bg-card p-6 shadow-xl outline-none sm:p-8"
        >
          <div className="mb-5 flex flex-col items-center gap-3 text-center">
            <span className="flex size-11 items-center justify-center rounded-full bg-primary/10 text-primary">
              <LockKeyhole aria-hidden="true" className="size-5" />
            </span>
            <Lock.Title className="text-lg font-semibold">{t.sessionExpired.title}</Lock.Title>
            <Lock.Description className="text-sm leading-relaxed text-pretty text-muted-foreground">
              {t.sessionExpired.body}
            </Lock.Description>
          </div>

          <form onSubmit={submit} className="space-y-4" noValidate>
            <div className="rounded-lg border bg-muted/50 px-3 py-2 text-sm">
              <span className="text-muted-foreground">{t.sessionExpired.signedInAs}</span>{" "}
              <span className="font-medium break-all">{user.email}</span>
            </div>
            {/* Lets a password manager see which account the password belongs to. */}
            <input type="text" name="username" autoComplete="username" value={user.email} readOnly hidden />
            <Field>
              <FieldLabel htmlFor={passwordId}>{t.login.password}</FieldLabel>
              <PasswordInput
                id={passwordId}
                name="password"
                autoComplete="current-password"
                autoFocus
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                aria-invalid={signIn.isError || undefined}
              />
            </Field>
            {signIn.isError && <Notice tone="danger">{describeError(signIn.error, t)}</Notice>}
            <Button type="submit" size="lg" className="w-full" disabled={!password || signIn.isPending}>
              {signIn.isPending && <Spinner aria-hidden="true" />}
              {signIn.isPending ? t.sessionExpired.submitting : t.sessionExpired.submit}
            </Button>
          </form>

          <div className="mt-4 text-center">
            <Button variant="link" size="sm" onClick={() => signOut.mutate()} disabled={signOut.isPending}>
              {t.sessionExpired.notYou}
            </Button>
          </div>
        </Lock.Content>
      </Lock.Portal>
    </Lock.Root>
  );
}
