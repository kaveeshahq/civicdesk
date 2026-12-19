package com.civicdesk.servicedesk;

import java.util.UUID;

/**
 * Lets other modules add to a case's timeline, so the timeline tells the whole story of the
 * case and not only the part this module knows about.
 */
public interface CaseTimeline {

	/**
	 * Notes on a case's timeline that something happened to one of its letters. Must be called
	 * inside the transaction that makes the change, so the two can never disagree.
	 * @param actor the membership of whoever did it
	 * @param description the letter and what happened, in words; everyone who can see the case
	 * will read it
	 */
	void recordLetter(UUID caseId, CaseLetterEvent event, UUID actor, String description);

}
