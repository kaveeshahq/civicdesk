package com.civicdesk.reporting;

import java.util.Optional;
import java.util.UUID;

import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.reporting.ReportScope.Unit;
import com.civicdesk.shared.error.ForbiddenException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.stereotype.Component;

/**
 * Decides how much of the institution a reader's report may cover. The rule is the one the
 * records themselves follow: whoever may open all of them gets all of them counted, whoever
 * may open only their department's gets only those counted, and whoever may open none gets no
 * report about them.
 */
@Component
class ReportReader {

	private final OrganizationDirectory organization;

	ReportReader(OrganizationDirectory organization) {
		this.organization = organization;
	}

	/** How far the reader sees cases, if at all. */
	Optional<Reach> ofCases(InstitutionAccess access) {
		return reach(access, Authorities.INSTITUTION_CASE_VIEW_ALL, Authorities.INSTITUTION_CASE_VIEW_DEPARTMENT);
	}

	/** How far the reader sees the asset register, if at all. */
	Optional<Reach> ofAssets(InstitutionAccess access) {
		return reach(access, Authorities.INSTITUTION_ASSET_VIEW, Authorities.INSTITUTION_ASSET_VIEW_DEPARTMENT);
	}

	/** How far the reader sees procurement requests other than their own, if at all. */
	Optional<Reach> ofProcurement(InstitutionAccess access) {
		return reach(access, Authorities.INSTITUTION_PROCUREMENT_MANAGE,
				Authorities.INSTITUTION_PROCUREMENT_VIEW_DEPARTMENT);
	}

	/** What a report about cases covers for this reader, narrowed as they asked. */
	ReportScope forCases(InstitutionAccess access, UUID departmentId, UUID locationId) {
		return scope(ofCases(access), departmentId, locationId);
	}

	/** What a report about assets covers for this reader, narrowed as they asked. */
	ReportScope forAssets(InstitutionAccess access, UUID departmentId, UUID locationId) {
		return scope(ofAssets(access), departmentId, locationId);
	}

	/**
	 * What a report about maintenance covers. Maintenance records, with what the work cost, are
	 * open only to those who see the whole register, so there is no report of them for a
	 * department alone.
	 */
	ReportScope forMaintenance(InstitutionAccess access, UUID departmentId, UUID locationId) {
		if (!seesWholeRegister(access)) {
			throw notAllowed();
		}
		return forAssets(access, departmentId, locationId);
	}

	/**
	 * Whether the reader sees everything the register says of an asset. Someone who only sees
	 * the equipment of their department is shown what it is and where, not what it cost or how
	 * long its warranty runs, and a report must not add those up for them either.
	 */
	boolean seesWholeRegister(InstitutionAccess access) {
		return access.may(Authorities.INSTITUTION_ASSET_VIEW);
	}

	/** Refuses a reader who does not see every case: some reports make no sense for a part. */
	void requireEveryCase(InstitutionAccess access) {
		if (!access.may(Authorities.INSTITUTION_CASE_VIEW_ALL)) {
			throw notAllowed();
		}
	}

	/** The department a reach is limited to, named; empty for the whole institution. */
	Unit departmentOf(Reach reach) {
		return (reach.departmentId() != null) ? department(reach.departmentId()) : null;
	}

	private ReportScope scope(Optional<Reach> reach, UUID departmentId, UUID locationId) {
		UUID own = reach.orElseThrow(ReportReader::notAllowed).departmentId();
		if (own != null && departmentId != null && !own.equals(departmentId)) {
			throw new ForbiddenException("report.other-department",
					"You may see this report for your own department only.");
		}
		UUID department = (own != null) ? own : departmentId;
		return new ReportScope((department != null) ? department(department) : null,
				(locationId != null) ? location(locationId) : null);
	}

	private static Optional<Reach> reach(InstitutionAccess access, String everything, String ownDepartment) {
		if (access.may(everything)) {
			return Optional.of(new Reach(null));
		}
		if (access.may(ownDepartment) && access.departmentId() != null) {
			return Optional.of(new Reach(access.departmentId()));
		}
		// Also someone who would see their department's, but is placed in none.
		return Optional.empty();
	}

	private Unit department(UUID id) {
		return this.organization.findDepartment(id)
			.map(Unit::of)
			.orElseThrow(() -> new InvalidRequestException("report.unknown-department",
					"No department has the id " + id + "."));
	}

	private Unit location(UUID id) {
		return this.organization.findLocation(id)
			.map(Unit::of)
			.orElseThrow(() -> new InvalidRequestException("report.unknown-location",
					"No location has the id " + id + "."));
	}

	private static ForbiddenException notAllowed() {
		return new ForbiddenException("report.not-allowed",
				"You may not see this report: it counts records you cannot open.");
	}

	/**
	 * How much a reader sees of one kind of record.
	 *
	 * @param departmentId the only department they see; {@code null} if they see everything
	 */
	record Reach(UUID departmentId) {
	}

}
