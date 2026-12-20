package com.civicdesk.transfer;

import java.util.Set;

/**
 * The stages of a transfer.
 *
 * <pre>
 * REQUESTED ─► DISPATCHED ─► RECEIVED
 *     │
 *     └─► CANCELLED
 * </pre>
 * At any of the first three stages a transfer that was entered by mistake can be WITHDRAWN.
 * A cancelled or withdrawn transfer stays on record and can no longer change.
 */
enum TransferStatus {

	/** The move has been asked for. The item is still where it was. */
	REQUESTED,

	/** The item has left and is on its way. */
	DISPATCHED,

	/** The item has arrived and someone has taken it in. */
	RECEIVED,

	/** The move was called off before the item left. */
	CANCELLED,

	/** The transfer was entered by mistake. */
	WITHDRAWN;

	/** The stages at which a transfer no longer counts for anything. */
	static final Set<TransferStatus> CLOSED = Set.of(CANCELLED, WITHDRAWN);

	/** Whether the item has left where it was, going by this transfer. */
	boolean hasLeft() {
		return this == DISPATCHED || this == RECEIVED;
	}

}
