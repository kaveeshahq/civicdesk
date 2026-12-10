package com.civicdesk.accesscontrol;

import java.util.UUID;

import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.organization.UnitRef;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.NotFoundException;

import org.springframework.stereotype.Component;

/**
 * Checks that a department and a location are ones a member can be newly placed in: they
 * must belong to the current institution and still be in use.
 *
 * <p>A department or location of another institution is reported as not found, exactly as
 * if the id had been made up. The database enforces the same thing with its two-column
 * foreign keys, so this check is here for a clear error message, not as the only guard.
 */
@Component
class MemberPlacement {

	private final OrganizationDirectory organization;

	MemberPlacement(OrganizationDirectory organization) {
		this.organization = organization;
	}

	/** @param departmentId the department to place the member in, or {@code null} for none */
	void requireUsableDepartment(UUID departmentId) {
		if (departmentId != null) {
			requireActive("department", this.organization.findDepartment(departmentId)
				.orElseThrow(() -> new NotFoundException("department.not-found",
						"No department has the id " + departmentId + ".")));
		}
	}

	/** @param locationId the location to place the member at, or {@code null} for none */
	void requireUsableLocation(UUID locationId) {
		if (locationId != null) {
			requireActive("location", this.organization.findLocation(locationId)
				.orElseThrow(() -> new NotFoundException("location.not-found",
						"No location has the id " + locationId + ".")));
		}
	}

	private static void requireActive(String kind, UnitRef unit) {
		if (!unit.active()) {
			throw new ConflictException(kind + ".inactive", "The " + kind + " " + unit.name()
					+ " is no longer in use, so nobody new can be placed in it.");
		}
	}

}
