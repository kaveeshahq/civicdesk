package com.civicdesk.shared.audit;

/** What the platform's own audit log tells of. */
public enum PlatformAuditAction {

	SIGNED_IN,

	/** Wrong password, unknown address or disabled account. */
	SIGN_IN_FAILED,

	/** So many wrong passwords that further attempts for the address are turned away for a while. */
	SIGN_IN_BLOCKED,

	SIGNED_OUT,

	INSTITUTION_CREATED,

	INSTITUTION_CHANGED,

	INSTITUTION_ACTIVATED,

	INSTITUTION_SUSPENDED,

	INSTITUTION_REINSTATED,

	INSTITUTION_DEACTIVATED,

	ADMINISTRATOR_INVITED

}
