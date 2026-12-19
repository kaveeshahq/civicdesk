package com.civicdesk.correspondence;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.tenancy.InstitutionScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * A letter's entry in the correspondence register. All rules about what the entry must
 * contain, and when it may change, live in this class.
 *
 * <p>The entry describes a letter; it is not the letter. People are referred to by their
 * membership of the institution, so an entry can only point at members of its own institution.
 */
@Entity
@Table(name = "letter")
class Letter extends InstitutionScopedEntity {

	@Column(name = "register_number", updatable = false, nullable = false, length = 20)
	private String registerNumber;

	@Enumerated(EnumType.STRING)
	@Column(name = "direction", updatable = false, nullable = false, length = 10)
	private LetterDirection direction;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private LetterStatus status;

	@Column(name = "reference_number", length = 100)
	private String referenceNumber;

	@Column(name = "subject", nullable = false, length = 300)
	private String subject;

	@Column(name = "letter_date", nullable = false)
	private LocalDate letterDate;

	@Column(name = "correspondent", nullable = false, length = 200)
	private String correspondent;

	@Column(name = "received_on")
	private LocalDate receivedOn;

	@Column(name = "sent_on")
	private LocalDate sentOn;

	@Enumerated(EnumType.STRING)
	@Column(name = "delivery_method", length = 20)
	private DeliveryMethod deliveryMethod;

	@Column(name = "summary", length = 2000)
	private String summary;

	@Column(name = "withdrawn_reason", length = 500)
	private String withdrawnReason;

	@Column(name = "recorded_by", updatable = false, nullable = false)
	private UUID recordedBy;

	protected Letter() {
	}

	/**
	 * Enters a letter in the register. An incoming letter starts as
	 * {@link LetterStatus#RECEIVED}, an outgoing one as {@link LetterStatus#PREPARED}.
	 * @param today the current date where the institution is
	 */
	static Letter record(String registerNumber, LetterDirection direction, LetterDetails details, UUID recordedBy,
			LocalDate today) {
		Letter letter = new Letter();
		letter.registerNumber = registerNumber;
		letter.direction = direction;
		letter.status = (direction == LetterDirection.INCOMING) ? LetterStatus.RECEIVED : LetterStatus.PREPARED;
		letter.recordedBy = recordedBy;
		letter.check(details, today);
		letter.apply(details);
		return letter;
	}

	/**
	 * Corrects the entry. Not possible once the entry is withdrawn.
	 * @return what changed, one line per detail, in words fit for the entry's history; empty
	 * if the new details are the same as the old
	 */
	List<String> changeDetails(LetterDetails details, LocalDate today) {
		requireNotWithdrawn();
		check(details, today);
		if (this.sentOn != null) {
			requireNotSentBeforeDated(details.letterDate(), this.sentOn);
		}
		List<String> changes = differencesFrom(details);
		apply(details);
		return changes;
	}

	/**
	 * Marks an outgoing letter as sent.
	 * @param sentOn the day it left
	 * @param method how it left
	 */
	void send(LocalDate sentOn, DeliveryMethod method, LocalDate today) {
		requireNotWithdrawn();
		if (this.direction != LetterDirection.OUTGOING) {
			throw new ConflictException("letter.not-outgoing",
					"Only an outgoing letter is sent. This one was received.");
		}
		if (this.status != LetterStatus.PREPARED) {
			throw new ConflictException("letter.already-sent", "This letter has already been marked as sent.");
		}
		checkDispatch(sentOn, today);
		this.sentOn = sentOn;
		this.deliveryMethod = method;
		this.status = LetterStatus.SENT;
	}

	/**
	 * Corrects how and when a letter that was already sent left.
	 * @return what changed, in words fit for the entry's history; empty if nothing did
	 */
	List<String> correctDispatch(LocalDate sentOn, DeliveryMethod method, LocalDate today) {
		if (this.status != LetterStatus.SENT) {
			throw new ConflictException("letter.not-sent", "Only a letter that was sent has dispatch details.");
		}
		checkDispatch(sentOn, today);
		List<String> changes = new ArrayList<>();
		describe(changes, "Sent on", this.sentOn, sentOn);
		describe(changes, "Delivery method", this.deliveryMethod, method);
		this.sentOn = sentOn;
		this.deliveryMethod = method;
		return changes;
	}

	private void checkDispatch(LocalDate sentOn, LocalDate today) {
		if (sentOn.isAfter(today)) {
			throw new InvalidRequestException("letter.date-in-future", "A letter cannot have been sent in the future.");
		}
		requireNotSentBeforeDated(this.letterDate, sentOn);
	}

	private static void requireNotSentBeforeDated(LocalDate letterDate, LocalDate sentOn) {
		if (sentOn.isBefore(letterDate)) {
			throw new ConflictException("letter.sent-before-dated", "The letter is dated " + letterDate
					+ " and sent on " + sentOn + ". A letter cannot leave before its own date; correct whichever is wrong.");
		}
	}

