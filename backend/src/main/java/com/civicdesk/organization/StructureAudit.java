package com.civicdesk.organization;

import java.util.UUID;

import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;

import org.springframework.stereotype.Component;

/**
 * Writes what is done to departments and locations into the institution's audit log. A unit
 * is quoted by its code, and named in the sentence.
 */
@Component
class StructureAudit {

	private final AuditTrail audit;

	StructureAudit(AuditTrail audit) {
		this.audit = audit;
	}

	void created(OrganizationalUnit unit, UUID actor) {
		write("CREATED", unit, named(unit), actor);
	}

	/** @param before the unit as it was named until now, from {@link #named(OrganizationalUnit)} */
	void changed(OrganizationalUnit unit, String before, UUID actor) {
		String now = named(unit);
		write("CHANGED", unit, now.equals(before) ? now : now + ", until now " + before, actor);
	}

	void deactivated(OrganizationalUnit unit, UUID actor) {
		write("DEACTIVATED", unit, named(unit), actor);
	}

	void reactivated(OrganizationalUnit unit, UUID actor) {
		write("REACTIVATED", unit, named(unit), actor);
	}

	/** A unit as a sentence names it: {@code Administration (ADM)}. */
	static String named(OrganizationalUnit unit) {
		return unit.getName() + " (" + unit.getCode() + ")";
	}

	private void write(String what, OrganizationalUnit unit, String detail, UUID actor) {
		String kind = (unit instanceof Department) ? "DEPARTMENT" : "LOCATION";
		this.audit.record(AuditEntry.of(AuditArea.STRUCTURE, kind + "_" + what, unit.getId(), unit.getCode(), detail,
				actor));
	}

}
