/**
 * The internal structure of an institution: its departments and its locations.
 *
 * <p>Everything here is owned by one institution and managed by that institution's own
 * administrators. Every class extends or uses
 * {@link com.civicdesk.shared.tenancy.InstitutionScopedEntity}, so nothing in this module
 * ever names an institution: it always works on the current one.
 */
package com.civicdesk.organization;
