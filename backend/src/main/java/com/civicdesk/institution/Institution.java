package com.civicdesk.institution;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * A government body that uses the platform, for example the Bureau of Rehabilitation.
 *
 * <p>All rules about what may change, and when, live in this class. Nothing outside it can
 * set the status or the code directly.
 */
@Entity
@Table(name = "institution")
class Institution extends BaseEntity {

	@Column(name = "code", nullable = false, length = InstitutionCode.MAX_LENGTH)
	private String code;

	@Column(name = "name", nullable = false, length = 200)
	private String name;

	@Column(name = "name_si", length = 200)
	private String nameSi;

	@Column(name = "name_ta", length = 200)
	private String nameTa;

	@Enumerated(EnumType.STRING)
	@Column(name = "institution_type", nullable = false, length = 30)
	private InstitutionType type;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private InstitutionStatus status;

	@Column(name = "contact_email", length = 254)
	private String contactEmail;

	@Column(name = "contact_phone", length = 30)
	private String contactPhone;

	@Column(name = "address", length = 500)
	private String address;

	protected Institution() {
	}

	/** A new institution always starts as {@link InstitutionStatus#PENDING}. */
	static Institution create(String code, InstitutionDetails details) {
		Institution institution = new Institution();
		institution.code = requireValidCode(code);
		institution.status = InstitutionStatus.PENDING;
		institution.applyDetails(details);
		return institution;
	}

	/** Changes the descriptive details. Allowed in any status except {@code DEACTIVATED}. */
	void updateDetails(InstitutionDetails details) {
		if (this.status == InstitutionStatus.DEACTIVATED) {
			throw new ConflictException("institution.deactivated",
					"A deactivated institution can no longer be changed.");
		}
		applyDetails(details);
	}

	/**
	 * Changes the code. Allowed only before the institution is first activated: once it is in
	 * use the code appears in case numbers and letter references, and must stay the same.
	 */
	void changeCode(String newCode) {
		String code = requireValidCode(newCode);
		if (code.equals(this.code)) {
			return;
		}
		if (this.status != InstitutionStatus.PENDING) {
			throw new ConflictException("institution.code-locked",
					"The code can only be changed while the institution is pending.");
		}
		this.code = code;
	}

	/**
	 * Moves the institution to a new status.
	 * @return the status it had before
	 * @throws ConflictException if the move is not allowed from the current status
	 */
	InstitutionStatus transitionTo(InstitutionStatus target) {
		if (!this.status.canTransitionTo(target)) {
			throw new ConflictException("institution.invalid-status-transition",
					"An institution that is " + this.status + " cannot become " + target + ".");
		}
		InstitutionStatus previous = this.status;
		this.status = target;
		return previous;
	}

	private void applyDetails(InstitutionDetails details) {
		this.name = details.name();
		this.nameSi = details.nameSi();
		this.nameTa = details.nameTa();
		this.type = details.type();
		this.contactEmail = details.contactEmail();
		this.contactPhone = details.contactPhone();
		this.address = details.address();
	}

	private static String requireValidCode(String raw) {
		String code = InstitutionCode.normalize(raw);
		if (!InstitutionCode.isValid(code)) {
			throw new IllegalArgumentException("Institution code " + InstitutionCode.RULE);
		}
		return code;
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

	InstitutionType getType() {
		return this.type;
	}

	InstitutionStatus getStatus() {
		return this.status;
	}

	String getContactEmail() {
		return this.contactEmail;
	}

	String getContactPhone() {
		return this.contactPhone;
	}

	String getAddress() {
		return this.address;
	}

}
