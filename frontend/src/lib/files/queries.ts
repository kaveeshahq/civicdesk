"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { api } from "@/lib/api/client";
import type { StoredFile } from "@/lib/api/types";
import { queryKeys } from "@/lib/query-keys";

/** What the files belong to: a letter or a transfer. Both keep them the same way. */
export interface FileOwner {
  kind: "letters" | "transfers";
  id: string;
}

const base = (institutionId: string, owner: FileOwner) => `/institutions/${institutionId}/${owner.kind}/${owner.id}/files`;

/** Every file of the record, in the order they were attached, withdrawn ones included. */
export function useFiles(institutionId: string, owner: FileOwner) {
  return useQuery({
    queryKey: queryKeys.recordFiles(institutionId, owner.kind, owner.id),
    queryFn: () => api.get<StoredFile[]>(base(institutionId, owner)),
  });
}

/** After a file was added or withdrawn: the record's own count and its history changed too. */
function useFilesChanged(institutionId: string, owner: FileOwner) {
  const queryClient = useQueryClient();
  return () => queryClient.invalidateQueries({ queryKey: queryKeys.records(institutionId, owner.kind) });
}

export function useAttachFile(institutionId: string, owner: FileOwner) {
  const changed = useFilesChanged(institutionId, owner);
  return useMutation({
    mutationFn: (file: File) => {
      const form = new FormData();
      form.append("file", file, file.name);
      return api.post<StoredFile>(base(institutionId, owner), form);
    },
    onSuccess: changed,
  });
}

export function useWithdrawFile(institutionId: string, owner: FileOwner) {
  const changed = useFilesChanged(institutionId, owner);
  return useMutation({
    mutationFn: ({ fileId, reason }: { fileId: string; reason: string }) =>
      api.post<StoredFile>(`${base(institutionId, owner)}/${fileId}/withdraw`, { reason }),
    onSuccess: changed,
    onError: changed,
  });
}

/** The file itself, exactly as it was uploaded. */
export function fetchFile(institutionId: string, owner: FileOwner, fileId: string) {
  return api.download(`${base(institutionId, owner)}/${fileId}/content`);
}
