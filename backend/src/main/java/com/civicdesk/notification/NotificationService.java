package com.civicdesk.notification;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.shared.error.InvalidRequestException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes notifications into inboxes, and lets each member read their own.
 *
 * <p>Nothing here decides who should hear of what; the module a record belongs to does. What
 * is decided here is the same for every notice: nobody is told of their own doing, only
 * working members are told, and a member reaches no inbox but their own.
 */
@Service
class NotificationService implements Notifier {

	static final String SORT_FIELD = "occurredAt";

	private final NotificationRepository notifications;

	private final MemberDirectory members;

	NotificationService(NotificationRepository notifications, MemberDirectory members) {
		this.notifications = notifications;
		this.members = members;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void tell(Notice notice, Collection<UUID> recipients, UUID actor) {
		if (notice.kind().isReminder()) {
			throw new IllegalArgumentException(notice.kind() + " is a reminder, and those are sent by the daily round");
		}
		Objects.requireNonNull(actor, "actor");
		deliver(notice, recipients, Set.of(actor), actor, now());
	}

	/**
	 * Reminds the given members, leaving out whoever was reminded of the same thing about the
	 * same record after {@code since}.
	 * @param asOf the moment the reminder is held to be given at
	 * @return how many were reminded
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	int remind(Notice notice, Collection<UUID> recipients, Instant asOf, Duration repeatAfter) {
		if (!notice.kind().isReminder()) {
			throw new IllegalArgumentException(notice.kind() + " is not a reminder");
		}
		Instant since = asOf.minus(repeatAfter);
		Set<UUID> toldLately = (notice.partId() != null)
				? this.notifications.findRecipientsToldOfPartSince(notice.subjectId(), notice.partId(), notice.kind(),
						since)
				: this.notifications.findRecipientsToldSince(notice.subjectId(), notice.kind(), since);
		return deliver(notice, recipients, toldLately, null, asOf);
	}

	private int deliver(Notice notice, Collection<UUID> recipients, Set<UUID> leftOut, UUID actor, Instant when) {
		Set<UUID> chosen = new LinkedHashSet<>();
		for (UUID recipient : recipients) {
			if (recipient != null && !leftOut.contains(recipient)) {
				chosen.add(recipient);
			}
		}
		if (chosen.isEmpty()) {
			return 0;
		}
		Map<UUID, MemberRef> known = this.members.findByIds(chosen);
		int told = 0;
		for (UUID recipient : chosen) {
			MemberRef member = known.get(recipient);
			// Somebody who has left, or was suspended, would only find a pile of old news on
			// coming back.
			if (member != null && member.active()) {
				this.notifications.save(Notification.of(notice, recipient, actor, when));
				told++;
			}
		}
		return told;
	}

	/**
	 * The reader's own inbox, newest first.
	 * @param read {@code true} for what they have read, {@code false} for what they have not,
	 * {@code null} for everything
	 */
	@Transactional(readOnly = true)
	Page<NotificationView> inbox(Boolean read, Pageable pageable, InstitutionAccess access) {
		Sort.Direction direction = Sort.Direction.DESC;
		for (Sort.Order order : pageable.getSort()) {
			if (!SORT_FIELD.equals(order.getProperty())) {
				throw new InvalidRequestException("request.invalid-sort", "Cannot sort by '" + order.getProperty()
						+ "'. Notifications are sorted by " + SORT_FIELD + " only.");
			}
			direction = order.getDirection();
		}
		// Notices written at the same instant keep the order they were written in.
		Pageable sorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
				Sort.by(direction, SORT_FIELD, "id"));
		UUID me = access.membershipId();
		Page<Notification> page;
		if (read == null) {
			page = this.notifications.findByRecipient(me, sorted);
		}
		else {
			page = read ? this.notifications.findByRecipientAndReadAtIsNotNull(me, sorted)
					: this.notifications.findByRecipientAndReadAtIsNull(me, sorted);
		}
		List<NotificationView> views = describe(page.getContent());
		return page.map((notification) -> views.get(page.getContent().indexOf(notification)));
	}

	@Transactional(readOnly = true)
	long unread(InstitutionAccess access) {
		return this.notifications.countByRecipientAndReadAtIsNull(access.membershipId());
	}

	/** Marks one of the reader's notifications as read. Doing it again changes nothing. */
	@Transactional
	NotificationView markRead(UUID id, InstitutionAccess access) {
		// Somebody else's notification is reported exactly like one that does not exist.
		Notification notification = this.notifications.findByIdAndRecipient(id, access.membershipId())
			.orElseThrow(() -> new NotFoundException("notification.not-found",
					"You have no notification with the id " + id + "."));
		notification.read(now());
		this.notifications.saveAndFlush(notification);
		return describe(List.of(notification)).get(0);
	}

	/** @return how many were unread until now */
	@Transactional
	int markAllRead(InstitutionAccess access) {
		return this.notifications.markAllRead(access.membershipId(), now());
	}

	private List<NotificationView> describe(List<Notification> found) {
		Map<UUID, MemberRef> people = this.members
			.findByIds(found.stream().map(Notification::getActor).filter(Objects::nonNull).distinct().toList());
		return found.stream()
			.map((notification) -> new NotificationView(notification.getId(), notification.getKind(),
					notification.getKind().isReminder(),
					new Subject(notification.getSubjectType(), notification.getSubjectId(),
							notification.getSubjectReference(), notification.getSubjectPartId()),
					notification.getMessage(), Person.of(people.get(notification.getActor())),
					notification.getOccurredAt(), notification.getReadAt() != null, notification.getReadAt()))
			.toList();
	}

	static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

	/**
	 * A notification as its reader sees it.
	 *
	 * @param reminder whether it says that something is waiting, not that something happened
	 * @param subject the record it is about
	 * @param actor whoever did what it tells of; absent for a reminder
	 * @param read whether the reader has marked it as read
	 */
	record NotificationView(UUID id, NotificationKind kind, boolean reminder, Subject subject, String message,
			Person actor, Instant occurredAt, boolean read, Instant readAt) {
	}

	/**
	 * The record a notification is about.
	 *
	 * @param reference the record as people quote it, such as {@code PR-2026-0003}
	 * @param partId the part of the record it is about, such as one corrective action of a
	 * problem; absent when it is about the record as a whole
	 */
	record Subject(NotificationSubject type, UUID id, String reference, UUID partId) {
	}

	/** A member, as named on a notification. */
	record Person(UUID membershipId, String displayName) {

		static Person of(MemberRef member) {
			return (member != null) ? new Person(member.membershipId(), member.displayName()) : null;
		}

	}

}
