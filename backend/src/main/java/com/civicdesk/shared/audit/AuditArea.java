package com.civicdesk.shared.audit;

/** The kind of thing an audited action was done to. */
public enum AuditArea {

	/** The institution's people: invitations, roles, placement, suspension and removal. */
	MEMBER("Members"),

	/** Departments and locations. */
	STRUCTURE("Departments and locations"),

	CASE("Cases"),

	LETTER("Letters"),

	TRANSFER("Transfers"),

	ASSET("Assets"),

	INCIDENT("Incidents"),

	PROBLEM("Problems"),

	PROCUREMENT("Procurement"),

	/** Reports taken out of the application as files. */
	REPORT("Reports"),

	/** The audit log itself, when it is taken out as a file. */
	AUDIT("Audit log");

	private final String label;

	AuditArea(String label) {
		this.label = label;
	}

	public String label() {
		return this.label;
	}

}
