"use client";

import { useEffect } from "react";

import { ErrorState } from "@/components/states/error-state";

/** The last line of defence: a fault in a screen itself shows this instead of a blank page. */
export default function AppError({ error, retry }: { error: unknown; retry: () => void }) {
  useEffect(() => {
    console.error(error);
  }, [error]);
  return (
    <main>
      <ErrorState fullPage onRetry={retry} />
    </main>
  );
}
