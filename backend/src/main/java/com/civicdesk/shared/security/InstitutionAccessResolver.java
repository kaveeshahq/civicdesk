package com.civicdesk.shared.security;

import java.util.UUID;

import com.civicdesk.shared.error.NotFoundException;

/**
 * Decides whether a signed-in user may work in an institution, and as what. Implemented by
 * the access-control module; declared here so that the security filter chain can use it
 * without depending on that module.
 */
public interface InstitutionAccessResolver {

	/**
	 * Called with the institution already set as the current one, so the lookup itself is
	 * subject to institution isolation.
	 * @throws com.civicdesk.shared.error.DomainException if the user may not work in the
	 * institution; the exception decides what the caller is told
	 */
	InstitutionAccess resolve(AuthenticatedUser user, UUID institutionId);

	/**
	 * The one answer for "no such institution" and "you are not a member of it", so that the
	 * response does not reveal which institutions exist.
	 */
	static NotFoundException unknownInstitution() {
		return new NotFoundException("institution.not-found", "No such institution.");
	}

}
