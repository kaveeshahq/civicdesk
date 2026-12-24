"use client";

import type { ReactNode } from "react";
import { CircleAlert, RotateCw } from "lucide-react";
import { cn } from "cn";

import { Button } from "@/components/ui/button";
import { describeError, errorReference } from "@/lib/api/error-messages";
import { useT } from "@/lib/messages";

/**
 * Shown in place of content that could not be loaded. It says what happened in plain
 * words and offers the one thing that usually helps: trying again.
 */
export function ErrorState({
  error,
  title,
  message,
  onRetry,
  retrying = false,
  action,
  fullPage = false,
  className,
}: {
  error?: unknown;
  title?: string;
  /** Says it in other words than the error itself would. */
  message?: string;
  onRetry?: () => void;
  retrying?: boolean;
  /** Something else to offer, such as a way back. */
  action?: ReactNode;
  fullPage?: boolean;
  className?: string;
}) {
  const t = useT();
  const reference = errorReference(error, t);
  return (
    <div
      role="alert"
      className={cn(
        "flex flex-col items-center justify-center gap-3 p-6 text-center",
        fullPage ? "min-h-svh" : "rounded-xl border border-dashed py-12",
        className,
      )}
    >
      <span className="flex size-11 items-center justify-center rounded-full bg-destructive/10 text-destructive">
        <CircleAlert aria-hidden="true" className="size-5" />
      </span>
      <h2 className="text-lg font-semibold text-balance">{title ?? t.errors.title}</h2>
      <p className="max-w-md text-sm leading-relaxed text-pretty text-muted-foreground">{message ?? describeError(error, t)}</p>
      {reference && <p className="max-w-md text-xs text-muted-foreground">{reference}</p>}
      {(onRetry || action) && (
        <div className="mt-2 flex flex-wrap items-center justify-center gap-2">
          {onRetry && (
            <Button onClick={onRetry} disabled={retrying} variant={action ? "outline" : "default"}>
              <RotateCw aria-hidden="true" className={cn(retrying && "animate-spin")} />
              {t.common.tryAgain}
            </Button>
          )}
          {action}
        </div>
      )}
    </div>
  );
}
