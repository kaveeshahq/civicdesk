package com.civicdesk.correspondence;

/**
 * Where a letter stands. An incoming letter is {@link #RECEIVED}. An outgoing letter is
 * {@link #PREPARED} and then {@link #SENT}. Either may be {@link #WITHDRAWN}.
 */
enum LetterStatus {

	RECEIVED,

	PREPARED,

	SENT,

	/** Recorded by mistake. The entry stays in the register, marked as such. */
	WITHDRAWN

}
