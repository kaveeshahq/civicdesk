package com.civicdesk.servicedesk;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.asset.AssetDirectory;
import com.civicdesk.asset.AssetRef;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Use cases for IT cases in the current institution.
 *
 * <p>Every method takes the caller's {@link InstitutionAccess}, because what a person may see
 * and do with a case depends on who they are within the institution. A case the caller may
 * not see is reported as not found, exactly as if it did not exist.
 *
 * <p>Everything that changes a case also adds an entry to its history, in the same
 * transaction, so the history can never disagree with the case.
 */
@Service
class CaseService {

	static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "updatedAt", "caseNumber", "status");

	static final String TIMELINE_SORT_FIELD = "occurredAt";

	private final ServiceCaseRepository cases;

	private final CaseHistory activities;

	private final CaseNumbers caseNumbers;

	private final MemberDirectory members;

	private final OrganizationDirectory organization;

	private final AssetDirectory assets;

	private final CaseNotices notices;

	CaseService(ServiceCaseRepository cases, CaseHistory activities, CaseNumbers caseNumbers,
			MemberDirectory members, OrganizationDirectory organization, AssetDirectory assets, CaseNotices notices) {
		this.notices = notices;
		this.cases = cases;
		this.activities = activities;
		this.caseNumbers = caseNumbers;
		this.members = members;
		this.organization = organization;
		this.assets = assets;
	}

	/**
	 * Reports a new case on behalf of the caller. If no department or location is given, the
	 * case is filed under the caller's own, since that is usually where the problem is. A case
	 * that names an asset describes it as the register does at this moment.
	 */
	@Transactional
	CaseView report(CaseType type, CaseDetails details, InstitutionAccess access) {
		CaseDetails filed = aboutItsAsset(details, null, access).filedUnder(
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
		this.notices.reported(reported, access);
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
		if (!access.may(Authorities.INSTITUTION_CASE_MANAGE) && !isOwnUntouchedCase(serviceCase, access)) {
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
		serviceCase.changeDetails(aboutItsAsset(details, serviceCase, access));
		this.cases.saveAndFlush(serviceCase);
		this.activities.save(CaseActivity.detailsChanged(serviceCase.getId(), access.membershipId()));
		return describe(serviceCase);
	}

	/**
	 * Moves a case to another stage.
	 *
	 * <p>IT staff move cases. The one thing anyone else may do is withdraw a case they
	 * reported, while nobody has started on it. A case waiting for approval is not moved from
	 * here at all: that decision belongs to whoever may approve (see {@link #decideApproval}).
	 * @param note anything worth recording about the move, such as a letter reference;
	 * required when cancelling
	 * @param resolution what was done; required when resolving or closing, unless already given
	 */
	@Transactional
	CaseView moveTo(UUID id, CaseStatus target, String note, String resolution, InstitutionAccess access) {
		ServiceCase serviceCase = loadVisible(id, access);
		boolean withdrawingOwnCase = target == CaseStatus.CANCELLED && isOwnUntouchedCase(serviceCase, access);
		if (!access.may(Authorities.INSTITUTION_CASE_MANAGE) && !withdrawingOwnCase) {
			throw new ForbiddenException("case.change-not-allowed",
					"Only IT staff can move a case to another stage. You can withdraw a case you reported until"
							+ " they have started on it.");
		}
		if (serviceCase.getStatus() == CaseStatus.AWAITING_APPROVAL) {
			throw new ConflictException("case.awaiting-approval",
					"This case is waiting for an approval decision and cannot be moved until that is made.");
		}
		if (target == CaseStatus.CANCELLED && !StringUtils.hasText(note)) {
			throw new ConflictException("case.reason-required", "Say why the case is being cancelled.");
		}
		// Whoever first takes a case out of the queue becomes responsible for it, unless
		// someone was already given it.
		if (serviceCase.getStatus() == CaseStatus.REPORTED && serviceCase.getAssignedTo() == null
				&& target != CaseStatus.CANCELLED) {
			assign(serviceCase, access.membershipId(), access);
		}
		move(serviceCase, target, note, resolution, access);
		return describe(serviceCase);
	}

	/**
	 * Decides a case that is waiting for approval. Approving sends it on to be repaired.
	 * Refusing ends the work: equipment that was sent away goes back unrepaired, and equipment
	 * that never left has its case closed.
	 * @param note the reason; required when refusing, and kept as the case's resolution if
	 * the refusal closes it
	 */
	@Transactional
	CaseView decideApproval(UUID id, boolean approved, String note, InstitutionAccess access) {
		ServiceCase serviceCase = loadVisible(id, access);
		if (!access.may(Authorities.INSTITUTION_CASE_APPROVE)) {
			throw new ForbiddenException("case.approval-not-allowed", "You are not allowed to decide approvals.");
		}
		if (serviceCase.getStatus() != CaseStatus.AWAITING_APPROVAL) {
			throw new ConflictException("case.not-awaiting-approval",
					"This case is " + serviceCase.getStatus() + ", not waiting for approval.");
		}
		if (approved) {
			move(serviceCase, CaseStatus.REPAIRING, note, null, access);
		}
		else {
			if (!StringUtils.hasText(note)) {
				throw new ConflictException("case.reason-required", "Say why the approval is refused.");
			}
			CaseStatus outcome = wasDispatched(serviceCase) ? CaseStatus.RETURNED : CaseStatus.CLOSED;
			move(serviceCase, outcome, note, "Approval refused: " + note.strip(), access);
		}
		return describe(serviceCase);
	}

	/**
	 * Gives a case to an IT officer, or takes it away from whoever has it.
	 * @param membershipId the officer's membership, or {@code null} to leave the case unassigned
	 */
	@Transactional
	CaseView assign(UUID id, UUID membershipId, InstitutionAccess access) {
		ServiceCase serviceCase = loadVisible(id, access);
		if (!access.may(Authorities.INSTITUTION_CASE_MANAGE)) {
			throw new ForbiddenException("case.change-not-allowed", "Only IT staff can assign cases.");
		}
		if (membershipId != null && !membershipId.equals(serviceCase.getAssignedTo())) {
			MemberRef assignee = this.members.find(membershipId)
				.orElseThrow(() -> new NotFoundException("membership.not-found",
						"No member has the id " + membershipId + "."));
			// A case can only be given to someone who is working here now and may work on cases.
			if (!assignee.active() || !assignee.may(Authorities.INSTITUTION_CASE_MANAGE)) {
				throw new ConflictException("case.assignee-not-eligible",
						assignee.displayName() + " cannot be given cases. Choose an active member of IT staff.");
			}
		}
		assign(serviceCase, membershipId, access);
		return describe(serviceCase);
	}

	/**
	 * Says what has to happen next on a case, so anyone looking at it knows what it is waiting
	 * for. For IT staff, since they are the ones doing the work.
	 * @param nextAction a few words, or {@code null} or blank to clear it
	 */
	@Transactional
	CaseView changeNextAction(UUID id, String nextAction, InstitutionAccess access) {
		ServiceCase serviceCase = loadVisible(id, access);
		if (!access.may(Authorities.INSTITUTION_CASE_MANAGE)) {
			throw new ForbiddenException("case.change-not-allowed", "Only IT staff can set a case's next action.");
		}
		if (serviceCase.changeNextAction(nextAction)) {
			this.cases.saveAndFlush(serviceCase);
			this.activities.save(CaseActivity.nextActionChanged(serviceCase.getId(), access.membershipId(),
					serviceCase.getNextAction()));
		}
		return describe(serviceCase);
	}

	/**
	 * Adds a comment to a case. Anyone who can see the case may comment on it, at any stage,
	 * including after it is finished: a comment changes nothing about the case itself.
	 */
	@Transactional
	TimelineEntry comment(UUID id, String text, InstitutionAccess access) {
		ServiceCase serviceCase = loadVisible(id, access);
		CaseActivity added = this.activities
			.save(CaseActivity.commented(serviceCase.getId(), access.membershipId(), text));
		this.notices.commented(serviceCase, text, access);
		return describeTimeline(List.of(added)).get(0);
	}

	/**
	 * Everything that has happened to a case, oldest first unless asked otherwise. Whoever can
	 * see the case sees all of it.
	 */
	@Transactional(readOnly = true)
	Page<TimelineEntry> timeline(UUID id, InstitutionAccess access, Pageable pageable) {
		ServiceCase serviceCase = loadVisible(id, access);
		Sort.Direction direction = Sort.Direction.ASC;
		for (Sort.Order order : pageable.getSort()) {
			if (!TIMELINE_SORT_FIELD.equals(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. A timeline is sorted by " + TIMELINE_SORT_FIELD + " only.");
			}
			direction = order.getDirection();
		}
		// Entries written at the same instant keep the order they were written in.
		Page<CaseActivity> page = this.activities.findByCaseId(serviceCase.getId(), PageRequest
			.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(direction, TIMELINE_SORT_FIELD, "id")));
		List<TimelineEntry> entries = describeTimeline(page.getContent());
		return page.map((activity) -> entries.get(page.getContent().indexOf(activity)));
	}

	/** Turns history entries into what is shown, looking the people's names up once. */
	private List<TimelineEntry> describeTimeline(List<CaseActivity> found) {
		Map<UUID, MemberRef> people = this.members.findByIds(found.stream()
			.flatMap((activity) -> Stream.of(activity.getActor(), activity.getFromAssignee(), activity.getToAssignee()))
			.filter(Objects::nonNull)
			.distinct()
			.toList());
		return found.stream()
			.map((activity) -> new TimelineEntry(activity.getId(), activity.getType(),
					Person.of(people.get(activity.getActor())), activity.getOccurredAt(), activity.getFromStatus(),
					activity.getToStatus(), Person.of(people.get(activity.getFromAssignee())),
					Person.of(people.get(activity.getToAssignee())), activity.getNote()))
			.toList();
	}

	/**
	 * Moves a case on because its equipment moved, when that is the case's next step anyway.
	 * Nothing is refused here: if the case is not at the point where this move could be made
	 * by hand, or the member is not someone who moves cases, the case is left where it is.
	 * @param note says what the case followed, for its timeline
	 * @return whether the case moved
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	boolean followEquipment(UUID caseId, CaseStatus target, String note, InstitutionAccess access) {
		ServiceCase serviceCase = this.cases.findById(caseId)
			.orElseThrow(() -> new NotFoundException("case.not-found", "No case has the id " + caseId + "."));
		if (!access.may(Authorities.INSTITUTION_CASE_MANAGE)
				|| serviceCase.getStatus() == CaseStatus.AWAITING_APPROVAL) {
			return false;
		}
		if (!CaseWorkflow.next(serviceCase.getType(), serviceCase.getStatus(), wasDispatched(serviceCase))
			.contains(target)) {
			return false;
		}
		// The transfer tells whoever works on the case itself.
		move(serviceCase, target, note, null, false, access);
		return true;
	}

	private void assign(ServiceCase serviceCase, UUID membershipId, InstitutionAccess access) {
		if (Objects.equals(membershipId, serviceCase.getAssignedTo())) {
			return;
		}
		UUID previous = serviceCase.assignTo(membershipId);
		this.cases.saveAndFlush(serviceCase);
		this.activities.save(CaseActivity.assigned(serviceCase.getId(), access.membershipId(), previous, membershipId));
		this.notices.assigned(serviceCase, membershipId, access);
	}

	private void move(ServiceCase serviceCase, CaseStatus target, String note, String resolution,
			InstitutionAccess access) {
		move(serviceCase, target, note, resolution, true, access);
	}

	private void move(ServiceCase serviceCase, CaseStatus target, String note, String resolution,
			boolean tellAssignee, InstitutionAccess access) {
		CaseStatus previous = serviceCase.moveTo(target, wasDispatched(serviceCase), resolution,
				Instant.now().truncatedTo(ChronoUnit.MICROS));
		this.cases.saveAndFlush(serviceCase);
		// When a case is resolved or closed without a separate note, the account of what was
		// done is the note, so the history shows it even if the case is later taken up again.
		String recorded = StringUtils.hasText(note) ? note : resolution;
		this.activities.save(CaseActivity.statusChanged(serviceCase.getId(), access.membershipId(), previous, target,
				recorded));
		this.notices.moved(serviceCase, target, recorded, tellAssignee, access);
	}

	/**
	 * What a case says about its equipment when it names an asset: the register's own
	 * description and number, copied as they stand now, whatever was typed. The copy is not
	 * kept up to date: a case goes on saying what was true when the asset was named.
	 *
	 * <p>The asset must be one the caller may name and that is still in the register's care.
	 * An asset the case already names is left as it is, so correcting a case never fails
	 * because its asset has since been disposed of.
	 * @param current the case being corrected, or {@code null} for a new one
	 */
	private CaseDetails aboutItsAsset(CaseDetails details, ServiceCase current, InstitutionAccess access) {
		if (details.assetId() == null) {
			return details;
		}
		if (current != null && details.assetId().equals(current.getAssetId())) {
			return details.about(current.getEquipmentDescription(), current.getEquipmentIdentifier(),
					current.getAssetId());
		}
		AssetRef asset = this.assets.requireUsable(details.assetId(), access);
		return details.about(asset.description(), asset.identifier(), asset.id());
	}

	/** Whether the equipment has been sent away at any point in the life of the case. */
	private boolean wasDispatched(ServiceCase serviceCase) {
		return this.activities.existsByCaseIdAndToStatus(serviceCase.getId(), CaseStatus.DISPATCHED);
	}

	private static boolean isOwnUntouchedCase(ServiceCase serviceCase, InstitutionAccess access) {
		return access.membershipId().equals(serviceCase.getReportedBy())
				&& serviceCase.getStatus() == CaseStatus.REPORTED;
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
	 * Gathers what is needed to show cases: the names of the people involved, the departments
	 * and locations, and which stages each case could move to next. Each is fetched once for
	 * the whole list.
	 */
	private List<CaseView> describe(List<ServiceCase> found) {
		List<UUID> caseIds = found.stream().map(ServiceCase::getId).toList();
		Map<UUID, MemberRef> people = this.members.findByIds(found.stream()
			.flatMap((serviceCase) -> Stream.of(serviceCase.getReportedBy(), serviceCase.getAssignedTo()))
			.filter(Objects::nonNull)
			.distinct()
			.toList());
		Map<UUID, UnitRef> departments = this.organization
			.findDepartments(found.stream().map(ServiceCase::getDepartmentId).filter(Objects::nonNull).toList());
		Map<UUID, UnitRef> locations = this.organization
			.findLocations(found.stream().map(ServiceCase::getLocationId).filter(Objects::nonNull).toList());
		Map<UUID, AssetRef> named = this.assets
			.findByIds(found.stream().map(ServiceCase::getAssetId).filter(Objects::nonNull).distinct().toList());
		Set<UUID> dispatched = new HashSet<>(
				this.activities.findCaseIdsEverMovedTo(caseIds, CaseStatus.DISPATCHED));

		List<CaseView> views = new ArrayList<>();
		for (ServiceCase serviceCase : found) {
			List<CaseStatus> nextStatuses = CaseWorkflow
				.next(serviceCase.getType(), serviceCase.getStatus(), dispatched.contains(serviceCase.getId()))
				.stream()
				.sorted()
				.toList();
			views.add(new CaseView(serviceCase.getId(), serviceCase.getCaseNumber(), serviceCase.getType(),
					serviceCase.getCategory(), serviceCase.getPriority(), serviceCase.getStatus(), nextStatuses,
					serviceCase.getTitle(), serviceCase.getDescription(), serviceCase.getEquipmentDescription(),
					serviceCase.getEquipmentIdentifier(), AssetLink.of(
							(serviceCase.getAssetId() != null) ? named.get(serviceCase.getAssetId()) : null),
					Person.of(people.get(serviceCase.getReportedBy())),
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
			if (filter.assignedTo() != null) {
				predicates.add(builder.equal(root.get("assignedTo"), filter.assignedTo()));
			}
			if (filter.unassigned()) {
				predicates.add(builder.isNull(root.get("assignedTo")));
			}
			if (filter.assetId() != null) {
				predicates.add(builder.equal(root.get("assetId"), filter.assetId()));
			}
			if (filter.mine()) {
				predicates.add(builder.equal(root.get("reportedBy"), access.membershipId()));
			}
			if (filter.open()) {
				predicates.add(builder.not(root.get("status").in(CaseStatus.CLOSED, CaseStatus.CANCELLED)));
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
	 * @param assignedTo only cases given to this member
	 * @param unassigned only cases nobody has been given yet
	 * @param mine only cases the caller reported
	 * @param open only cases that are not finished: neither closed nor cancelled
	 * @param assetId only cases that name this asset
	 * @param search text to find in the title or the case number
	 */
	record CaseFilter(CaseStatus status, CaseType type, CaseCategory category, CasePriority priority,
			UUID departmentId, UUID locationId, UUID assignedTo, boolean unassigned, boolean mine, boolean open,
			UUID assetId, String search) {
	}

	/**
	 * The asset a case is about, named briefly.
	 *
	 * @param assetNumber what the register calls it, such as {@code AST-0042}
	 */
	record AssetLink(UUID id, String assetNumber) {

		static AssetLink of(AssetRef asset) {
			return (asset != null) ? new AssetLink(asset.id(), asset.assetNumber()) : null;
		}

	}

	/** A person on a case, by their membership of the institution. */
	record Person(UUID membershipId, String displayName) {

		static Person of(MemberRef member) {
			return (member != null) ? new Person(member.membershipId(), member.displayName()) : null;
		}

	}

	/**
	 * One entry of a case's timeline. Which parts are filled in depends on the kind of entry.
	 *
	 * @param actor who did it
	 * @param fromStatus the stage the case left, for a move
	 * @param toStatus the stage the case reached, for a move or the report
	 * @param fromAssignee who had the case before, for an assignment
	 * @param toAssignee who was given the case, for an assignment
	 * @param note the comment itself, what was written about a move, or the new next action
	 */
	record TimelineEntry(UUID id, CaseActivityType type, Person actor, Instant occurredAt, CaseStatus fromStatus,
			CaseStatus toStatus, Person fromAssignee, Person toAssignee, String note) {
	}

	/**
	 * A case as shown to someone who may see it.
	 *
	 * @param nextStatuses the stages the case could move to from here; empty once it is finished
	 * @param equipmentDescription the equipment concerned, in words; for a case that names an
	 * asset, what the register said of it when it was named
	 * @param asset the asset in the register the case is about, if it names one
	 * @param assignedTo the IT officer working on it, or {@code null} if nobody has taken it yet
	 */
	record CaseView(UUID id, String caseNumber, CaseType type, CaseCategory category, CasePriority priority,
			CaseStatus status, List<CaseStatus> nextStatuses, String title, String description,
			String equipmentDescription, String equipmentIdentifier, AssetLink asset, Person reportedBy,
			Person assignedTo,
			UnitRef department, UnitRef location, String nextAction, String resolution, Instant closedAt,
			long version, Instant createdAt, Instant updatedAt) {
	}

}
