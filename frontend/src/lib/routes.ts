/** Every address inside the app, in one place, so a link can never be mistyped. */
export const routes = {
  root: "/",
  login: "/login",
  invitation: "/invitation",
  institutions: "/institutions",
  platform: "/platform",
  platformSection: (section: string) => `/platform/${section}`,
  platformInstitutions: "/platform/institutions",
  platformInstitution: (institutionId: string) => `/platform/institutions/${institutionId}`,
  workspace: (institutionId: string) => `/i/${institutionId}`,
  workspaceSection: (institutionId: string, section: string) => `/i/${institutionId}/${section}`,
  notifications: (institutionId: string) => `/i/${institutionId}/notifications`,
  members: (institutionId: string) => `/i/${institutionId}/members`,
  departments: (institutionId: string) => `/i/${institutionId}/departments`,
  locations: (institutionId: string) => `/i/${institutionId}/locations`,
  cases: (institutionId: string) => `/i/${institutionId}/cases`,
  /** The list of cases, already narrowed: `{ view: "unassigned" }` and the like. */
  casesWith: (institutionId: string, params: Record<string, string>) =>
    `/i/${institutionId}/cases?${new URLSearchParams(params).toString()}`,
  case: (institutionId: string, caseId: string) => `/i/${institutionId}/cases/${caseId}`,
  letters: (institutionId: string) => `/i/${institutionId}/letters`,
  letter: (institutionId: string, letterId: string) => `/i/${institutionId}/letters/${letterId}`,
  transfers: (institutionId: string) => `/i/${institutionId}/transfers`,
  /** The list of transfers, already narrowed: `{ view: "onTheWay" }` and the like. */
  transfersWith: (institutionId: string, params: Record<string, string>) =>
    `/i/${institutionId}/transfers?${new URLSearchParams(params).toString()}`,
  transfer: (institutionId: string, transferId: string) => `/i/${institutionId}/transfers/${transferId}`,
  assets: (institutionId: string) => `/i/${institutionId}/assets`,
  /** The register, already narrowed: `{ view: "underRepair" }` and the like. */
  assetsWith: (institutionId: string, params: Record<string, string>) =>
    `/i/${institutionId}/assets?${new URLSearchParams(params).toString()}`,
  asset: (institutionId: string, assetId: string) => `/i/${institutionId}/assets/${assetId}`,
  /** The equipment the person holds themselves, and what their department has. */
  myEquipment: (institutionId: string) => `/i/${institutionId}/assets/mine`,
  /** For IT staff the list of incidents; for everyone else what is disrupted right now. */
  incidents: (institutionId: string) => `/i/${institutionId}/incidents`,
  incidentsWith: (institutionId: string, params: Record<string, string>) =>
    `/i/${institutionId}/incidents?${new URLSearchParams(params).toString()}`,
  incident: (institutionId: string, incidentId: string) => `/i/${institutionId}/incidents/${incidentId}`,
  problems: (institutionId: string) => `/i/${institutionId}/problems`,
  problemsWith: (institutionId: string, params: Record<string, string>) =>
    `/i/${institutionId}/problems?${new URLSearchParams(params).toString()}`,
  problem: (institutionId: string, problemId: string) => `/i/${institutionId}/problems/${problemId}`,
  /** Where trouble repeats: what might deserve a problem. */
  problemRepeats: (institutionId: string) => `/i/${institutionId}/problems/repeats`,
  /** Every corrective action still to be done, across all problems. */
  problemActions: (institutionId: string) => `/i/${institutionId}/problems/actions`,
  procurement: (institutionId: string) => `/i/${institutionId}/procurement`,
  /** The list of requests, already narrowed: `{ view: "toOrder" }` and the like. */
  procurementWith: (institutionId: string, params: Record<string, string>) =>
    `/i/${institutionId}/procurement?${new URLSearchParams(params).toString()}`,
  procurementRequest: (institutionId: string, requestId: string) => `/i/${institutionId}/procurement/${requestId}`,
};

/**
 * The page to go to after signing in, taken from the address bar.
 *
 * Only a path inside this app is accepted. Anything that could lead to another site
 * (`https://…`, `//host`, `/\host`) is ignored, so a crafted link cannot use the sign-in
 * page to send someone elsewhere.
 */
export function safeNextPath(next: string | null | undefined): string | null {
  if (!next || !next.startsWith("/") || next.startsWith("//") || next.includes("\\")) {
    return null;
  }
  if (/[\u0000-\u001f]/.test(next)) {
    return null;
  }
  if (next === routes.login || next.startsWith(`${routes.login}?`)) {
    return null;
  }
  return next;
}

/** The sign-in address that brings the person back to where they were. */
export function loginPath(options: { next?: string | null; reason?: "expired" | "signed-out" } = {}): string {
  const params = new URLSearchParams();
  const next = safeNextPath(options.next);
  if (next && next !== routes.root) {
    params.set("next", next);
  }
  if (options.reason) {
    params.set("reason", options.reason);
  }
  const search = params.toString();
  return search ? `${routes.login}?${search}` : routes.login;
}

/** Whether a menu entry is the page being looked at, or leads to it. */
export function isCurrentPath(pathname: string, href: string, exact = false): boolean {
  if (pathname === href) {
    return true;
  }
  return !exact && pathname.startsWith(`${href}/`);
}
