/**
 * The audit logs: who did what, and when.
 *
 * <p>There are two. Each institution has one of everything done to its records and its
 * people, which its administrators can search. The platform has one of what belongs to no
 * institution: signing in and out, and what Platform Administrators do.
 *
 * <p>Nothing is decided here about what is worth recording. Every module writes its own lines
 * through {@link com.civicdesk.shared.audit.AuditTrail} or {@link
 * com.civicdesk.shared.audit.PlatformAuditTrail} as the thing happens; this module keeps them
 * and shows them. A line is written once and never changed or removed: neither this module
 * nor the database role the application runs as is able to.
 */
package com.civicdesk.audit;
