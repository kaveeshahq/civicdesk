package com.civicdesk.asset;

import java.time.LocalDate;

/**
 * How an asset left the institution for good.
 *
 * @param disposedOn the day it left
 * @param reason why, in words
 * @param reference the paper that allowed it, such as a board of survey report
 */
record AssetDisposal(LocalDate disposedOn, DisposalMethod method, String reason, String reference) {

	AssetDisposal {
		reason = AssetDetails.tidy(reason);
		reference = AssetDetails.tidy(reference);
	}

}
