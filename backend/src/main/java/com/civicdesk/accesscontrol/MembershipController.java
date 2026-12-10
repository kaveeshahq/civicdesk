package com.civicdesk.accesscontrol;

import java.util.List;
import java.util.UUID;

import com.civicdesk.accesscontrol.MyInstitutionsQuery.MyInstitution;
import com.civicdesk.shared.security.AuthenticatedUser;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lets a signed-in person find out where they belong and what they may do there. A client
 * uses the first endpoint to offer a choice of institution, and the second to decide which
 * menus and buttons to show once one is chosen.
 */
@RestController
@Tag(name = "My institutions", description = "The institutions the signed-in person belongs to")
class MembershipController {

	private final MyInstitutionsQuery myInstitutions;

	MembershipController(MyInstitutionsQuery myInstitutions) {
		this.myInstitutions = myInstitutions;
	}

	@GetMapping("/api/v1/me/institutions")
	@Operation(summary = "The institutions the signed-in person is an active member of.")
	public List<MyInstitution> myInstitutions(@AuthenticationPrincipal AuthenticatedUser user) {
		return this.myInstitutions.forUser(user.userId());
	}

	/**
	 * Reaching this method at all means the caller is an active member of an active
	 * institution: the security filter has already checked, and worked out the answer.
	 */
	@GetMapping("/api/v1/institutions/{institutionId}/membership")
	@Operation(summary = "The signed-in person's roles and permissions in this institution.")
	public InstitutionAccess myAccess(@PathVariable UUID institutionId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return access;
	}

}
