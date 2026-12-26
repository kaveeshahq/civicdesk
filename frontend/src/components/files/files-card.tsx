"use client";

import { useRef, useState, type DragEvent } from "react";
import { Ban, Download, Eye, FileImage, FileText, Upload } from "lucide-react";
import { toast } from "sonner";
import { cn } from "cn";

import { ConfirmDialog } from "@/components/confirm-dialog";
import { DetailCard } from "@/components/detail";
import { FileViewer, type Viewing } from "@/components/files/file-viewer";
import { RowActions } from "@/components/lists/row-actions";
import { Notice } from "@/components/notice";
import { StatusBadge } from "@/components/status-badge";
import { ErrorState } from "@/components/states/error-state";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { Spinner } from "@/components/ui/spinner";
import { describeError } from "@/lib/api/error-messages";
import type { StoredFile } from "@/lib/api/types";
import { fetchFile, useAttachFile, useFiles, useWithdrawFile, type FileOwner } from "@/lib/files/queries";
import { checkFile, FILE_ACCEPT, fileKind, FILES_PER_RECORD, formatSize, roomLeft } from "@/lib/files/rules";
import { saveBlob } from "@/lib/files/save";
import { formatDateTime } from "@/lib/format";
import { useWorkspace } from "@/lib/institutions/workspace";
import { useT } from "@/lib/messages";
import { fill } from "@/lib/messages/fill";
import { useCloseOnLeave } from "@/lib/use-close-on-leave";
import { usePanel } from "@/lib/use-panel";

interface Attempt {
  key: number;
  name: string;
  state: "waiting" | "uploading" | "failed";
  message?: string;
}

/**
 * The scanned copies of a letter, or the papers that travelled with a transfer: adding
 * them, opening them on screen, downloading them, and withdrawing one attached by mistake.
 * Nothing is ever deleted; a withdrawn file stays in the list, marked.
 */
