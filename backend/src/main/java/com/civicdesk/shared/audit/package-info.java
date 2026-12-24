/**
 * How every module writes to the audit logs: {@link com.civicdesk.shared.audit.AuditTrail} for
 * what happens inside an institution, {@link com.civicdesk.shared.audit.PlatformAuditTrail}
 * for what belongs to no institution. The logs themselves are kept by the audit module; the
 * interfaces live here so that the modules it reads names from can write to it too.
 */
package com.civicdesk.shared.audit;
