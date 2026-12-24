package com.civicdesk.reporting;

import java.util.UUID;

import com.civicdesk.organization.UnitRef;

/**
 * What a report was narrowed to. Either part is empty when the report was not narrowed that
 * way: a scope with neither covers the whole institution.
 */
record ReportScope(Unit department, Unit location) {

	UUID departmentId() {
		return (this.department != null) ? this.department.id() : null;
	}

	UUID locationId() {
		return (this.location != null) ? this.location.id() : null;
	}

	/** A department or location, as a report names it. */
	record Unit(UUID id, String code, String name) {

		static Unit of(UnitRef unit) {
			return new Unit(unit.id(), unit.code(), unit.name());
		}

	}

}
