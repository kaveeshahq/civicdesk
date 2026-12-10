package com.civicdesk.shared.tenancy;

import java.util.UUID;

import com.civicdesk.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import org.hibernate.annotations.TenantId;

/**
 * Base class for every record that belongs to one institution: departments, cases, assets,
 * letters and so on.
 *
 * <p>Extending this class is what puts a record under institution isolation. The owning
 * institution is filled in automatically from {@link InstitutionContext} when the record is
 * saved, and every query for the record is automatically limited to the current institution.
 * Business code never sets or filters on the institution itself.
 *
 * <p>The matching database table must follow the pattern described in migration
 * {@code V0003}, which adds the database's own enforcement of the same rule.
 *
 * <p><strong>Always read and write these records inside a transaction.</strong> The database
 * learns which institution the work is for at the moment a transaction begins. A query run
 * with no transaction is treated as belonging to no institution and returns nothing. Spring
 * Data only makes its built-in repository methods transactional, so a repository for an
 * institution-owned entity should itself be annotated {@code @Transactional(readOnly = true)}
 * to cover the query methods declared on it.
 */
@MappedSuperclass
public abstract class InstitutionScopedEntity extends BaseEntity {

	@TenantId
	@Column(name = "institution_id", updatable = false, nullable = false)
	private UUID institutionId;

	public UUID getInstitutionId() {
		return this.institutionId;
	}

}
