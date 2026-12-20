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
	DISPOSED,

	/** The asset left with a transfer. The note says from where, for where, and with which. */
	DISPATCHED,

	/** The asset arrived with a transfer. The note says where, from where, and with which. */
	RECEIVED,

	/** A transfer the asset had left with turned out to have been entered by mistake. */
	TRANSFER_WITHDRAWN,

	/** Work done on the asset was written down. The note says what kind, when and by whom. */
	MAINTENANCE_RECORDED,

	/** A record of work turned out to have been entered by mistake. The note gives the reason. */
	MAINTENANCE_WITHDRAWN

}
