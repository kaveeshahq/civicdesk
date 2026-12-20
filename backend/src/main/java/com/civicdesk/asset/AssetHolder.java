package com.civicdesk.asset;

import java.util.UUID;

import com.civicdesk.shared.error.InvalidRequestException;

/**
 * Who holds an asset: a person, a department, or both. The person is a member of the
 * institution, or a name in words for someone who has no account.
 *
 * @param membershipId the person, if they are a member
 * @param name the person, in words, if they are not
 * @param departmentId the department that has the asset
 */
record AssetHolder(UUID membershipId, String name, UUID departmentId) {

	AssetHolder {
		name = AssetDetails.tidy(name);
	}

	/** Somebody must hold it, and the person is named one way only. */
	void requireSomebody() {
		if (this.membershipId == null && this.name == null && this.departmentId == null) {
			throw new InvalidRequestException("asset.holder-required",
					"Say who the asset is given to: a member, a person by name, a department, or a person and their"
							+ " department.");
		}
		if (this.membershipId != null && this.name != null) {
			throw new InvalidRequestException("asset.holder-ambiguous",
					"Name the person one way only: as a member, or by name if they have no account.");
		}
	}

	boolean hasPerson() {
		return this.membershipId != null || this.name != null;
	}

}
