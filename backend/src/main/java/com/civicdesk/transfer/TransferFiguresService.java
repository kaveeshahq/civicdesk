package com.civicdesk.transfer;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Counts transfers for reports. */
@Service
class TransferFiguresService implements TransferFigures {

	private final EquipmentTransferRepository transfers;

	TransferFiguresService(EquipmentTransferRepository transfers) {
		this.transfers = transfers;
	}

	@Override
	@Transactional(readOnly = true)
	public TransferSummary summary() {
		return new TransferSummary(this.transfers.countByStatus(TransferStatus.REQUESTED),
				this.transfers.countByStatus(TransferStatus.DISPATCHED));
	}

}
