package com.civicdesk.accesscontrol;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What other modules may ask about the members of the current institution. Together with
 * {@link MemberRef} this is the only way into this module from outside it. A member of
 * another institution is simply not found.
 */
public interface MemberDirectory {

	Optional<MemberRef> find(UUID membershipId);

	/** Looks up several members at once. Ids that are not found are left out of the result. */
	Map<UUID, MemberRef> findByIds(Collection<UUID> membershipIds);

	/**
	 * The working members placed in the given department, each with what their roles permit.
	 * For rules that turn on whether a department has somebody who may do a thing.
	 */
	List<MemberRef> findActiveInDepartment(UUID departmentId);

}
