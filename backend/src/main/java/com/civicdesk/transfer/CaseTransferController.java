package com.civicdesk.transfer;

import java.util.List;
import java.util.UUID;

import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import com.civicdesk.transfer.TransferService.CaseTransfer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The transfers that belong to a case, for the people who follow that case.
 *
 * <p>This is the one view of transfers open to members who do not look after them. Whether the
 * caller may see the case is decided by the cases module; someone who may not is told the
 * case does not exist. What they are shown of each transfer is deliberately brief: enough to
 * know where their equipment is.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/cases/{caseId}/transfers")
@PreAuthorize("hasAuthority('" + Authorities.INSTITUTION_CASE_REPORT + "')")
@Tag(name = "Equipment transfers", description = "Equipment moving from one place to another")
class CaseTransferController {

	private final TransferService transfers;

	CaseTransferController(TransferService transfers) {
		this.transfers = transfers;
	}

	@GetMapping
	@Operation(summary = "The transfers that belong to a case, in the order they were asked for: which item, from"
			+ " where to where, and where it is now. Open to anyone who can see the case.")
	public List<CaseTransfer> list(@PathVariable UUID caseId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.transfers.transfersOfCase(caseId, access);
	}

}
