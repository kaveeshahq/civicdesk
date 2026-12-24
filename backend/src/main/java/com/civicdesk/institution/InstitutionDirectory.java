package com.civicdesk.institution;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What other modules may ask about institutions. This is the only way into this module from
 * outside it.
 */
public interface InstitutionDirectory {

	Optional<InstitutionRef> findById(UUID institutionId);

	/**
	 * Confirms that work may be done for this institution right now. Anything that acts on
	 * behalf of an institution must call this first: it is how suspending or deactivating an
	 * institution actually stops its use.
	 * @throws com.civicdesk.shared.error.NotFoundException if there is no such institution
	 * @throws com.civicdesk.shared.error.ConflictException if it is not {@code ACTIVE}
	 */
	InstitutionRef requireActive(UUID institutionId);

	/**
	 * Every institution that is in use right now, for work the system does by itself, such as
	 * the daily reminders, and so has to do for each institution in turn.
	 */
	List<InstitutionRef> findActive();

}
