package com.civicdesk.servicedesk;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.organization.OrganizationDirectory;
import com.civicdesk.organization.UnitRef;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.ForbiddenException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import jakarta.persistence.criteria.Predicate;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Use cases for IT cases in the current institution.
 *
 * <p>Every method takes the caller's {@link InstitutionAccess}, because what a person may see
 * and do with a case depends on who they are within the institution. A case the caller may
 * not see is reported as not found, exactly as if it did not exist.
 */
@Service
class CaseService {

	static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "updatedAt", "caseNumber", "status");

	private final ServiceCaseRepository cases;

	private final CaseActivityRepository activities;

	private final CaseNumbers caseNumbers;

	private final MemberDirectory members;

	private final OrganizationDirectory organization;

	CaseService(ServiceCaseRepository cases, CaseActivityRepository activities, CaseNumbers caseNumbers,
			MemberDirectory members, OrganizationDirectory organization) {
		this.cases = cases;
		this.activities = activities;
		this.caseNumbers = caseNumbers;
		this.members = members;
		this.organization = organization;
	}

	/**
	 * Reports a new case on behalf of the caller. If no department or location is given, the
	 * case is filed under the caller's own, since that is usually where the problem is.
	 */
	@Transactional
	CaseView report(CaseType type, CaseDetails details, InstitutionAccess access) {
		CaseDetails filed = new CaseDetails(details.category(), details.priority(), details.title(),
				details.description(), details.equipmentDescription(), details.equipmentIdentifier(),
				(details.departmentId() != null) ? details.departmentId() : access.departmentId(),
				(details.locationId() != null) ? details.locationId() : access.locationId());
		// Only a department or location the reporter actually chose has to be in use. Their
		// own placement is taken as it is.
		if (details.departmentId() != null) {
			this.organization.requireUsableDepartment(details.departmentId());
		}
		if (details.locationId() != null) {
			this.organization.requireUsableLocation(details.locationId());
		}
		ServiceCase reported = this.cases
			.saveAndFlush(ServiceCase.report(this.caseNumbers.next(), type, filed, access.membershipId()));
		this.activities.save(CaseActivity.reported(reported.getId(), access.membershipId()));
		return describe(reported);
	}

	@Transactional(readOnly = true)
	CaseView get(UUID id, InstitutionAccess access) {
		return describe(loadVisible(id, access));
	}

	@Transactional(readOnly = true)
	Page<CaseView> search(CaseFilter filter, InstitutionAccess access, Pageable pageable) {
		for (Sort.Order order : pageable.getSort()) {
			if (!SORTABLE_FIELDS.contains(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. Sortable fields: " + String.join(", ", SORTABLE_FIELDS.stream().sorted().toList()) + ".");
			}
		}
		Page<ServiceCase> page = this.cases
			.findAll(CaseVisibility.visibleTo(access).and(matching(filter, access)), pageable);
		List<CaseView> views = describe(page.getContent());
		return page.map((serviceCase) -> views.get(page.getContent().indexOf(serviceCase)));
	}

	/**
	 * Corrects a case's details. IT staff may do so until the case is finished. The person
	 * who reported it may too, but only until IT staff have started on it.
	 * @param expectedVersion the version the caller last read
	 */
	@Transactional
	CaseView changeDetails(UUID id, long expectedVersion, CaseDetails details, InstitutionAccess access) {
		ServiceCase serviceCase = loadVisible(id, access);
		boolean ownUntouchedCase = access.membershipId().equals(serviceCase.getReportedBy())
				&& serviceCase.getStatus() == CaseStatus.REPORTED;
		if (!access.may(Authorities.INSTITUTION_CASE_MANAGE) && !ownUntouchedCase) {
			throw new ForbiddenException("case.change-not-allowed",
					"You can correct a case you reported until IT staff have started on it. After that, add a comment.");
		}
		if (serviceCase.getVersion() != expectedVersion) {
			throw new ConflictException("case.stale-version",
					"The case was changed after you loaded it. Reload it and apply your changes again.");
		}
		// Only a newly chosen department or location has to be in use.
		if (details.departmentId() != null && !details.departmentId().equals(serviceCase.getDepartmentId())) {
			this.organization.requireUsableDepartment(details.departmentId());
		}
		if (details.locationId() != null && !details.locationId().equals(serviceCase.getLocationId())) {
			this.organization.requireUsableLocation(details.locationId());
		}
		serviceCase.changeDetails(details);
		this.cases.saveAndFlush(serviceCase);
		this.activities.save(CaseActivity.detailsChanged(serviceCase.getId(), access.membershipId()));
		return describe(serviceCase);
	}

	private ServiceCase loadVisible(UUID id, InstitutionAccess access) {
		return this.cases.findById(id)
			.filter((serviceCase) -> CaseVisibility.canSee(access, serviceCase))
			.orElseThrow(() -> new NotFoundException("case.not-found", "No case has the id " + id + "."));
	}

	private CaseView describe(ServiceCase serviceCase) {
		return describe(List.of(serviceCase)).get(0);
	}

	/**
	 * Gathers what is needed to show cases: the names of the people involved and of the
	 * departments and locations. Each is fetched once for the whole list.
	 */
	private List<CaseView> describe(List<ServiceCase> found) {
		Map<UUID, MemberRef> people = this.members.findByIds(found.stream()
			.flatMap((serviceCase) -> Stream.of(serviceCase.getReportedBy(), serviceCase.getAssignedTo()))
			.filter(Objects::nonNull)
			.distinct()
			.toList());
		Map<UUID, UnitRef> departments = this.organization
			.findDepartments(found.stream().map(ServiceCase::getDepartmentId).filter(Objects::nonNull).toList());
		Map<UUID, UnitRef> locations = this.organization
			.findLocations(found.stream().map(ServiceCase::getLocationId).filter(Objects::nonNull).toList());

		List<CaseView> views = new ArrayList<>();
		for (ServiceCase serviceCase : found) {
			views.add(new CaseView(serviceCase.getId(), serviceCase.getCaseNumber(), serviceCase.getType(),
					serviceCase.getCategory(), serviceCase.getPriority(), serviceCase.getStatus(),
					serviceCase.getTitle(), serviceCase.getDescription(), serviceCase.getEquipmentDescription(),
					serviceCase.getEquipmentIdentifier(), Person.of(people.get(serviceCase.getReportedBy())),
					Person.of(people.get(serviceCase.getAssignedTo())), departments.get(serviceCase.getDepartmentId()),
					locations.get(serviceCase.getLocationId()), serviceCase.getNextAction(),
					serviceCase.getResolution(), serviceCase.getClosedAt(), serviceCase.getVersion(),
					serviceCase.getCreatedAt(), serviceCase.getUpdatedAt()));
		}
		return views;
	}

	private static Specification<ServiceCase> matching(CaseFilter filter, InstitutionAccess access) {
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (filter.status() != null) {
				predicates.add(builder.equal(root.get("status"), filter.status()));
			}
			if (filter.type() != null) {
				predicates.add(builder.equal(root.get("type"), filter.type()));
			}
			if (filter.category() != null) {
				predicates.add(builder.equal(root.get("category"), filter.category()));
			}
			if (filter.priority() != null) {
				predicates.add(builder.equal(root.get("priority"), filter.priority()));
			}
			if (filter.departmentId() != null) {
				predicates.add(builder.equal(root.get("departmentId"), filter.departmentId()));
			}
			if (filter.locationId() != null) {
				predicates.add(builder.equal(root.get("locationId"), filter.locationId()));
			}
			if (filter.mine()) {
				predicates.add(builder.equal(root.get("reportedBy"), access.membershipId()));
			}
			if (StringUtils.hasText(filter.search())) {
				String pattern = "%" + escapeLike(filter.search().strip().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(builder.or(builder.like(builder.lower(root.get("title")), pattern, '\\'),
						builder.like(builder.lower(root.get("caseNumber")), pattern, '\\')));
			}
			return builder.and(predicates.toArray(Predicate[]::new));
		};
	}

	/** Makes the characters that mean "anything" in a LIKE pattern match only themselves. */
	private static String escapeLike(String text) {
		return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	/**
	 * What to narrow a list of cases by. Every part is optional.
	 *
	 * @param mine only cases the caller reported
	 * @param search text to find in the title or the case number
	 */
	record CaseFilter(CaseStatus status, CaseType type, CaseCategory category, CasePriority priority,
			UUID departmentId, UUID locationId, boolean mine, String search) {
	}

	/** A person on a case, by their membership of the institution. */
	record Person(UUID membershipId, String displayName) {

		static Person of(MemberRef member) {
			return (member != null) ? new Person(member.membershipId(), member.displayName()) : null;
		}

	}

	/**
	 * A case as shown to someone who may see it.
	 *
	 * @param assignedTo the IT officer working on it, or {@code null} if nobody has taken it yet
	 */
	record CaseView(UUID id, String caseNumber, CaseType type, CaseCategory category, CasePriority priority,
			CaseStatus status, String title, String description, String equipmentDescription,
			String equipmentIdentifier, Person reportedBy, Person assignedTo, UnitRef department, UnitRef location,
			String nextAction, String resolution, Instant closedAt, long version, Instant createdAt,
			Instant updatedAt) {
	}

}
