/**
 * Reads the token out of an invitation link.
 *
 * The link carries it after the `#`: `/invitation#token=…`. That part of an address is never
 * sent to a server, so the token does not end up in server logs or in the address another
 * site sees. A token after `?` is accepted too, for links written by hand.
 */
export function readInvitationToken(hash: string, search: string): string | null {
  const fromHash = new URLSearchParams(hash.replace(/^#/, "")).get("token");
  const token = (fromHash ?? new URLSearchParams(search).get("token") ?? "").trim();
  return token.length > 0 && token.length <= 200 ? token : null;
}

/** The link to give to an invited person. */
export function invitationLink(origin: string, token: string): string {
  return `${origin}/invitation#token=${encodeURIComponent(token)}`;
}

const STORAGE_KEY = "civicdesk.invitation";

export interface KeptInvitation {
  token: string;
  /** The address the invitation was sent to, to fill in on the sign-in page. */
  email: string | null;
}

/**
 * Keeps the token for this browser tab only, so it survives the trip to the sign-in page
 * and back. It is gone when the tab is closed, and is cleared once the invitation is used.
 */
export const invitationStore = {
  save(invitation: KeptInvitation): void {
    try {
      window.sessionStorage.setItem(STORAGE_KEY, JSON.stringify(invitation));
    } catch {
      // Without storage the person opens the link again after signing in.
    }
  },
  read(): KeptInvitation | null {
    try {
      const kept: unknown = JSON.parse(window.sessionStorage.getItem(STORAGE_KEY) ?? "null");
      if (kept !== null && typeof kept === "object" && typeof (kept as KeptInvitation).token === "string") {
        const { token, email } = kept as KeptInvitation;
        return { token, email: typeof email === "string" ? email : null };
      }
      return null;
    } catch {
      return null;
    }
  },
  clear(): void {
    try {
      window.sessionStorage.removeItem(STORAGE_KEY);
    } catch {
      // Nothing to clear.
    }
  },
};
