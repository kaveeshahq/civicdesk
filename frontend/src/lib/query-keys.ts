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

  platformInstitutions: ["platform", "institutions"] as const,
  platformInstitutionList: (filters: object) => ["platform", "institutions", "list", filters] as const,
  platformInstitution: (institutionId: string) => ["platform", "institutions", "one", institutionId] as const,
  platformInstitutionHistory: (institutionId: string) =>
    ["platform", "institutions", "one", institutionId, "history"] as const,
};
