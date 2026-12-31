/** The kinds of record that have a list, a page of their own and a history. */
export type RecordKind = "letters" | "transfers" | "assets";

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
  auditLog: (institutionId: string, filters?: object) =>
    filters
      ? (["institution", institutionId, "audit-log", filters] as const)
      : (["institution", institutionId, "audit-log"] as const),
  /** Under "members", so a new person shows up among those whose doings can be asked for. */
  auditActors: (institutionId: string) => ["institution", institutionId, "members", "audit-actors"] as const,
  report: (institutionId: string, report: string, query: object) =>
    ["institution", institutionId, "report", report, query] as const,

  /** Under "cases", so that anything that touches a case refreshes them too. */
  caseLetters: (institutionId: string, caseId: string) =>
    ["institution", institutionId, "cases", "one", caseId, "letters"] as const,
  caseTransfers: (institutionId: string, caseId: string) =>
    ["institution", institutionId, "cases", "one", caseId, "transfers"] as const,
  caseSearch: (institutionId: string, text: string) => ["institution", institutionId, "cases", "search", text] as const,

  /**
   * Letters, transfers and assets are kept the same way: a list, one record and its history.
   * What an institution keeps about assets all starts with `records(id, "assets")`, the
   * equipment a person holds included.
   */
  records: (institutionId: string, kind: RecordKind) => ["institution", institutionId, kind] as const,
  recordList: (institutionId: string, kind: RecordKind, filters: object) =>
    ["institution", institutionId, kind, "list", filters] as const,
  record: (institutionId: string, kind: RecordKind, id: string) =>
    ["institution", institutionId, kind, "one", id] as const,
  recordHistory: (institutionId: string, kind: RecordKind, id: string) =>
    ["institution", institutionId, kind, "one", id, "history"] as const,
  /** The work done on an asset, and everything that was done with it. */
  assetWork: (institutionId: string, assetId: string) =>
    ["institution", institutionId, "assets", "one", assetId, "work"] as const,
  assetStory: (institutionId: string, assetId: string) =>
    ["institution", institutionId, "assets", "one", assetId, "story"] as const,
  departmentEquipment: (institutionId: string, page: number) =>
    ["institution", institutionId, "assets", "department", page] as const,
  /** Under "members", so a change to somebody's status or placement refreshes it too. */
  holderChoices: (institutionId: string, departmentId: string | null) =>
    ["institution", institutionId, "members", "holder-choices", departmentId] as const,
  recordFiles: (institutionId: string, kind: "letters" | "transfers", id: string) =>
    ["institution", institutionId, kind, "one", id, "files"] as const,
  recordSearch: (institutionId: string, kind: "letters" | "transfers", text: string) =>
    ["institution", institutionId, kind, "search", text] as const,

  incidents: (institutionId: string) => ["institution", institutionId, "incidents"] as const,
  incidentList: (institutionId: string, filters: object) =>
    ["institution", institutionId, "incidents", "list", filters] as const,
  /** What is disrupted right now, in short: every member may ask for this. */
  currentIncidents: (institutionId: string) => ["institution", institutionId, "incidents", "current"] as const,
  incident: (institutionId: string, incidentId: string) =>
    ["institution", institutionId, "incidents", "one", incidentId] as const,
  incidentTimeline: (institutionId: string, incidentId: string) =>
    ["institution", institutionId, "incidents", "one", incidentId, "timeline"] as const,
  incidentCases: (institutionId: string, incidentId: string) =>
    ["institution", institutionId, "incidents", "one", incidentId, "cases"] as const,
  incidentSearch: (institutionId: string, text: string) =>
    ["institution", institutionId, "incidents", "search", text] as const,
  /** Under "cases", so that anything that touches a case refreshes it too. */
  caseIncident: (institutionId: string, caseId: string) =>
    ["institution", institutionId, "cases", "one", caseId, "incident"] as const,

  problems: (institutionId: string) => ["institution", institutionId, "problems"] as const,
  problemList: (institutionId: string, filters: object) =>
    ["institution", institutionId, "problems", "list", filters] as const,
  problem: (institutionId: string, problemId: string) =>
    ["institution", institutionId, "problems", "one", problemId] as const,
  problemTimeline: (institutionId: string, problemId: string) =>
    ["institution", institutionId, "problems", "one", problemId, "timeline"] as const,
  problemIncidents: (institutionId: string, problemId: string) =>
    ["institution", institutionId, "problems", "one", problemId, "incidents"] as const,
  problemCases: (institutionId: string, problemId: string) =>
    ["institution", institutionId, "problems", "one", problemId, "cases"] as const,
  problemActions: (institutionId: string, problemId: string) =>
    ["institution", institutionId, "problems", "one", problemId, "actions"] as const,
  problemCandidates: (institutionId: string) => ["institution", institutionId, "problems", "candidates"] as const,
  openActions: (institutionId: string) => ["institution", institutionId, "problems", "open-actions"] as const,
  /** The problems behind one incident or one case. */
  problemsBehind: (institutionId: string, kind: "incident" | "case", id: string) =>
    ["institution", institutionId, "problems", "behind", kind, id] as const,

  procurement: (institutionId: string) => ["institution", institutionId, "procurement"] as const,
  procurementList: (institutionId: string, filters: object) =>
    ["institution", institutionId, "procurement", "list", filters] as const,
  procurementRequest: (institutionId: string, requestId: string) =>
    ["institution", institutionId, "procurement", "one", requestId] as const,
  procurementTimeline: (institutionId: string, requestId: string) =>
    ["institution", institutionId, "procurement", "one", requestId, "timeline"] as const,
  quotations: (institutionId: string, requestId: string) =>
    ["institution", institutionId, "procurement", "one", requestId, "quotations"] as const,
  quotationFiles: (institutionId: string, requestId: string, quotationId: string) =>
    ["institution", institutionId, "procurement", "one", requestId, "quotations", quotationId, "files"] as const,
  /** The requests that came from one case, as far as the reader may see them. */
  caseProcurement: (institutionId: string, caseId: string) =>
    ["institution", institutionId, "procurement", "for-case", caseId] as const,

  platformAuditLog: (filters: object) => ["platform", "audit-log", filters] as const,
  platformInstitutions: ["platform", "institutions"] as const,
  platformInstitutionList: (filters: object) => ["platform", "institutions", "list", filters] as const,
  platformInstitution: (institutionId: string) => ["platform", "institutions", "one", institutionId] as const,
  platformInstitutionHistory: (institutionId: string) =>
    ["platform", "institutions", "one", institutionId, "history"] as const,
};
