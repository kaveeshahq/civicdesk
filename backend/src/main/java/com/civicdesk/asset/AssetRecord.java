package com.civicdesk.asset;

import java.time.Instant;
import java.util.UUID;

/**
 * A record kept elsewhere that concerns an asset, in the few words the asset's service history
 * shows of it.
 *
 * @param reference what people quote for it, such as a case, transfer, incident, problem or
 * procurement request number
 * @param summary what it is about, in a sentence
 * @param status the stage it is at, by name
 * @param since when it was opened; for an incident, when the disruption began; for a
 * procurement request, when it was handed in
 */
public record AssetRecord(Kind kind, UUID id, String reference, String summary, String status, Instant since) {

	/** The kinds of record other modules keep about assets. */
	public enum Kind {

		/** A case that names the asset. */
		CASE,

		/** A transfer that names the asset. */
		TRANSFER,

		/** An incident the asset was at fault in. */
		INCIDENT,

		/** A problem about trouble the asset keeps having. */
		PROBLEM,

		/** A procurement request to repair or replace the asset, or the one it was bought under. */
		PROCUREMENT

	}

}
