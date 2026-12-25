/**
 * The names under which fetched data is kept. Everything of one institution starts with
 * `["institution", id]`, so leaving or refreshing an institution touches nothing else.
 */
export const queryKeys = {
  me: ["me"] as const,
  myInstitutions: ["me", "institutions"] as const,
  institution: (institutionId: string) => ["institution", institutionId] as const,
  membership: (institutionId: string) => ["institution", institutionId, "membership"] as const,
  notifications: (institutionId: string) => ["institution", institutionId, "notifications"] as const,
  unreadCount: (institutionId: string) => ["institution", institutionId, "notifications", "unread-count"] as const,
  notificationList: (institutionId: string, filter: "all" | "unread", size: number) =>
    ["institution", institutionId, "notifications", "list", filter, size] as const,
  invitation: (token: string) => ["invitation", token] as const,

  members: (institutionId: string) => ["institution", institutionId, "members"] as const,
  memberList: (institutionId: string, filters: object) =>
    ["institution", institutionId, "members", "list", filters] as const,
  units: (institutionId: string, kind: "departments" | "locations") => ["institution", institutionId, kind] as const,
  unitList: (institutionId: string, kind: "departments" | "locations", filters: object) =>
    ["institution", institutionId, kind, "list", filters] as const,
  unitChoices: (institutionId: string, kind: "departments" | "locations") =>
    ["institution", institutionId, kind, "choices"] as const,

  cases: (institutionId: string) => ["institution", institutionId, "cases"] as const,
  caseList: (institutionId: string, filters: object) => ["institution", institutionId, "cases", "list", filters] as const,
  /** A short list for the home page, such as "assigned to me". */
  casePreview: (institutionId: string, name: string) =>
    ["institution", institutionId, "cases", "list", "preview", name] as const,
  case: (institutionId: string, caseId: string) => ["institution", institutionId, "cases", "one", caseId] as const,
  caseTimeline: (institutionId: string, caseId: string) =>
    ["institution", institutionId, "cases", "one", caseId, "timeline"] as const,
  /** Under "members", so a change to somebody's roles refreshes it too. */
  caseAssignees: (institutionId: string) => ["institution", institutionId, "members", "case-assignees"] as const,
  myEquipment: (institutionId: string) => ["institution", institutionId, "assets", "mine"] as const,
  assetSearch: (institutionId: string, text: string) => ["institution", institutionId, "assets", "search", text] as const,
  overview: (institutionId: string) => ["institution", institutionId, "overview"] as const,

  platformInstitutions: ["platform", "institutions"] as const,
  platformInstitutionList: (filters: object) => ["platform", "institutions", "list", filters] as const,
  platformInstitution: (institutionId: string) => ["platform", "institutions", "one", institutionId] as const,
  platformInstitutionHistory: (institutionId: string) =>
    ["platform", "institutions", "one", institutionId, "history"] as const,
};
