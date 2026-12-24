package com.civicdesk.procurement;

/** The kinds of thing that can happen to a procurement request. */
enum ProcurementActivityType {

	/** The request was written down, as a draft. */
	RECORDED,

	/** What the request says was changed, its lines included. */
	DETAILS_CHANGED,

	/**
	 * The request moved to another stage: handed in, approved, rejected, ordered, received and
	 * so on. The entry says from which stage to which.
	 */
	STATUS_CHANGED,

	QUOTATION_ADDED,

	QUOTATION_CHANGED,

	/** A quotation was marked as added by mistake. */
	QUOTATION_WITHDRAWN,

	/** A quotation was marked as the one to go with. */
	QUOTATION_RECOMMENDED,

	/** The request no longer recommends a quotation. */
	RECOMMENDATION_REMOVED,

	/** A scanned copy was attached to a quotation. */
	FILE_ADDED,

	FILE_WITHDRAWN,

	/** Something that arrived was entered in the asset register. */
	ASSET_REGISTERED

}
