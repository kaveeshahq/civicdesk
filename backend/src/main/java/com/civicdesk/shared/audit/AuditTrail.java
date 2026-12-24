package com.civicdesk.shared.audit;

/**
 * Writes to the audit log of the current institution.
 *
 * <p>Call it inside the transaction of the thing that happened, so that a line exists exactly
 * when the thing does. Where there is no transaction (a file being downloaded), the line is
 * written in one of its own, before the thing is handed over: if the line cannot be written,
 * the caller fails and nothing is handed over unrecorded.
 */
public interface AuditTrail {

	void record(AuditEntry entry);

}
