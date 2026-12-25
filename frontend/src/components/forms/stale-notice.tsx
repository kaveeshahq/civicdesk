"use client";

import { useState } from "react";

import { Notice } from "@/components/notice";
import { Button } from "@/components/ui/button";
import { Spinner } from "@/components/ui/spinner";
import { useT } from "@/lib/messages";

/**
 * Shown when a save was refused because someone else saved first. Nothing is overwritten:
 * the person loads the other change, sees it, and then makes their own on top of it.
 */
export function StaleNotice({ onLoadLatest }: { onLoadLatest: () => Promise<void> }) {
  const t = useT();
  const [loading, setLoading] = useState(false);
  return (
    <Notice tone="warning" title={t.common.staleTitle}>
      <p>{t.common.staleBody}</p>
      <Button
        type="button"
        variant="outline"
        size="sm"
        className="mt-2 h-8"
        disabled={loading}
        onClick={() => {
          setLoading(true);
          void onLoadLatest().finally(() => setLoading(false));
        }}
      >
        {loading && <Spinner aria-hidden="true" />}
        {t.common.showLatest}
      </Button>
    </Notice>
  );
}
