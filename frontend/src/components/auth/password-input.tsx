"use client";

import { useId, useState, type ComponentProps, type KeyboardEvent } from "react";
import { Eye, EyeOff } from "lucide-react";
import { cn } from "cn";

import { Input } from "@/components/ui/input";
import { useT } from "@/lib/messages";

/**
 * A password box that helps with the two classic slips: it can show what was typed, and it
 * says when Caps Lock is on.
 */
export function PasswordInput({ className, onKeyUp, onBlur, ...props }: Omit<ComponentProps<"input">, "type">) {
  const t = useT();
  const [visible, setVisible] = useState(false);
  const [capsLock, setCapsLock] = useState(false);
  const capsLockId = useId();
  const describedBy = [props["aria-describedby"], capsLock ? capsLockId : null].filter(Boolean).join(" ") || undefined;

  function noteCapsLock(event: KeyboardEvent<HTMLInputElement>) {
    setCapsLock(event.getModifierState?.("CapsLock") ?? false);
    onKeyUp?.(event);
  }

  return (
    <div className="space-y-1.5">
      <div className="relative">
        <Input
          {...props}
          type={visible ? "text" : "password"}
          className={cn("pr-11", className)}
          aria-describedby={describedBy}
          onKeyUp={noteCapsLock}
          onBlur={(event) => {
            setCapsLock(false);
            onBlur?.(event);
          }}
        />
        <button
          type="button"
          onClick={() => setVisible((shown) => !shown)}
          aria-label={visible ? t.login.hidePassword : t.login.showPassword}
          aria-pressed={visible}
          className="absolute inset-y-0 right-0 flex w-10 items-center justify-center rounded-r-lg text-muted-foreground outline-none hover:text-foreground focus-visible:ring-3 focus-visible:ring-ring/50"
        >
          {visible ? <EyeOff aria-hidden="true" className="size-4" /> : <Eye aria-hidden="true" className="size-4" />}
        </button>
      </div>
      {capsLock && (
        <p id={capsLockId} role="status" className="text-xs font-medium text-amber-700 dark:text-amber-300">
          {t.login.capsLock}
        </p>
      )}
    </div>
  );
}
