package com.civicdesk.organization;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.NotFoundException;

/**
 * What other modules may ask about departments and locations. This is the only way into this
 * module from outside it. Like everything here, each method sees the current institution
 * only: an id belonging to another institution is simply not found.
 */
public interface OrganizationDirectory {

	Optional<UnitRef> findDepartment(UUID departmentId);

	Optional<UnitRef> findLocation(UUID locationId);

	/** Looks up several departments at once. Ids that are not found are left out of the result. */
	Map<UUID, UnitRef> findDepartments(Collection<UUID> departmentIds);

	/** Looks up several locations at once. Ids that are not found are left out of the result. */
	Map<UUID, UnitRef> findLocations(Collection<UUID> locationIds);

	/**
	 * A department that something new may be attached to: it must exist in the current
	 * institution and still be in use.
	 *
	 * <p>One belonging to another institution is reported as not found, exactly as if the id
	 * had been made up. The database enforces the same thing with its two-column foreign
	 * keys, so this check is for a clear error message, not the only guard.
	 * @throws NotFoundException if there is no such department here
	 * @throws ConflictException if it is no longer in use
	 */
	default UnitRef requireUsableDepartment(UUID departmentId) {
		return requireActive("department", findDepartment(departmentId).orElseThrow(
				() -> new NotFoundException("department.not-found", "No department has the id " + departmentId + ".")));
	}

	/** As {@link #requireUsableDepartment}, for a location. */
	default UnitRef requireUsableLocation(UUID locationId) {
		return requireActive("location", findLocation(locationId).orElseThrow(
				() -> new NotFoundException("location.not-found", "No location has the id " + locationId + ".")));
	}

	private static UnitRef requireActive(String kind, UnitRef unit) {
		if (!unit.active()) {
			throw new ConflictException(kind + ".inactive",
					"The " + kind + " " + unit.name() + " is no longer in use, so nothing new can be attached to it.");
		}
		return unit;
	}

}
