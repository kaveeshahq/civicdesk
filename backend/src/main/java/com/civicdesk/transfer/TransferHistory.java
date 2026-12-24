package com.civicdesk.transfer;

import java.util.UUID;

import com.civicdesk.shared.audit.AuditArea;
import com.civicdesk.shared.audit.AuditEntry;
import com.civicdesk.shared.audit.AuditTrail;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/**
 * The history of a transfer: what is shown on the record itself as its timeline. Whatever is
 * added to it is written to the institution's audit log too, in the same transaction, so the
 * two cannot tell different stories.
 */
@Component
class TransferHistory {

	private final TransferActivityRepository activities;

	private final EquipmentTransferRepository records;

	private final AuditTrail audit;

	TransferHistory(TransferActivityRepository activities, EquipmentTransferRepository records, AuditTrail audit) {
		this.activities = activities;
		this.records = records;
		this.audit = audit;
	}

	/** Adds to the history, and writes the same to the audit log. */
	TransferActivity save(TransferActivity activity) {
		TransferActivity saved = this.activities.save(activity);
		EquipmentTransfer record = this.records.findById(activity.getTransferId()).orElseThrow();
		this.audit.record(AuditEntry.of(AuditArea.TRANSFER, activity.getType(), record.getId(),
				record.getTransferNumber(), detail(activity), activity.getActor()));
		return saved;
	}

	Page<TransferActivity> findByTransferId(UUID transferId, Pageable pageable) {
		return this.activities.findByTransferId(transferId, pageable);
	}

	/** What the line adds to the name of the action: the note, where there is one. */
	private static String detail(TransferActivity activity) {
		return activity.getNote();
	}
}
