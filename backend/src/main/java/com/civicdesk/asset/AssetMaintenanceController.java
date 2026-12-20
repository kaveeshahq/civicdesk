package com.civicdesk.asset;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.civicdesk.asset.AssetMaintenanceService.MaintenanceEntry;
import com.civicdesk.asset.AssetMaintenanceService.MaintenanceView;
import com.civicdesk.asset.AssetMaintenanceService.ServiceHistoryEntry;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The work done on an asset of the institution named in the URL, and the asset's service
 * history.
 *
 * <p>By the time a method here runs, the security filter has already confirmed that the
 * caller is an active member of that institution and has made it the current one. Those who
 * may see the register may read; only those who keep it may write work down or withdraw it.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/assets/{assetId}")
@Tag(name = "Assets", description = "The register of the institution's IT equipment")
class AssetMaintenanceController {

	private static final String VIEW = "hasAuthority('" + Authorities.INSTITUTION_ASSET_VIEW + "')";

	private static final String MANAGE = "hasAuthority('" + Authorities.INSTITUTION_ASSET_MANAGE + "')";

	private final AssetMaintenanceService maintenance;

	AssetMaintenanceController(AssetMaintenanceService maintenance) {
		this.maintenance = maintenance;
	}

	@PostMapping("/maintenance")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Write down work done on an asset: a repair, a service, an upgrade or an inspection,"
			+ " when, by whom and at what cost. With caseId it says which case the work was done under.")
	public ResponseEntity<MaintenanceView> record(@PathVariable UUID assetId,
			@Valid @RequestBody RecordMaintenanceRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(this.maintenance.record(assetId, new MaintenanceEntry(request.performedOn(), request.kind(),
					request.description(), request.performedBy(), request.cost(), request.caseId()), access));
	}

	@GetMapping("/maintenance")
	@PreAuthorize(VIEW)
	@Operation(summary = "The work written down for an asset, the latest first. Withdrawn records are included"
			+ " and marked.")
	public PagedModel<MaintenanceView> list(@PathVariable UUID assetId, @PageableDefault(size = 20) Pageable pageable) {
		return new PagedModel<>(this.maintenance.list(assetId, pageable));
	}

	@PostMapping("/maintenance/{recordId}/withdraw")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Mark a maintenance record as entered by mistake. It stays on record with the reason. A"
			+ " record is not edited: enter the right one again.")
	public MaintenanceView withdraw(@PathVariable UUID assetId, @PathVariable UUID recordId,
			@Valid @RequestBody WithdrawRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.maintenance.withdraw(assetId, recordId, request.reason(), access);
	}

	@GetMapping("/service-history")
	@PreAuthorize(VIEW)
	@Operation(summary = "Everything that was done with an asset, the latest first: who held it, the work done on"
			+ " it, and the cases and transfers that name it.")
	public List<ServiceHistoryEntry> serviceHistory(@PathVariable UUID assetId) {
		return this.maintenance.serviceHistory(assetId);
	}

	/**
	 * @param performedOn the day the work was done
	 * @param description what was done
	 * @param performedBy who did it, in words: a person, a unit or a company
	 * @param cost what it cost, in rupees, if anything
	 * @param caseId the case it was done under, if any
	 */
	record RecordMaintenanceRequest(@NotNull LocalDate performedOn, @NotNull MaintenanceKind kind,
			@NotBlank @Size(max = 2000) String description, @NotBlank @Size(max = 200) String performedBy,
			@DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal cost, UUID caseId) {
	}

	/** @param reason why the record was entered by mistake */
	record WithdrawRequest(@NotBlank @Size(max = 500) String reason) {
	}

}
