package com.civicdesk.problem;

import java.util.UUID;

/**
 * What a problem says.
 *
 * @param assetId the asset the trouble keeps happening to, if it is about one
 * @param rootCause what is behind it; only once the cause has been identified
 * @param workaround what to do meanwhile, if anything is known to help
 * @param knownIssue whether IT staff should recognise it when new trouble comes in
 */
record ProblemDetails(String title, String description, ProblemCategory category, UUID assetId, String rootCause,
		String workaround, boolean knownIssue) {
}
