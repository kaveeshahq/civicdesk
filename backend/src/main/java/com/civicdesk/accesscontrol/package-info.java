/**
 * Who belongs to which institution, in what role, and what that role allows.
 *
 * <p>This module answers the question the rest of the application depends on: "may this
 * signed-in person work in this institution, and as what?" It also handles how people come
 * to belong to an institution in the first place, which is by invitation.
 *
 * <p>Everything in this module is internal. Other modules see its decisions through
 * {@link com.civicdesk.shared.security.InstitutionAccess} and the permissions named in
 * {@link com.civicdesk.shared.security.Authorities}.
 */
package com.civicdesk.accesscontrol;
