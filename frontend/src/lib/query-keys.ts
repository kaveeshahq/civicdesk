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
};
