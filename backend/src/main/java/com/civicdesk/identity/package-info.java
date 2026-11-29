/**
 * Who can sign in, and who is a Platform Administrator.
 *
 * <p>In Phase 2 this module holds only what can exist without an institution: the sign-in
 * account, the platform-administrator grant, and the creation of the first administrator at
 * startup. Institution memberships, roles and permissions are added in Phase 3.
 *
 * <p>Other modules do not use this module's classes. They learn about the signed-in user
 * through {@link com.civicdesk.shared.security.AuthenticatedUser}.
 */
package com.civicdesk.identity;
