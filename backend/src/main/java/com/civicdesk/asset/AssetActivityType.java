package com.civicdesk.asset;

/** The kinds of entry in an asset's history. */
enum AssetActivityType {

	/** The asset was entered in the register. */
	REGISTERED,

	/** What the entry says was corrected. The note lists what changed. */
	DETAILS_CHANGED,

	/** The entry was marked as made by mistake. The note gives the reason. */
	WITHDRAWN

}
