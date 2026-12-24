package com.civicdesk.servicedesk;

import java.util.UUID;

import com.civicdesk.shared.security.InstitutionAccess;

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

	/**
	 * Notes on a case's timeline that something happened to one of its equipment transfers.
	 * Must be called inside the transaction that makes the change.
	 *
	 * <p>When the equipment left or arrived, the case follows it: it moves to the matching
	 * stage, provided that stage is one the case could be moved to by hand at this moment and
	 * the member is someone who may move cases. Otherwise the stage is left alone and only the
	 * note is written. A case is never moved backwards or past a stage this way.
	 * @param access the member who did it
	 * @param description the transfer and what happened, in words; everyone who can see the
	 * case will read it
	 */
	void recordTransfer(UUID caseId, CaseTransferEvent event, InstitutionAccess access, String description);

	/**
	 * Notes on a case's timeline that something happened to the incident it is part of. Must
	 * be called inside the transaction that makes the change. The case itself is left where it
	 * is.
	 * @param actor the membership of whoever did it
	 * @param description the incident and what happened, in words; everyone who can see the
	 * case will read it
	 */
	void recordIncident(UUID caseId, CaseIncidentEvent event, UUID actor, String description);

	/**
	 * Notes on a case's timeline that something happened to a procurement request that came
	 * from it. Must be called inside the transaction that makes the change. The case itself is
	 * left where it is.
	 * @param actor the membership of whoever did it
	 * @param description the request and what happened, in words; everyone who can see the case
	 * will read it
	 */
	void recordProcurement(UUID caseId, CaseProcurementEvent event, UUID actor, String description);

}
