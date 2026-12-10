package com.civicdesk.accesscontrol;

/** Where a person stands with an institution. */
enum MembershipStatus {

	/** Invited, but has not accepted yet. Cannot enter the institution. */
	INVITED,

	/** A working member. */
	ACTIVE,

	/** Temporarily barred. Can be restored. */
	SUSPENDED,

	/** No longer a member. Kept for the record; can be invited again. */
	REMOVED

}
