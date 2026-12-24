package com.civicdesk.servicedesk;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.civicdesk.accesscontrol.InstitutionRole;
import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.notification.Notice;
import com.civicdesk.notification.NotificationKind;
import com.civicdesk.notification.NotificationSubject;
import com.civicdesk.notification.Notifier;
import com.civicdesk.notification.ReminderRound;
import com.civicdesk.notification.ReminderSource;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.stereotype.Component;

/**
 * Who hears what about a case, and who is reminded when one goes quiet.
 *
 * <p>Everyone told here may see the case: IT staff see every case, whoever reported it sees
 * their own, and an approver is told only of a case they could open.
 */
@Component
class CaseNotices implements ReminderSource {

	private final Notifier notifier;

	private final MemberDirectory members;

	private final ServiceCaseRepository cases;

	CaseNotices(Notifier notifier, MemberDirectory members, ServiceCaseRepository cases) {
		this.notifier = notifier;
		this.members = members;
		this.cases = cases;
	}

	/** A new case goes to those whose daily work the queue is. */
	void reported(ServiceCase reported, InstitutionAccess access) {
		this.notifier.tell(notice(NotificationKind.CASE_REPORTED, reported,
				"A new case was reported: " + reported.getTitle() + "."), ids(itOfficers()), access.membershipId());
	}

	/** Tells whoever was given the case. Taking a case oneself tells nobody. */
	void assigned(ServiceCase serviceCase, UUID assignee, InstitutionAccess access) {
		if (assignee != null) {
			this.notifier.tell(notice(NotificationKind.CASE_ASSIGNED, serviceCase,
					"You were given this case: " + serviceCase.getTitle() + "."), List.of(assignee),
					access.membershipId());
		}
	}

	/**
	 * Tells whoever reported the case, and whoever works on it, that it moved. A case that
	 * now waits for approval is also put before those who can give it.
	 * @param alsoAssignee {@code false} when the move only follows a transfer, which tells
	 * whoever works on the case itself
	 */
	void moved(ServiceCase serviceCase, CaseStatus to, String note, boolean alsoAssignee, InstitutionAccess access) {
		List<UUID> concerned = new ArrayList<>();
		concerned.add(serviceCase.getReportedBy());
		if (alsoAssignee) {
			concerned.add(serviceCase.getAssignedTo());
		}
		String said = (note != null && !note.isBlank()) ? " " + sentence(note) : "";
		this.notifier.tell(notice(NotificationKind.CASE_STATUS_CHANGED, serviceCase,
				"\"" + serviceCase.getTitle() + "\" is now " + inWords(to) + "." + said), concerned,
				access.membershipId());
		if (to == CaseStatus.AWAITING_APPROVAL) {
			this.notifier.tell(notice(NotificationKind.CASE_APPROVAL_NEEDED, serviceCase,
					"\"" + serviceCase.getTitle() + "\" is waiting for an approval decision." + said),
					ids(approversOf(serviceCase)), access.membershipId());
		}
	}

	void commented(ServiceCase serviceCase, String text, InstitutionAccess access) {
		this.notifier.tell(notice(NotificationKind.CASE_COMMENTED, serviceCase,
				"New comment on \"" + serviceCase.getTitle() + "\": " + text.strip()),
				Arrays.asList(serviceCase.getReportedBy(), serviceCase.getAssignedTo()), access.membershipId());
	}

	/**
	 * Reminds of every open case nothing has happened on for some time: whoever works on it,
	 * or IT staff if nobody does, or if that person no longer works here.
	 */
	@Override
	public void remind(ReminderRound round) {
		int days = round.settings().staleCaseDays();
		Instant since = round.now().minus(Duration.ofDays(days));
		List<ServiceCase> quiet = this.cases.findQuietSince(EnumSet.of(CaseStatus.CLOSED, CaseStatus.CANCELLED),
				since);
		if (quiet.isEmpty()) {
			return;
		}
		List<UUID> queue = ids(itOfficers());
		for (ServiceCase serviceCase : quiet) {
			Optional<MemberRef> worker = Optional.ofNullable(serviceCase.getAssignedTo())
				.flatMap(this.members::find)
				.filter(MemberRef::active);
			round.remind(notice(NotificationKind.CASE_STALE, serviceCase,
					"Nothing has happened on \"" + serviceCase.getTitle() + "\" for " + days + " days. It is "
							+ inWords(serviceCase.getStatus()) + (worker.isPresent() ? "." : " and nobody works on it.")),
					worker.map((member) -> List.of(member.membershipId())).orElse(queue));
		}
	}

	/** IT Officers, as long as that role lets them open every case. */
	private List<MemberRef> itOfficers() {
		return this.members.findActiveWithRole(InstitutionRole.IT_OFFICER)
			.stream()
			.filter((member) -> member.may(Authorities.INSTITUTION_CASE_VIEW_ALL))
			.toList();
	}

	/** Whoever may decide approvals and can open this case: all of them, or those of its department. */
	private List<MemberRef> approversOf(ServiceCase serviceCase) {
		List<MemberRef> approvers = new ArrayList<>();
		for (MemberRef member : this.members.findActiveHolding(Authorities.INSTITUTION_CASE_APPROVE)) {
			if (member.may(Authorities.INSTITUTION_CASE_VIEW_ALL)) {
				approvers.add(member);
			}
		}
		if (serviceCase.getDepartmentId() != null) {
			for (MemberRef member : this.members.findActiveInDepartment(serviceCase.getDepartmentId())) {
				if (member.may(Authorities.INSTITUTION_CASE_APPROVE)
						&& member.may(Authorities.INSTITUTION_CASE_VIEW_DEPARTMENT)) {
					approvers.add(member);
				}
			}
		}
		return approvers;
	}

	private static Notice notice(NotificationKind kind, ServiceCase serviceCase, String message) {
		return new Notice(kind, NotificationSubject.CASE, serviceCase.getId(), serviceCase.getCaseNumber(), message);
	}

	private static List<UUID> ids(List<MemberRef> members) {
		return members.stream().map(MemberRef::membershipId).toList();
	}

	private static String inWords(CaseStatus status) {
		return status.name().toLowerCase(Locale.ROOT).replace('_', ' ');
	}

	private static String sentence(String text) {
		String said = text.strip();
		return (said.endsWith(".") || said.endsWith("!") || said.endsWith("?")) ? said : said + ".";
	}

}
