package com.civicdesk.asset;

import java.time.Instant;
import java.util.UUID;

/**
 * A record kept elsewhere that concerns an asset, in the few words the asset's service history
 * shows of it.
 *
 * @param reference what people quote for it, such as a case or transfer number
 * @param summary what it is about, in a sentence
 * @param status the stage it is at, by name
 * @param since when it was opened
 */
public record AssetRecord(Kind kind, UUID id, String reference, String summary, String status, Instant since) {

	/** The kinds of record other modules keep about assets. */
	public enum Kind {

		/** A case that names the asset. */
		CASE,

		/** A transfer that names the asset. */
		TRANSFER

	}

}
