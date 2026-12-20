package com.civicdesk.servicedesk;

import java.util.UUID;

/**
 * The piece of equipment a case is about, as the case describes it.
 *
 * @param description the equipment, in words
 * @param identifier its serial or inventory number, if the case gives one
 * @param assetId the asset in the register, if the case names one
 */
public record CaseEquipment(String description, String identifier, UUID assetId) {

	/** Equipment that is only described in words. */
	public CaseEquipment(String description, String identifier) {
		this(description, identifier, null);
	}

}
