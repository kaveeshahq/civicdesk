package com.civicdesk.organization;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

/**
 * What a department and a location have in common: a code, a name in up to three languages,
 * and whether it is still in use.
 *
 * <p>Neither is ever deleted. One that is no longer used is deactivated, so that records
 * which refer to it keep making sense.
 */
@MappedSuperclass
abstract class OrganizationalUnit extends InstitutionScopedEntity {

	@Column(name = "code", nullable = false, length = UnitCode.MAX_LENGTH)
	private String code;

	@Column(name = "name", nullable = false, length = 200)
	private String name;

	@Column(name = "name_si", length = 200)
	private String nameSi;

	@Column(name = "name_ta", length = 200)
	private String nameTa;

	@Column(name = "active", nullable = false)
	private boolean active = true;

	protected OrganizationalUnit() {
	}

	/** A short word for error codes and messages: "department" or "location". */
	abstract String kind();

	void rename(String code, String name, String nameSi, String nameTa) {
		this.code = UnitCode.requireValid(code);
		this.name = name.strip();
		this.nameSi = blankToNull(nameSi);
		this.nameTa = blankToNull(nameTa);
	}

	void deactivate() {
		if (!this.active) {
			throw new ConflictException(kind() + ".already-inactive", "This " + kind() + " is already inactive.");
		}
		this.active = false;
	}

	void reactivate() {
		if (this.active) {
			throw new ConflictException(kind() + ".already-active", "This " + kind() + " is already active.");
		}
		this.active = true;
	}

	static String blankToNull(String value) {
		return (value == null || value.isBlank()) ? null : value.strip();
	}

	String getCode() {
		return this.code;
	}

	String getName() {
		return this.name;
	}

	String getNameSi() {
		return this.nameSi;
	}

	String getNameTa() {
		return this.nameTa;
	}

	boolean isActive() {
		return this.active;
	}

}
