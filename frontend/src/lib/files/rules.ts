import type { StoredFile } from "@/lib/api/types";

/**
 * What the backend accepts as a scanned copy: PDF, JPEG or PNG, from one byte up to 10 MB.
 * Checking here first tells the person at once, instead of after a long upload. The backend
 * still decides: it looks at how the file really begins, not at its name.
 */
export const FILE_MAX_BYTES = 10 * 1024 * 1024;
export const FILE_TYPES = ["application/pdf", "image/jpeg", "image/png"] as const;
/** For the file chooser, so that only files that can be attached are offered. */
export const FILE_ACCEPT = ".pdf,.jpg,.jpeg,.png,application/pdf,image/jpeg,image/png";
/** The most files a letter or a transfer holds at a time, not counting withdrawn ones. */
export const FILES_PER_RECORD = 20;

const BY_ENDING: Record<string, (typeof FILE_TYPES)[number]> = {
  pdf: "application/pdf",
  jpg: "image/jpeg",
  jpeg: "image/jpeg",
  png: "image/png",
};

export type FileProblem = "empty" | "too-large" | "type";

/** Why a chosen file cannot be attached, or null when nothing stands in the way. */
export function checkFile(file: { name: string; type: string; size: number }): FileProblem | null {
  if (file.size <= 0) {
    return "empty";
  }
  // Some systems hand over a file without saying what it is: then its ending has to do.
  const ending = file.name.includes(".") ? file.name.split(".").pop()!.toLowerCase() : "";
  const kind = file.type ? file.type.toLowerCase() : (BY_ENDING[ending] ?? "");
  if (!(FILE_TYPES as readonly string[]).includes(kind)) {
    return "type";
  }
  return file.size > FILE_MAX_BYTES ? "too-large" : null;
}

/** A size the way people say it: "242 KB", "1.4 MB". */
export function formatSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) {
    return "";
  }
  if (bytes < 1024) {
    return `${bytes} B`;
  }
  if (bytes < 1024 * 1024) {
    return `${Math.max(1, Math.round(bytes / 1024))} KB`;
  }
  const megabytes = bytes / (1024 * 1024);
  return `${megabytes >= 10 ? Math.round(megabytes) : Math.round(megabytes * 10) / 10} MB`;
}

export type FileKind = "pdf" | "image" | "other";

export function fileKind(contentType: string): FileKind {
  if (contentType === "application/pdf") {
    return "pdf";
  }
  return contentType.startsWith("image/") ? "image" : "other";
}

/**
 * How many more files fit, counting only those not withdrawn.
 *
 * @param max the most the record holds at a time; a quotation holds fewer than a letter
 */
export function roomLeft(files: readonly Pick<StoredFile, "withdrawn">[], max: number = FILES_PER_RECORD): number {
  return Math.max(0, max - files.filter((file) => !file.withdrawn).length);
}
