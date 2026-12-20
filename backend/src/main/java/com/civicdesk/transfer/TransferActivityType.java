package com.civicdesk.transfer;

/** The kinds of thing that can happen to a transfer. */
enum TransferActivityType {

	REQUESTED,

	/** Something the transfer says was corrected, including how it left or arrived. */
	DETAILS_CHANGED,

	DISPATCHED,

	RECEIVED,

	CANCELLED,

	WITHDRAWN,

	CASE_LINKED,

	CASE_UNLINKED,

	/** A return of this transfer was asked for. The note names it. */
	RETURN_REQUESTED,

	FILE_ADDED,

	FILE_WITHDRAWN

}
