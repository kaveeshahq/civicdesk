import { z } from "zod";

import type { Messages } from "@/lib/messages/en";

const EMAIL_SHAPE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

/**
 * What must be right before the sign-in form is sent. It only catches slips of the hand:
 * whether the email and password are actually correct is for the backend to say.
 */
export function signInSchema(t: Messages) {
  return z.object({
    email: z
      .string()
      .trim()
      .min(1, t.login.emailRequired)
      .max(254, t.login.emailInvalid)
      .regex(EMAIL_SHAPE, t.login.emailInvalid),
    password: z.string().min(1, t.login.passwordRequired).max(200, t.login.passwordRequired),
  });
}

export type SignInValues = z.infer<ReturnType<typeof signInSchema>>;

export const PASSWORD_MIN = 12;
export const PASSWORD_MAX = 200;

/** A new password, typed twice. The limits are the backend's own. */
export function newPasswordSchema(t: Messages) {
  return z
    .object({
      password: z.string().max(PASSWORD_MAX, t.invitation.passwordTooLong),
      confirm: z.string().min(1, t.invitation.confirmRequired),
    })
    .superRefine((values, context) => {
      const length = Array.from(values.password).length;
      if (length < PASSWORD_MIN) {
        context.addIssue({
          code: "custom",
          path: ["password"],
          message: t.invitation.passwordTooShort.replace("{count}", String(length)),
        });
      }
      if (values.confirm.length > 0 && values.confirm !== values.password) {
        context.addIssue({ code: "custom", path: ["confirm"], message: t.invitation.passwordMismatch });
      }
    });
}

export type NewPasswordValues = z.infer<ReturnType<typeof newPasswordSchema>>;
