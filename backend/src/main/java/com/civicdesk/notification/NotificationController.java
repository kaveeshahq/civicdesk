package com.civicdesk.notification;

import java.util.UUID;

import com.civicdesk.notification.NotificationService.NotificationView;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * A member's own inbox. Every working member of the institution has one, so nothing here asks
 * for a permission: reaching these methods at all means the caller is such a member, and each
 * of them answers for the caller's own notifications only.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/notifications")
@Tag(name = "Notifications",
		description = "The signed-in person's own inbox: what happened to the records they have to do with, and"
				+ " reminders of what is waiting")
class NotificationController {

	private final NotificationService notifications;

	NotificationController(NotificationService notifications) {
		this.notifications = notifications;
	}

	@GetMapping
	@Operation(summary = "The signed-in person's notifications, newest first. read=false narrows to those not yet"
			+ " read, read=true to those read.")
	public PagedModel<NotificationView> inbox(@RequestParam(required = false) Boolean read,
			@PageableDefault(size = 20, sort = NotificationService.SORT_FIELD,
					direction = Sort.Direction.DESC) Pageable pageable,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return new PagedModel<>(this.notifications.inbox(read, pageable, access));
	}

	@GetMapping("/unread-count")
	@Operation(summary = "How many notifications the signed-in person has not read yet. Cheap enough to ask often.")
	public UnreadCount unreadCount(@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return new UnreadCount(this.notifications.unread(access));
	}

	@PostMapping("/{id}/read")
	@Operation(summary = "Mark one notification as read. Doing it again changes nothing.")
	public NotificationView markRead(@PathVariable UUID id,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.notifications.markRead(id, access);
	}

	@PostMapping("/read-all")
	@Operation(summary = "Mark every notification of the signed-in person as read.")
	public MarkedRead markAllRead(@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return new MarkedRead(this.notifications.markAllRead(access));
	}

	/** @param unread how many notifications have not been read */
	record UnreadCount(long unread) {
	}

	/** @param marked how many notifications were unread until now */
	record MarkedRead(int marked) {
	}

}
