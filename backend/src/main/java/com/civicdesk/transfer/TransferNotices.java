package com.civicdesk.transfer;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.notification.Notice;
import com.civicdesk.notification.NotificationKind;
import com.civicdesk.notification.NotificationSubject;
import com.civicdesk.notification.Notifier;
import com.civicdesk.notification.ReminderRound;
import com.civicdesk.notification.ReminderSource;
import com.civicdesk.servicedesk.CaseDirectory;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.stereotype.Component;

/**
 * Who hears that an item left or arrived, and who is reminded when one has been on its way
 * for too long: whoever asked for the transfer, and whoever works on the case it belongs to.
 * Only those who may see transfers are told.
 */
@Component
class TransferNotices implements ReminderSource {

	private final Notifier notifier;

	private final MemberDirectory members;

	private final CaseDirectory cases;

	private final EquipmentTransferRepository transfers;

	TransferNotices(Notifier notifier, MemberDirectory members, CaseDirectory cases,
			EquipmentTransferRepository transfers) {
		this.notifier = notifier;
		this.members = members;
		this.cases = cases;
		this.transfers = transfers;
	}

	/** @param whatHappened a sentence such as "Dispatched on 2026-12-21 from Head Office to …." */
	void dispatched(EquipmentTransfer transfer, String whatHappened, InstitutionAccess access) {
		this.notifier.tell(notice(NotificationKind.TRANSFER_DISPATCHED, transfer, whatHappened), concerned(transfer),
				access.membershipId());
	}

	/** @param whatHappened a sentence such as "Received on 2026-12-23 at … by …." */
	void received(EquipmentTransfer transfer, String whatHappened, InstitutionAccess access) {
		this.notifier.tell(notice(NotificationKind.TRANSFER_RECEIVED, transfer, whatHappened), concerned(transfer),
				access.membershipId());
	}

	/** Reminds whoever asked for a transfer whose item left some time ago and has not been received. */
	@Override
	public void remind(ReminderRound round) {
		int days = round.settings().transferWaitDays();
		LocalDate leftBy = round.today().minusDays(days);
		for (EquipmentTransfer transfer : this.transfers
			.findByStatusAndDispatchedOnLessThanEqualOrderByDispatchedOnAscIdAsc(TransferStatus.DISPATCHED, leftBy)) {
			round.remind(notice(NotificationKind.TRANSFER_NOT_RECEIVED, transfer,
					"Left on " + transfer.getDispatch().dispatchedOn() + " and nobody has said that it arrived."),
					viewers(List.of(transfer.getRequestedBy())));
		}
	}

	private List<UUID> concerned(EquipmentTransfer transfer) {
		List<UUID> concerned = new ArrayList<>();
		concerned.add(transfer.getRequestedBy());
		if (transfer.getCaseId() != null) {
			this.cases.findAssignee(transfer.getCaseId()).ifPresent(concerned::add);
		}
		return viewers(concerned);
	}

	/** Those of the given members who may open a transfer. */
	private List<UUID> viewers(List<UUID> membershipIds) {
		return this.members.findByIds(membershipIds)
			.values()
			.stream()
			.filter((member) -> member.may(Authorities.INSTITUTION_TRANSFER_VIEW))
			.map(MemberRef::membershipId)
			.toList();
	}

	private static Notice notice(NotificationKind kind, EquipmentTransfer transfer, String whatHappened) {
		return new Notice(kind, NotificationSubject.TRANSFER, transfer.getId(), transfer.getTransferNumber(),
				transfer.described() + ". " + whatHappened);
	}

}
