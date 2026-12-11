package com.civicdesk.accesscontrol;

import java.util.UUID;

import com.civicdesk.organization.OrganizationDirectory;

import org.springframework.stereotype.Component;

/**
 * Checks that a department and a location are ones a member can be newly placed in: they
 * must belong to the current institution and still be in use. Both are optional, so
 * {@code null} is always acceptable.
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
			this.organization.requireUsableDepartment(departmentId);
		}
	}

	/** @param locationId the location to place the member at, or {@code null} for none */
	void requireUsableLocation(UUID locationId) {
		if (locationId != null) {
			this.organization.requireUsableLocation(locationId);
		}
	}

}
