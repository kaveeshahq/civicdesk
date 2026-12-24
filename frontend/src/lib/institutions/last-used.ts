import type { MyInstitution } from "@/lib/api/types";

const STORAGE_KEY = "civicdesk.last-institution";

/** Remembers which institution was opened last, so next time the app can go straight there. */
export function rememberInstitution(institutionId: string): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, institutionId);
  } catch {
    // Storage can be switched off. Then nothing is remembered, and that is fine.
  }
}

export function lastInstitution(): string | null {
  try {
    return window.localStorage.getItem(STORAGE_KEY);
  } catch {
    return null;
  }
}

/**
 * Which institution to open after signing in, if the choice is obvious: the only one that
 * can be opened, or the one used last time. Otherwise null, and the person chooses.
 */
export function institutionToOpen(institutions: readonly MyInstitution[], lastUsedId: string | null): string | null {
  const open = institutions.filter((institution) => institution.status === "ACTIVE");
  if (open.length === 1 && institutions.length === 1) {
    return open[0].id;
  }
  if (lastUsedId && open.some((institution) => institution.id === lastUsedId)) {
    return lastUsedId;
  }
  return null;
}
