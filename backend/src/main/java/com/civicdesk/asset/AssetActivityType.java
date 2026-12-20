package com.civicdesk.asset;

/** The kinds of entry in an asset's history. */
enum AssetActivityType {

	/** The asset was entered in the register. */
	REGISTERED,

	/** What the entry says was corrected. The note lists what changed. */
	DETAILS_CHANGED,

	/** The entry was marked as made by mistake. The note gives the reason. */
	WITHDRAWN,

	/** The asset was given to a person, a department or both. The note says to whom. */
	ASSIGNED,

	/** The asset was taken back from whoever held it. */
	UNASSIGNED,

	/** The asset is now kept at another location. The note says from where to where. */
	MOVED,

	/** The asset is being used for something else. The note says what it was and is. */
	STATUS_CHANGED,

	/** The asset was found in another condition. The note says what it was and is. */
	CONDITION_CHANGED,

	/** The asset left the institution for good. The note says how and why. */
	DISPOSED

}
