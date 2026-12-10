/**
 * The registry of institutions that use the platform, and the life of each one: created,
 * activated, suspended, reinstated, deactivated.
 *
 * <p>Other modules may use only {@link com.civicdesk.institution.InstitutionDirectory},
 * {@link com.civicdesk.institution.InstitutionRef},
 * {@link com.civicdesk.institution.InstitutionStatus} and
 * {@link com.civicdesk.institution.ActivationPrecondition}. Everything else is internal.
 */
package com.civicdesk.institution;
