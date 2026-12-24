package com.civicdesk.notification;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every query here names the recipient: the institution is kept apart automatically, but one
 * member's inbox is kept from another's only by asking for it by its owner.
 */
@Transactional(readOnly = true)
interface NotificationRepository extends JpaRepository<Notification, UUID> {

	Page<Notification> findByRecipient(UUID recipient, Pageable pageable);

	Page<Notification> findByRecipientAndReadAtIsNull(UUID recipient, Pageable pageable);

	Page<Notification> findByRecipientAndReadAtIsNotNull(UUID recipient, Pageable pageable);

	Optional<Notification> findByIdAndRecipient(UUID id, UUID recipient);

	long countByRecipientAndReadAtIsNull(UUID recipient);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Transactional
	@Query("""
			update Notification notification set notification.readAt = :now
			 where notification.recipient = :recipient and notification.readAt is null
			""")
	int markAllRead(UUID recipient, Instant now);

	/** Who was already told this about this record as a whole after the given moment. */
	@Query("""
			select notification.recipient from Notification notification
			 where notification.subjectId = :subjectId and notification.subjectPartId is null
			   and notification.kind = :kind and notification.occurredAt > :since
			""")
	Set<UUID> findRecipientsToldSince(UUID subjectId, NotificationKind kind, Instant since);

	/** Who was already told this about this part of this record after the given moment. */
	@Query("""
			select notification.recipient from Notification notification
			 where notification.subjectId = :subjectId and notification.subjectPartId = :partId
			   and notification.kind = :kind and notification.occurredAt > :since
			""")
	Set<UUID> findRecipientsToldOfPartSince(UUID subjectId, UUID partId, NotificationKind kind, Instant since);

}