export function FilesCard({
  owner,
  title,
  empty,
  canManage,
  locked = null,
  max = FILES_PER_RECORD,
}: {
  owner: FileOwner;
  title: string;
  /** What to say when there are no files yet. */
  empty: string;
  canManage: boolean;
  /** Why nothing can be added or withdrawn any more, if that is so. */
  locked?: string | null;
  /** The most files it holds at a time, not counting withdrawn ones. */
  max?: number;
}) {
  const t = useT();
  const text = t.files;
  const { institutionId } = useWorkspace();
  const files = useFiles(institutionId, owner);
  const attach = useAttachFile(institutionId, owner);
  const withdraw = useWithdrawFile(institutionId, owner);

  const input = useRef<HTMLInputElement>(null);
  const nextKey = useRef(0);
  const [attempts, setAttempts] = useState<Attempt[]>([]);
  const [busy, setBusy] = useState(false);
  const [over, setOver] = useState(false);
  const withdrawing = usePanel<StoredFile>();

  // --- opening a file on screen
  const [viewing, setViewing] = useState<Viewing | null>(null);
  const latestView = useRef(0);
  function closeViewer() {
    latestView.current += 1;
    setViewing((current) => {
      if (current?.url) {
        URL.revokeObjectURL(current.url);
      }
      return null;
    });
  }
  useCloseOnLeave(closeViewer);

  async function open(file: StoredFile) {
    const mine = ++latestView.current;
    // Asked here, in the browser, at the moment it matters: phones mostly cannot show a PDF in a page.
    const showsPdf = typeof navigator !== "undefined" && navigator.pdfViewerEnabled !== false;
    setViewing({ file, state: "loading", url: null, blob: null, showsPdf });
    try {
      const { blob } = await fetchFile(institutionId, owner, file.id);
      if (latestView.current !== mine) {
        return;
      }
      setViewing({ file, state: "ready", url: URL.createObjectURL(blob), blob, showsPdf });
    } catch (error) {
      if (latestView.current === mine) {
        setViewing({ file, state: "failed", url: null, blob: null, showsPdf, message: describeError(error, t) });
      }
    }
  }

  async function download(file: StoredFile) {
    try {
      const { blob, fileName } = await fetchFile(institutionId, owner, file.id);
      saveBlob(blob, fileName ?? file.fileName);
    } catch (error) {
      toast.error(describeError(error, t));
    }
  }

  // --- adding files
  const listed = files.data ?? [];
  const room = roomLeft(listed, max);
  const mayAdd = canManage && !locked;

  async function add(chosen: File[]) {
    if (chosen.length === 0 || busy) {
      return;
    }
    const fresh: Attempt[] = [];
    const queue: { key: number; file: File }[] = [];
    let left = room;
    for (const file of chosen) {
      const key = nextKey.current++;
      const problem = checkFile(file);
      if (problem) {
        fresh.push({
          key,
          name: file.name,
          state: "failed",
          message: fill(text.problems[problem], { name: file.name, size: formatSize(file.size) }),
        });
      } else if (left <= 0) {
        fresh.push({
          key,
          name: file.name,
          state: "failed",
          message: fill(text.noRoom, { name: file.name, max }),
        });
      } else {
        left -= 1;
        fresh.push({ key, name: file.name, state: "waiting" });
        queue.push({ key, file });
      }
    }
    // What failed last time has been read by now; a new try starts with a clean slate.
    setAttempts(fresh);
    if (queue.length === 0) {
      return;
    }
    setBusy(true);
    // One after the other: the order they were chosen in is the order they are listed in.
    for (const { key, file } of queue) {
      setAttempts((all) => all.map((item) => (item.key === key ? { ...item, state: "uploading" } : item)));
      try {
        const saved = await attach.mutateAsync(file);
        setAttempts((all) => all.filter((item) => item.key !== key));
        toast.success(fill(text.attached, { name: saved.fileName }));
      } catch (error) {
        setAttempts((all) =>
          all.map((item) =>
            item.key === key ? { ...item, state: "failed", message: `${file.name}: ${describeError(error, t)}` } : item,
          ),
        );
      }
    }
    setBusy(false);
  }

  function dropped(event: DragEvent<HTMLDivElement>) {
    event.preventDefault();
    setOver(false);
    void add([...event.dataTransfer.files]);
  }

  const failed = attempts.filter((item) => item.state === "failed");
  const going = attempts.filter((item) => item.state !== "failed");
  const active = listed.filter((file) => !file.withdrawn).length;

  return (
    <DetailCard title={title} count={active} flush testId="files">
      {files.isPending ? (
        <div role="status" aria-label={t.app.loading} className="space-y-3 p-4 sm:p-5">
          <Skeleton className="h-4 w-1/2" />
          <Skeleton className="h-4 w-2/5" />
        </div>
      ) : files.isError && !files.data ? (
        <ErrorState
          className="border-0 py-6"
          title={text.loadFailed}
          error={files.error}
          onRetry={() => void files.refetch()}
          retrying={files.isFetching}
        />
      ) : (
        <>
          {listed.length === 0 ? (
            <p className="px-4 py-4 text-sm leading-relaxed text-muted-foreground sm:px-5">{empty}</p>
          ) : (
            <ul className="divide-y">
              {listed.map((file) => (
                <li key={file.id}>
                  <FileRow
                    file={file}
                    onOpen={() => void open(file)}
                    onDownload={() => void download(file)}
                    onWithdraw={
                      mayAdd
                        ? () => {
                            withdraw.reset();
                            withdrawing.show(file);
                          }
                        : null
                    }
                  />
                </li>
              ))}
            </ul>
          )}

          {(going.length > 0 || failed.length > 0) && (
            <div className="space-y-2 border-t px-4 py-3 sm:px-5">
              {going.length > 0 && (
                <ul className="space-y-1.5" aria-live="polite">
                  {going.map((item) => (
                    <li key={item.key} className="flex items-center gap-2 text-sm text-muted-foreground">
                      {item.state === "uploading" ? <Spinner aria-hidden="true" /> : <span className="size-4" />}
                      <span className="min-w-0 break-words">
                        {fill(item.state === "uploading" ? text.uploading : text.waiting, { name: item.name })}
                      </span>
                    </li>
                  ))}
                </ul>
              )}
              {failed.length > 0 && (
                <Notice tone="danger" title={text.notAttached}>
                  <ul className="space-y-1">
                    {failed.map((item) => (
                      <li key={item.key} className="break-words">
                        {item.message}
                      </li>
                    ))}
                  </ul>
                  <Button
                    variant="outline"
                    size="sm"
                    className="mt-2 h-8 bg-card"
                    onClick={() => setAttempts((all) => all.filter((item) => item.state !== "failed"))}
                  >
                    {text.dismiss}
                  </Button>
                </Notice>
              )}
            </div>
          )}

          {canManage && locked && (
            <p className="border-t px-4 py-3 text-sm leading-relaxed text-muted-foreground sm:px-5">{locked}</p>
          )}

          {mayAdd &&
            (room === 0 ? (
              <p className="border-t px-4 py-3 text-sm leading-relaxed text-muted-foreground sm:px-5">
                {fill(text.full, { max })}
              </p>
            ) : (
              <div className="border-t bg-muted/30 p-4 sm:p-5">
                <div
                  onDragOver={(event) => {
                    event.preventDefault();
                    setOver(true);
                  }}
                  onDragLeave={() => setOver(false)}
                  onDrop={dropped}
                  data-testid="file-drop"
                  className={cn(
                    "flex flex-col items-center gap-2 rounded-lg border border-dashed bg-card px-4 py-5 text-center transition-colors",
                    over && "border-primary bg-primary/5",
                  )}
                >
                  <Upload aria-hidden="true" className="size-5 text-muted-foreground" />
                  <p className="flex flex-wrap items-center justify-center gap-x-2 gap-y-2 text-sm">
                    <span>{over ? text.dropNow : text.drop}</span>
                    <Button type="button" variant="outline" size="sm" className="h-8" disabled={busy} onClick={() => input.current?.click()}>
                      {busy && <Spinner aria-hidden="true" />}
                      {text.choose}
                    </Button>
                  </p>
                  <p className="text-xs leading-relaxed text-muted-foreground">{text.accepted}</p>
                  <input
                    ref={input}
                    type="file"
                    multiple
                    accept={FILE_ACCEPT}
                    hidden
                    aria-label={text.choose}
                    data-testid="file-input"
                    onChange={(event) => {
                      const chosen = [...(event.target.files ?? [])];
                      // Emptied at once, so choosing the same file again is noticed.
                      event.target.value = "";
                      void add(chosen);
                    }}
                  />
                </div>
              </div>
            ))}
        </>
      )}

      <FileViewer viewing={viewing} onClose={closeViewer} />

      <ConfirmDialog
        key={withdrawing.seq}
        open={withdrawing.open}
        onClose={withdrawing.hide}
        title={fill(text.withdrawTitle, { name: withdrawing.target?.fileName ?? "" })}
        confirmLabel={text.withdrawConfirm}
        busyLabel={text.withdrawing}
        destructive
        pending={withdraw.isPending}
        error={withdraw.error ? describeError(withdraw.error, t) : null}
        reason={{ label: text.withdrawReason, hint: text.withdrawReasonHint, max: 500 }}
        onConfirm={(reason) => {
          const target = withdrawing.target;
          if (!target) {
            return;
          }
          withdraw.mutate(
            { fileId: target.id, reason },
            {
              onSuccess: () => {
                withdrawing.hide();
                toast.success(fill(text.withdrawn, { name: target.fileName }));
              },
            },
          );
        }}
      >
        {text.withdrawBody}
      </ConfirmDialog>
    </DetailCard>
  );
}

