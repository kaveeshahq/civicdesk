package com.civicdesk.correspondence;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.correspondence.LetterFileRepository.FileCount;
import com.civicdesk.servicedesk.CaseDirectory;
import com.civicdesk.servicedesk.CaseLetterEvent;
import com.civicdesk.servicedesk.CaseRef;
import com.civicdesk.servicedesk.CaseTimeline;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.InstitutionAccess;
import jakarta.persistence.criteria.Predicate;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Use cases for the correspondence register of the current institution.
 *
 * <p>Who may call what is decided before these methods run, by the permissions on the
 * controller. Everything that changes an entry also adds to its history, in the same
 * transaction, so the history can never disagree with the entry.
 */
@Service
class LetterService {

	static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "letterDate", "registerNumber");

	static final String HISTORY_SORT_FIELD = "occurredAt";

	private final LetterRepository letters;

	private final LetterActivityRepository activities;

	private final RegisterNumbers registerNumbers;

	private final LetterCaseLinkRepository links;

	private final LetterFileRepository files;

	private final MemberDirectory members;

	private final CaseDirectory cases;

	private final CaseTimeline caseTimeline;

	private final ZoneId timeZone;

	/** @param timeZone decides what "today" is when a date is checked against it */
	LetterService(LetterRepository letters, LetterActivityRepository activities, RegisterNumbers registerNumbers,
			LetterCaseLinkRepository links, LetterFileRepository files, MemberDirectory members, CaseDirectory cases,
			CaseTimeline caseTimeline, @Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.letters = letters;
		this.activities = activities;
		this.registerNumbers = registerNumbers;
		this.links = links;
		this.files = files;
		this.members = members;
		this.cases = cases;
		this.caseTimeline = caseTimeline;
		this.timeZone = ZoneId.of(timeZone);
	}

	/** Enters a letter in the register and gives it the next register number. */
	@Transactional
	LetterView record(LetterDirection direction, LetterDetails details, InstitutionAccess access) {
		Letter recorded = this.letters.saveAndFlush(Letter.record(this.registerNumbers.next(direction), direction,
				details, access.membershipId(), today()));
		this.activities.save(LetterActivity.recorded(recorded.getId(), access.membershipId()));
		return describe(recorded);
	}

	@Transactional(readOnly = true)
	LetterView get(UUID id) {
		return describe(load(id));
	}

	@Transactional(readOnly = true)
	Page<LetterView> search(LetterFilter filter, Pageable pageable) {
		for (Sort.Order order : pageable.getSort()) {
			if (!SORTABLE_FIELDS.contains(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. Sortable fields: " + String.join(", ", SORTABLE_FIELDS.stream().sorted().toList()) + ".");
			}
		}
		Page<Letter> page = this.letters.findAll(matching(filter), pageable);
		List<LetterView> views = describe(page.getContent());
		return page.map((letter) -> views.get(page.getContent().indexOf(letter)));
	}

	/**
	 * Corrects an entry, and writes what changed into its history. Sending the same details
	 * again changes nothing and records nothing.
	 * @param expectedVersion the version the caller last read
	 */
	@Transactional
	LetterView changeDetails(UUID id, long expectedVersion, LetterDetails details, InstitutionAccess access) {
		Letter letter = load(id);
		if (letter.getVersion() != expectedVersion) {
			throw new ConflictException("letter.stale-version",
					"The entry was changed after you loaded it. Reload it and apply your changes again.");
		}
		List<String> changes = letter.changeDetails(details, today());
		if (!changes.isEmpty()) {
			this.letters.saveAndFlush(letter);
			this.activities
				.save(LetterActivity.detailsChanged(letter.getId(), access.membershipId(), String.join("; ", changes)));
		}
		return describe(letter);
	}

	/**
	 * Records how and when an outgoing letter left. The first time, this is what marks the
	 * letter as sent, and every case it is linked to is told. After that it corrects what was
	 * recorded, and the cases are told of the correction.
	 */
	@Transactional
	LetterView dispatch(UUID id, LocalDate sentOn, DeliveryMethod method, InstitutionAccess access) {
		Letter letter = load(id);
		if (letter.getStatus() == LetterStatus.SENT) {
			List<String> changes = letter.correctDispatch(sentOn, method, today());
			if (!changes.isEmpty()) {
				this.letters.saveAndFlush(letter);
				this.activities.save(
						LetterActivity.detailsChanged(letter.getId(), access.membershipId(), String.join("; ", changes)));
				// The cases were told the old date, and what they were told cannot be altered.
				tellLinkedCases(letter, CaseLetterEvent.SENT, access,
						letter.described() + ". Correction: sent on " + sentOn + " (" + method + ").");
			}
			return describe(letter);
		}
		letter.send(sentOn, method, today());
		this.letters.saveAndFlush(letter);
		String how = "Sent on " + sentOn + " (" + method + ")";
		this.activities.save(LetterActivity.noted(letter.getId(), LetterActivityType.SENT, access.membershipId(), how));
		tellLinkedCases(letter, CaseLetterEvent.SENT, access, letter.described() + ". " + how + ".");
		return describe(letter);
	}

	/**
	 * Marks an entry as made by mistake. It stays in the register with the reason, and every
	 * case it is linked to is told.
	 */
	@Transactional
	LetterView withdraw(UUID id, String reason, InstitutionAccess access) {
		Letter letter = load(id);
		letter.withdraw(reason);
		this.letters.saveAndFlush(letter);
		this.activities.save(LetterActivity.noted(letter.getId(), LetterActivityType.WITHDRAWN, access.membershipId(),
				letter.getWithdrawnReason()));
		tellLinkedCases(letter, CaseLetterEvent.WITHDRAWN, access,
				letter.described() + ". Entered by mistake: " + letter.getWithdrawnReason());
		return describe(letter);
	}

	/**
	 * Says that a letter concerns a case. The case must be one the caller may see. Linking a
	 * letter that is already linked to the case changes nothing.
	 */
	@Transactional
	LetterView linkToCase(UUID id, UUID caseId, InstitutionAccess access) {
		Letter letter = load(id);
		letter.requireNotWithdrawn();
		CaseRef linked = this.cases.findVisibleTo(caseId, access)
			.orElseThrow(() -> new NotFoundException("case.not-found", "No case has the id " + caseId + "."));
		if (this.links.findByLetterIdAndCaseIdAndRemovedAtIsNull(letter.getId(), caseId).isEmpty()) {
			this.links.saveAndFlush(LetterCaseLink.between(letter.getId(), caseId, access.membershipId()));
			this.activities.save(LetterActivity.noted(letter.getId(), LetterActivityType.CASE_LINKED,
					access.membershipId(), linked.caseNumber() + ": " + linked.title()));
			this.caseTimeline.recordLetter(caseId, CaseLetterEvent.LINKED, access.membershipId(),
					letter.described() + ". " + letter.whereabouts() + ".");
		}
		return describe(letter);
	}

	/** Takes a link off again. The link stays on record as removed. */
	@Transactional
	LetterView unlinkFromCase(UUID id, UUID caseId, InstitutionAccess access) {
		Letter letter = load(id);
		letter.requireNotWithdrawn();
		LetterCaseLink link = this.links.findByLetterIdAndCaseIdAndRemovedAtIsNull(letter.getId(), caseId)
			.orElseThrow(() -> new NotFoundException("letter.case-not-linked",
					"This letter is not linked to the case " + caseId + "."));
		link.remove(access.membershipId(), Instant.now().truncatedTo(ChronoUnit.MICROS));
		this.links.saveAndFlush(link);
		CaseRef unlinked = this.cases.findByIds(List.of(caseId)).get(caseId);
		this.activities.save(LetterActivity.noted(letter.getId(), LetterActivityType.CASE_UNLINKED,
				access.membershipId(), unlinked.caseNumber() + ": " + unlinked.title()));
		this.caseTimeline.recordLetter(caseId, CaseLetterEvent.UNLINKED, access.membershipId(), letter.described());
		return describe(letter);
	}

	/**
	 * The letters linked to a case, for anyone who may see the case: the basic facts of each,
	 * oldest letter first. The register itself stays with those who keep it.
	 */
	@Transactional(readOnly = true)
	List<CaseLetter> lettersOfCase(UUID caseId, InstitutionAccess access) {
		this.cases.findVisibleTo(caseId, access)
			.orElseThrow(() -> new NotFoundException("case.not-found", "No case has the id " + caseId + "."));
		List<UUID> letterIds = this.links.findByCaseIdAndRemovedAtIsNull(caseId)
			.stream()
			.map(LetterCaseLink::getLetterId)
			.toList();
		return this.letters.findAllById(letterIds)
			.stream()
			.sorted(Comparator.comparing(Letter::getLetterDate).thenComparing(Letter::getRegisterNumber))
			.map((letter) -> new CaseLetter(letter.getId(), letter.getRegisterNumber(), letter.getDirection(),
					letter.getStatus(), letter.getReferenceNumber(), letter.getSubject(), letter.getLetterDate(),
					letter.getCorrespondent(), letter.getReceivedOn(), letter.getSentOn()))
			.toList();
	}

	private void tellLinkedCases(Letter letter, CaseLetterEvent event, InstitutionAccess access, String description) {
		for (LetterCaseLink link : this.links
			.findByLetterIdInAndRemovedAtIsNullOrderByCreatedAtAscIdAsc(List.of(letter.getId()))) {
			this.caseTimeline.recordLetter(link.getCaseId(), event, access.membershipId(), description);
		}
	}

	/** Everything that has happened to an entry, oldest first unless asked otherwise. */
	@Transactional(readOnly = true)
	Page<HistoryEntry> history(UUID id, Pageable pageable) {
		Letter letter = load(id);
		Sort.Direction direction = Sort.Direction.ASC;
		for (Sort.Order order : pageable.getSort()) {
			if (!HISTORY_SORT_FIELD.equals(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. A history is sorted by " + HISTORY_SORT_FIELD + " only.");
			}
			direction = order.getDirection();
		}
		// Entries written at the same instant keep the order they were written in.
		Page<LetterActivity> page = this.activities.findByLetterId(letter.getId(), PageRequest
			.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by(direction, HISTORY_SORT_FIELD, "id")));
		Map<UUID, MemberRef> people = this.members
			.findByIds(page.getContent().stream().map(LetterActivity::getActor).distinct().toList());
		return page.map((activity) -> new HistoryEntry(activity.getId(), activity.getType(),
				Person.of(people.get(activity.getActor())), activity.getOccurredAt(), activity.getNote()));
	}

	private LocalDate today() {
		return LocalDate.now(this.timeZone);
	}

	private Letter load(UUID id) {
		return this.letters.findById(id)
			.orElseThrow(() -> new NotFoundException("letter.not-found", "No letter has the id " + id + "."));
	}

	private LetterView describe(Letter letter) {
		return describe(List.of(letter)).get(0);
	}

	/**
	 * Gathers what is needed to show entries: the people's names, the cases each letter is
	 * linked to and how many files it has. Each is fetched once for the whole list.
	 */
	private List<LetterView> describe(List<Letter> found) {
		Map<UUID, MemberRef> people = this.members
			.findByIds(found.stream().map(Letter::getRecordedBy).distinct().toList());
		List<LetterCaseLink> current = this.links
			.findByLetterIdInAndRemovedAtIsNullOrderByCreatedAtAscIdAsc(found.stream().map(Letter::getId).toList());
		Map<UUID, CaseRef> linkedCases = this.cases
			.findByIds(current.stream().map(LetterCaseLink::getCaseId).distinct().toList());
		Map<UUID, Long> fileCounts = this.files.countCurrentByLetterIds(found.stream().map(Letter::getId).toList())
			.stream()
			.collect(Collectors.toMap(FileCount::getLetterId, FileCount::getFiles));
		return found.stream()
			.map((letter) -> new LetterView(letter.getId(), letter.getRegisterNumber(), letter.getDirection(),
					letter.getStatus(), letter.getReferenceNumber(), letter.getSubject(), letter.getLetterDate(),
					letter.getCorrespondent(), letter.getReceivedOn(), letter.getSentOn(), letter.getDeliveryMethod(),
					letter.getSummary(), letter.getWithdrawnReason(), Person.of(people.get(letter.getRecordedBy())),
					current.stream()
						.filter((link) -> link.getLetterId().equals(letter.getId()))
						.map((link) -> linkedCases.get(link.getCaseId()))
						.toList(),
					fileCounts.getOrDefault(letter.getId(), 0L), letter.getVersion(), letter.getCreatedAt(),
					letter.getUpdatedAt()))
			.toList();
	}

	private static Specification<Letter> matching(LetterFilter filter) {
		return (root, query, builder) -> {
			List<Predicate> predicates = new ArrayList<>();
			if (filter.direction() != null) {
				predicates.add(builder.equal(root.get("direction"), filter.direction()));
			}
			if (filter.status() != null) {
				predicates.add(builder.equal(root.get("status"), filter.status()));
			}
			if (filter.datedFrom() != null) {
				predicates.add(builder.greaterThanOrEqualTo(root.get("letterDate"), filter.datedFrom()));
			}
			if (filter.datedTo() != null) {
				predicates.add(builder.lessThanOrEqualTo(root.get("letterDate"), filter.datedTo()));
			}
			if (StringUtils.hasText(filter.search())) {
				String pattern = "%" + escapeLike(filter.search().strip().toLowerCase(Locale.ROOT)) + "%";
				predicates.add(builder.or(builder.like(builder.lower(root.get("subject")), pattern, '\\'),
						builder.like(builder.lower(root.get("referenceNumber")), pattern, '\\'),
						builder.like(builder.lower(root.get("registerNumber")), pattern, '\\'),
						builder.like(builder.lower(root.get("correspondent")), pattern, '\\')));
			}
			return builder.and(predicates.toArray(Predicate[]::new));
		};
	}

	/** Makes the characters that mean "anything" in a LIKE pattern match only themselves. */
	private static String escapeLike(String text) {
		return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	/**
	 * What to narrow the register by. Every part is optional.
	 *
	 * @param datedFrom only letters dated on or after this day
	 * @param datedTo only letters dated on or before this day
	 * @param search text to find in the subject, either number, or who the letter is from or to
	 */
	record LetterFilter(LetterDirection direction, LetterStatus status, LocalDate datedFrom, LocalDate datedTo,
			String search) {
	}

	/** A person, by their membership of the institution. */
	record Person(UUID membershipId, String displayName) {

		static Person of(MemberRef member) {
			return (member != null) ? new Person(member.membershipId(), member.displayName()) : null;
		}

	}

	/**
	 * An entry in the register as shown to someone who may see it.
	 *
	 * @param registerNumber CivicDesk's own entry number, such as {@code OUT-2026-0012}
	 * @param referenceNumber the official reference written on the letter
	 * @param correspondent who the letter is from (incoming) or to (outgoing)
	 * @param cases the cases the letter is linked to, in the order they were linked
	 * @param fileCount how many scanned copies the letter has, not counting withdrawn ones
	 */
	record LetterView(UUID id, String registerNumber, LetterDirection direction, LetterStatus status,
			String referenceNumber, String subject, LocalDate letterDate, String correspondent, LocalDate receivedOn,
			LocalDate sentOn, DeliveryMethod deliveryMethod, String summary, String withdrawnReason, Person recordedBy,
			List<CaseRef> cases, long fileCount, long version, Instant createdAt, Instant updatedAt) {
	}

	/**
	 * What someone who can see a case is shown of a letter linked to it: enough to know which
	 * letter it is and where it stands, and no more.
	 */
	record CaseLetter(UUID id, String registerNumber, LetterDirection direction, LetterStatus status,
			String referenceNumber, String subject, LocalDate letterDate, String correspondent, LocalDate receivedOn,
			LocalDate sentOn) {
	}

	/**
	 * One entry of a letter's history.
	 *
	 * @param note what changed, or the reason given; absent when the kind of entry says it all
	 */
	record HistoryEntry(UUID id, LetterActivityType type, Person actor, Instant occurredAt, String note) {
	}

}
