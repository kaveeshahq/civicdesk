package com.civicdesk.correspondence;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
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

	private final MemberDirectory members;

	private final ZoneId timeZone;

	/** @param timeZone decides what "today" is when a date is checked against it */
	LetterService(LetterRepository letters, LetterActivityRepository activities, RegisterNumbers registerNumbers,
			MemberDirectory members, @Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.letters = letters;
		this.activities = activities;
		this.registerNumbers = registerNumbers;
		this.members = members;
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

	/** Gathers what is needed to show entries. The people's names are fetched once for the whole list. */
	private List<LetterView> describe(List<Letter> found) {
		Map<UUID, MemberRef> people = this.members
			.findByIds(found.stream().map(Letter::getRecordedBy).distinct().toList());
		return found.stream()
			.map((letter) -> new LetterView(letter.getId(), letter.getRegisterNumber(), letter.getDirection(),
					letter.getStatus(), letter.getReferenceNumber(), letter.getSubject(), letter.getLetterDate(),
					letter.getCorrespondent(), letter.getReceivedOn(), letter.getSentOn(), letter.getDeliveryMethod(),
					letter.getSummary(), letter.getWithdrawnReason(), Person.of(people.get(letter.getRecordedBy())),
					letter.getVersion(), letter.getCreatedAt(), letter.getUpdatedAt()))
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
	 */
	record LetterView(UUID id, String registerNumber, LetterDirection direction, LetterStatus status,
			String referenceNumber, String subject, LocalDate letterDate, String correspondent, LocalDate receivedOn,
			LocalDate sentOn, DeliveryMethod deliveryMethod, String summary, String withdrawnReason, Person recordedBy,
			long version, Instant createdAt, Instant updatedAt) {
	}

	/**
	 * One entry of a letter's history.
	 *
	 * @param note what changed, or the reason given; absent when the kind of entry says it all
	 */
	record HistoryEntry(UUID id, LetterActivityType type, Person actor, Instant occurredAt, String note) {
	}

}