function FileRow({
  file,
  onOpen,
  onDownload,
  onWithdraw,
}: {
  file: StoredFile;
  onOpen: () => void;
  onDownload: () => void;
  /** Null when this person may not withdraw files, or nothing can be withdrawn any more. */
  onWithdraw: (() => void) | null;
}) {
  const t = useT();
  const text = t.files;
  const kind = fileKind(file.contentType);
  const Icon = kind === "image" ? FileImage : FileText;
  const facts = [
    text.kinds[kind],
    formatSize(file.sizeBytes),
    file.uploadedBy ? fill(text.addedBy, { name: file.uploadedBy.displayName }) : null,
    formatDateTime(file.uploadedAt),
  ].filter(Boolean);

  return (
    <div className="flex items-start gap-3 px-4 py-3 sm:px-5" data-testid="file-row" data-withdrawn={file.withdrawn}>
      <span
        aria-hidden="true"
        className={cn(
          "mt-0.5 flex size-9 shrink-0 items-center justify-center rounded-lg",
          file.withdrawn ? "bg-muted text-muted-foreground" : "bg-primary/10 text-primary",
        )}
      >
        <Icon className="size-[1.15rem]" />
      </span>
      <div className="min-w-0 flex-1 space-y-1">
        <p className="flex flex-wrap items-center gap-x-2 gap-y-1">
          {file.withdrawn ? (
            <span className="text-sm font-medium break-all text-muted-foreground line-through">{file.fileName}</span>
          ) : (
            <button
              type="button"
              onClick={onOpen}
              aria-label={fill(text.openNamed, { name: file.fileName })}
              className="rounded-sm text-left text-sm font-medium break-all text-primary underline-offset-4 outline-none hover:underline focus-visible:ring-3 focus-visible:ring-ring/50"
            >
              {file.fileName}
            </button>
          )}
          {file.withdrawn && <StatusBadge>{text.withdrawnMark}</StatusBadge>}
        </p>
        <p className="text-xs leading-relaxed text-muted-foreground">{facts.join(" · ")}</p>
        {file.withdrawn && (
          <>
            <p className="text-xs leading-relaxed text-muted-foreground">
              {file.withdrawnBy
                ? fill(text.withdrawnBy, {
                    name: file.withdrawnBy.displayName,
                    when: file.withdrawnAt ? formatDateTime(file.withdrawnAt) : "",
                  })
                : fill(text.withdrawnOn, { when: file.withdrawnAt ? formatDateTime(file.withdrawnAt) : "" })}
            </p>
            {file.withdrawnReason && (
              <p className="border-l-2 border-border pl-3 text-sm leading-relaxed break-words whitespace-pre-wrap text-muted-foreground">
                {file.withdrawnReason}
              </p>
            )}
          </>
        )}
      </div>
      {!file.withdrawn && (
        <RowActions
          name={file.fileName}
          actions={[
            { key: "open", label: text.open, icon: Eye, onSelect: onOpen },
            { key: "download", label: text.download, icon: Download, onSelect: onDownload },
            ...(onWithdraw
              ? [{ key: "withdraw", label: text.withdraw, icon: Ban, destructive: true, onSelect: onWithdraw }]
              : []),
          ]}
        />
      )}
    </div>
  );
}
