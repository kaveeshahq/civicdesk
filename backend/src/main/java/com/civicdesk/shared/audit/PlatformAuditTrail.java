package com.civicdesk.shared.audit;

/**
 * Writes to the platform's own audit log: signing in and out, and what Platform
 * Administrators do. Nothing of any institution's records belongs here.
 *
 * <p>Inside a transaction the line is part of it. Signing in has none, and a failed attempt
 * has nothing to be part of, so there the line is written by itself.
 */
public interface PlatformAuditTrail {

	void record(PlatformAuditEntry entry);

}
