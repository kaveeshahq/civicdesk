package com.civicdesk.correspondence;

import java.util.List;
import java.util.UUID;

import com.civicdesk.correspondence.LetterService.CaseLetter;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The letters that concern a case, for the people who follow that case.
 *
 * <p>This is the one view of the register open to members who do not keep it. Whether the
 * caller may see the case is decided by the cases module; someone who may not is told the
 * case does not exist. What they are shown of each letter is deliberately brief.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/cases/{caseId}/letters")
@PreAuthorize("hasAuthority('" + Authorities.INSTITUTION_CASE_REPORT + "')")
@Tag(name = "Letters", description = "The register of official letters received and sent")
class CaseLetterController {

	private final LetterService letters;

	CaseLetterController(LetterService letters) {
		this.letters = letters;
	}

	@GetMapping
	@Operation(summary = "The letters linked to a case, oldest first: which letter, its reference and date, and"
			+ " whether it has been sent or received. Open to anyone who can see the case.")
	public List<CaseLetter> list(@PathVariable UUID caseId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.letters.lettersOfCase(caseId, access);
	}

}
