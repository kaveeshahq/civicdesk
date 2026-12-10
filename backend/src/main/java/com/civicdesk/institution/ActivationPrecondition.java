package com.civicdesk.institution;

import java.util.Optional;
import java.util.UUID;

/**
 * A condition that must hold before an institution can be activated. Other modules add
 * conditions by providing a bean of this type; this module knows nothing about what they
 * check.
 *
 * <p>Conditions are evaluated before the activation transaction starts, so an implementation
 * is free to do its own database work.
 */
public interface ActivationPrecondition {

	/**
	 * @return why the institution cannot be activated yet, in words an administrator can act
	 * on, or empty if this condition is met
	 */
	Optional<String> reasonActivationIsBlocked(UUID institutionId);

}
