package com.civicdesk.shared.tenancy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A test-only institution-owned record. See {@code R__institution_probe.sql}. */
@Entity
@Table(name = "institution_probe")
public class InstitutionProbe extends InstitutionScopedEntity {

	@Column(name = "label", nullable = false, length = 100)
	private String label;

	protected InstitutionProbe() {
	}

	public InstitutionProbe(String label) {
		this.label = label;
	}

	public String getLabel() {
		return this.label;
	}

}
