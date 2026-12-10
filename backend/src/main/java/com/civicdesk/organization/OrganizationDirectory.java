package com.civicdesk.organization;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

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

}
