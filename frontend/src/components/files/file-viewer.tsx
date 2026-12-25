"use client";

import { Download } from "lucide-react";

import { Notice } from "@/components/notice";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Spinner } from "@/components/ui/spinner";
import type { StoredFile } from "@/lib/api/types";
import { fileKind, formatSize } from "@/lib/files/rules";
import { saveBlob } from "@/lib/files/save";
import { useT } from "@/lib/messages";
import { useReturnFocus } from "@/lib/use-return-focus";

/** The file being looked at, and how far fetching it has come. */
export interface Viewing {
  file: StoredFile;
  state: "loading" | "ready" | "failed";
  /** A short-lived address of the fetched file, inside this browser only. */
  url: string | null;
  blob: Blob | null;
  /** Whether this browser can show a PDF inside a page. Phones mostly cannot. */
  showsPdf: boolean;
  message?: string;
}

/**
 * Shows a scanned copy on screen, so nobody has to download a file just to check which
 * letter it is. Whoever opened it keeps and gives back the fetched file (see FilesCard).
 */
export function FileViewer({ viewing, onClose }: { viewing: Viewing | null; onClose: () => void }) {
  const t = useT();
  const text = t.files;
  const focus = useReturnFocus();
  const file = viewing?.file;
  const kind = file ? fileKind(file.contentType) : "other";

  return (
    <Dialog open={viewing !== null} onOpenChange={(next) => !next && onClose()}>
      <DialogContent
        showCloseButton={false}
        className="flex h-[92dvh] w-[calc(100%-1.5rem)] max-w-none flex-col gap-0 overflow-hidden p-0 data-closed:animate-none sm:max-w-4xl"
        {...focus}
      >
        <DialogHeader className="gap-0.5 border-b px-4 py-3 text-left">
          <DialogTitle className="text-base font-semibold break-all">{file?.fileName}</DialogTitle>
          <DialogDescription>
            {file ? `${text.kinds[kind]} · ${formatSize(file.sizeBytes)}` : ""}
          </DialogDescription>
        </DialogHeader>

        <div className="min-h-0 flex-1 bg-muted/50" data-testid="file-view" data-state={viewing?.state}>
          {viewing?.state === "loading" && (
            <p role="status" className="flex h-full items-center justify-center gap-2 text-sm text-muted-foreground">
              <Spinner aria-hidden="true" />
              {text.opening}
            </p>
          )}
          {viewing?.state === "failed" && (
            <div className="p-4">
              <Notice tone="danger" title={text.openFailed}>
                {viewing.message}
              </Notice>
            </div>
          )}
          {viewing?.state === "ready" && viewing.url && file && (
            <>
              {kind === "image" && (
                <div className="flex h-full items-start justify-center overflow-auto p-3">
                  {/* A file fetched into this browser: there is nothing for the image optimiser to fetch. */}
                  {/* eslint-disable-next-line @next/next/no-img-element */}
                  <img src={viewing.url} alt={file.fileName} className="h-auto max-w-full rounded-sm shadow-sm" />
                </div>
              )}
              {kind === "pdf" &&
                (viewing.showsPdf ? (
                  <iframe src={viewing.url} title={file.fileName} className="size-full border-0" />
                ) : (
                  <div className="p-4">
                    <Notice>{text.noPdfHere}</Notice>
                  </div>
                ))}
              {kind === "other" && (
                <div className="p-4">
                  <Notice>{text.noPdfHere}</Notice>
                </div>
              )}
            </>
          )}
        </div>

        <DialogFooter className="mx-0 mb-0 flex-row justify-end rounded-none px-4 py-3">
          <Button
            variant="outline"
            disabled={!viewing?.blob || !file}
            onClick={() => viewing?.blob && file && saveBlob(viewing.blob, file.fileName)}
          >
            <Download aria-hidden="true" />
            {text.download}
          </Button>
          <Button onClick={onClose}>{t.common.close}</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