	/**
	 * Marks the entry as made by mistake. It stays in the register, and nothing more can be
	 * done to it.
	 */
	void withdraw(String reason) {
		requireNotWithdrawn();
		if (reason == null || reason.isBlank()) {
			throw new IllegalArgumentException("Withdrawing an entry needs a reason.");
		}
		this.status = LetterStatus.WITHDRAWN;
		this.withdrawnReason = reason.strip();
	}

	void requireNotWithdrawn() {
		if (this.status == LetterStatus.WITHDRAWN) {
			throw new ConflictException("letter.withdrawn",
					"This entry was withdrawn and can no longer be changed.");
		}
	}

	/** The letter in a few words, for people who see it mentioned elsewhere. */
	String described() {
		return this.registerNumber + ((this.referenceNumber != null) ? " (" + this.referenceNumber + ")" : "") + ": "
				+ this.subject;
	}

	/** Where the letter stands, with the date that matters. */
	String whereabouts() {
		return switch (this.status) {
			case RECEIVED -> "Received on " + this.receivedOn;
			case PREPARED -> "Being prepared";
			case SENT -> "Sent on " + this.sentOn;
			case WITHDRAWN -> "Withdrawn";
		};
	}

	/** What each kind of letter must and must not say. */
	private void check(LetterDetails details, LocalDate today) {
		if (this.direction == LetterDirection.OUTGOING) {
			if (details.referenceNumber() == null) {
				throw new InvalidRequestException("letter.reference-required",
						"An outgoing letter needs the reference number written on it.");
			}
			if (details.receivedOn() != null || details.deliveryMethod() != null) {
				throw new InvalidRequestException("letter.incoming-only-detail",
						"Only an incoming letter has a received date and a way it arrived. How and when an"
								+ " outgoing letter left is recorded when it is sent.");
			}
			return;
		}
		if (details.receivedOn() == null) {
			throw new InvalidRequestException("letter.received-date-required",
					"An incoming letter needs the date it was received.");
		}
		// A letter being prepared may be dated ahead. One that has arrived cannot be.
		if (details.letterDate().isAfter(today) || details.receivedOn().isAfter(today)) {
			throw new InvalidRequestException("letter.date-in-future",
					"An incoming letter cannot be dated or received in the future.");
		}
	}

	private List<String> differencesFrom(LetterDetails details) {
		List<String> changes = new ArrayList<>();
		describe(changes, "Reference number", this.referenceNumber, details.referenceNumber());
		describe(changes, "Subject", this.subject, details.subject());
		describe(changes, "Letter date", this.letterDate, details.letterDate());
		describe(changes, (this.direction == LetterDirection.INCOMING) ? "From" : "To", this.correspondent,
				details.correspondent());
		describe(changes, "Received on", this.receivedOn, details.receivedOn());
		describe(changes, "Delivery method", this.deliveryMethod, details.deliveryMethod());
		if (!Objects.equals(this.summary, details.summary())) {
			// Too long to quote twice; the entry itself shows the new one.
			changes.add("Summary changed");
		}
		return changes;
	}

	private static void describe(List<String> changes, String label, Object before, Object after) {
		if (!Objects.equals(before, after)) {
			changes.add(label + ": " + shown(before) + " → " + shown(after));
		}
	}

	private static String shown(Object value) {
		return (value != null) ? value.toString() : "(none)";
	}

	private void apply(LetterDetails details) {
		this.referenceNumber = details.referenceNumber();
		this.subject = details.subject();
		this.letterDate = details.letterDate();
		this.correspondent = details.correspondent();
		this.receivedOn = details.receivedOn();
		// For an outgoing letter this is set when it is sent, not here.
		if (this.direction == LetterDirection.INCOMING) {
			this.deliveryMethod = details.deliveryMethod();
		}
		this.summary = details.summary();
	}

	String getRegisterNumber() {
		return this.registerNumber;
	}

	LetterDirection getDirection() {
		return this.direction;
	}

	LetterStatus getStatus() {
		return this.status;
	}

	String getReferenceNumber() {
		return this.referenceNumber;
	}

	String getSubject() {
		return this.subject;
	}

	LocalDate getLetterDate() {
		return this.letterDate;
	}

	String getCorrespondent() {
		return this.correspondent;
	}

	LocalDate getReceivedOn() {
		return this.receivedOn;
	}

	LocalDate getSentOn() {
		return this.sentOn;
	}

	DeliveryMethod getDeliveryMethod() {
		return this.deliveryMethod;
	}

	String getSummary() {
		return this.summary;
	}

	String getWithdrawnReason() {
		return this.withdrawnReason;
	}

	UUID getRecordedBy() {
		return this.recordedBy;
	}

}
