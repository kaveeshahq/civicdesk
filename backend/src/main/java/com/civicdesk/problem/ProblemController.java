package com.civicdesk.problem;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.civicdesk.problem.ProblemActionService.ActionView;
import com.civicdesk.problem.ProblemActionService.OpenAction;
import com.civicdesk.problem.ProblemCandidates.Candidates;
import com.civicdesk.problem.ProblemService.KnownIssue;
import com.civicdesk.problem.ProblemService.LinkedCase;
import com.civicdesk.problem.ProblemService.LinkedIncident;
import com.civicdesk.problem.ProblemService.ProblemFilter;
import com.civicdesk.problem.ProblemService.ProblemView;
import com.civicdesk.problem.ProblemService.TimelineEntry;
import com.civicdesk.shared.security.Authorities;
import com.civicdesk.shared.security.InstitutionAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The problems of the institution named in the URL.
 *
 * <p>By the time a method here runs, the security filter has already confirmed that the
 * caller is an active member of that institution and has made it the current one. The
 * annotations below then decide what this member may do: those who may see problems read
 * everything here, and only those who work on them may write one down, change it, move it on
 * or keep its actions.
 */
@RestController
@RequestMapping("/api/v1/institutions/{institutionId}/problems")
@Tag(name = "Problems", description = "The causes behind repeated trouble, known issues and corrective actions")
class ProblemController {

	private static final String VIEW = "hasAuthority('" + Authorities.INSTITUTION_PROBLEM_VIEW + "')";

	private static final String MANAGE = "hasAuthority('" + Authorities.INSTITUTION_PROBLEM_MANAGE + "')";

	private final ProblemService problems;

	private final ProblemActionService actions;

	private final ProblemCandidates candidates;

	ProblemController(ProblemService problems, ProblemActionService actions, ProblemCandidates candidates) {
		this.problems = problems;
		this.actions = actions;
		this.candidates = candidates;
	}

	@PostMapping
	@PreAuthorize(MANAGE)
	@Operation(summary = "Write down a problem. It starts as OPEN, is given the next problem number, and whoever"
			+ " writes it down is responsible for it until it is given to someone else. The incidents and cases"
			+ " that made someone notice it can be named straight away.")
	public ResponseEntity<ProblemView> record(@PathVariable UUID institutionId,
			@Valid @RequestBody RecordProblemRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		ProblemView recorded = this.problems.record(request.details(), each(request.incidentIds()),
				each(request.caseIds()), access);
		return ResponseEntity
			.created(URI.create("/api/v1/institutions/" + institutionId + "/problems/" + recorded.id()))
			.body(recorded);
	}

	@GetMapping
	@PreAuthorize(VIEW)
	@Operation(summary = "List problems, most recently written down first. Can be narrowed by stage, by whether"
			+ " they are still being worked on (open=true), by category, known issue, the asset they are about,"
			+ " who is responsible, an incident or case they are behind, or text in the problem number or the"
			+ " title.")
	public PagedModel<ProblemView> list(@RequestParam(required = false) ProblemStatus status,
			@RequestParam(required = false) Boolean open, @RequestParam(required = false) ProblemCategory category,
			@RequestParam(required = false) Boolean knownIssue, @RequestParam(required = false) UUID assetId,
			@RequestParam(required = false) UUID assignedTo, @RequestParam(required = false) UUID incidentId,
			@RequestParam(required = false) UUID caseId, @RequestParam(required = false) String q,
			@PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
		return new PagedModel<>(this.problems.search(
				new ProblemFilter(status, open, category, knownIssue, assetId, assignedTo, incidentId, caseId, q),
				pageable));
	}

	@GetMapping("/known-issues")
	@PreAuthorize(VIEW)
	@Operation(summary = "The known issues: problems still being worked on that are marked for IT staff to"
			+ " recognise, each with what to do meanwhile.")
	public List<KnownIssue> knownIssues() {
		return this.problems.knownIssues();
	}

	@GetMapping("/candidates")
	@PreAuthorize(VIEW)
	@Operation(summary = "Where trouble repeats: assets that several cases were reported about, and locations"
			+ " where the same kind of incident keeps happening, in the last months. Worked out each time;"
			+ " each says which problems already look at it.")
	public Candidates candidates() {
		return this.candidates.find();
	}

	@GetMapping("/open-actions")
	@PreAuthorize(VIEW)
	@Operation(summary = "Every corrective action that is still to be done, across all problems: those due"
			+ " soonest first.")
	public List<OpenAction> openActions() {
		return this.actions.open();
	}

	@GetMapping("/{id}")
	@PreAuthorize(VIEW)
	@Operation(summary = "Get one problem.")
	public ProblemView get(@PathVariable UUID id) {
		return this.problems.get(id);
	}

	@PutMapping("/{id}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Correct a problem: its title, description, category, asset, workaround, whether it is a"
			+ " known issue and, once the cause is identified, the wording of the root cause. What changed is"
			+ " written to its timeline. Not possible once it is closed or withdrawn.")
	public ProblemView changeDetails(@PathVariable UUID id, @Valid @RequestBody ChangeProblemRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.problems.changeDetails(id, request.version(), request.details(), access);
	}

	@PostMapping("/{id}/status")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Move a problem to another stage. IDENTIFIED needs the root cause; RESOLVED needs the"
			+ " resolution and that no action is still open; going back a stage needs a note saying why.")
	public ProblemView moveTo(@PathVariable UUID id, @Valid @RequestBody MoveProblemRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.problems.moveTo(id, request.status(), request.note(), request.rootCause(), request.resolution(),
				access);
	}

	@PutMapping("/{id}/assignee")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Make an active member of IT staff responsible for the problem.")
	public ProblemView assign(@PathVariable UUID id, @Valid @RequestBody AssignProblemRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.problems.assign(id, request.membershipId(), access);
	}

	@PostMapping("/{id}/updates")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Add a note on how the work is going to the problem's timeline.")
	public ResponseEntity<TimelineEntry> addUpdate(@PathVariable UUID id, @Valid @RequestBody UpdateRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return ResponseEntity.status(HttpStatus.CREATED).body(this.problems.addUpdate(id, request.text(), access));
	}

	@PostMapping("/{id}/withdraw")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Mark a problem as entered by mistake. It stays on record with the reason, and actions"
			+ " that were still open are dropped.")
	public ProblemView withdraw(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.problems.withdraw(id, request.reason(), access);
	}

	@GetMapping("/{id}/timeline")
	@PreAuthorize(VIEW)
	@Operation(summary = "Everything that has happened to a problem: every move, update, change, link and action,"
			+ " with who did it and when. Oldest first; sort=occurredAt,desc for newest first.")
	public PagedModel<TimelineEntry> timeline(@PathVariable UUID id,
			@PageableDefault(size = 50, sort = ProblemService.TIMELINE_SORT_FIELD,
					direction = Sort.Direction.ASC) Pageable pageable) {
		return new PagedModel<>(this.problems.timeline(id, pageable));
	}

	// --- the incidents and cases a problem is behind -----------------------------------------

	@GetMapping("/{id}/incidents")
	@PreAuthorize(VIEW)
	@Operation(summary = "The incidents a problem is behind, in the order they were linked.")
	public List<LinkedIncident> incidents(@PathVariable UUID id) {
		return this.problems.incidentsOf(id);
	}

	@PutMapping("/{id}/incidents/{incidentId}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Say that a problem is behind an incident. An incident may have several problems behind"
			+ " it.")
	public ProblemView linkIncident(@PathVariable UUID id, @PathVariable UUID incidentId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.problems.linkIncident(id, incidentId, access);
	}

	@DeleteMapping("/{id}/incidents/{incidentId}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Take an incident off a problem again.")
	public ProblemView unlinkIncident(@PathVariable UUID id, @PathVariable UUID incidentId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.problems.unlinkIncident(id, incidentId, access);
	}

	@GetMapping("/{id}/cases")
	@PreAuthorize(VIEW)
	@Operation(summary = "The cases a problem is behind, in the order they were linked.")
	public List<LinkedCase> cases(@PathVariable UUID id) {
		return this.problems.casesOf(id);
	}

	@PutMapping("/{id}/cases/{caseId}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Say that a problem is behind a case. A case may have several problems behind it.")
	public ProblemView linkCase(@PathVariable UUID id, @PathVariable UUID caseId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.problems.linkCase(id, caseId, access);
	}

	@DeleteMapping("/{id}/cases/{caseId}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Take a case off a problem again.")
	public ProblemView unlinkCase(@PathVariable UUID id, @PathVariable UUID caseId,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.problems.unlinkCase(id, caseId, access);
	}

	// --- corrective actions ------------------------------------------------------------------

	@GetMapping("/{id}/actions")
	@PreAuthorize(VIEW)
	@Operation(summary = "The corrective actions of a problem, open or not: those due soonest first.")
	public List<ActionView> actions(@PathVariable UUID id) {
		return this.actions.of(id);
	}

	@PostMapping("/{id}/actions")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Ask for something to be done about a problem: what, by whom and by when. Whoever is to"
			+ " do it can be any active member, not only IT staff.")
	public ResponseEntity<ActionView> askAction(@PathVariable UUID id, @Valid @RequestBody AskActionRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(this.actions.ask(id, request.description(), request.assignedTo(), request.dueOn(), access));
	}

	@PutMapping("/{id}/actions/{actionId}")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Change what an open action asks for, who is to do it or by when.")
	public ActionView changeAction(@PathVariable UUID id, @PathVariable UUID actionId,
			@Valid @RequestBody ChangeActionRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.actions.change(id, actionId, request.version(), request.description(), request.assignedTo(),
				request.dueOn(), access);
	}

	@PostMapping("/{id}/actions/{actionId}/complete")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Say an action was done, with what came of it if there is anything to say.")
	public ActionView completeAction(@PathVariable UUID id, @PathVariable UUID actionId,
			@Valid @RequestBody CompleteActionRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.actions.complete(id, actionId, request.note(), access);
	}

	@PostMapping("/{id}/actions/{actionId}/drop")
	@PreAuthorize(MANAGE)
	@Operation(summary = "Give an action up, with the reason. It stays on record.")
	public ActionView dropAction(@PathVariable UUID id, @PathVariable UUID actionId,
			@Valid @RequestBody DropActionRequest request,
			@RequestAttribute(InstitutionAccess.REQUEST_ATTRIBUTE) InstitutionAccess access) {
		return this.actions.drop(id, actionId, request.reason(), access);
	}

	/** The ids that were given, each once, in the order given. */
	private static List<UUID> each(List<UUID> ids) {
		return (ids != null) ? ids.stream().filter(Objects::nonNull).distinct().toList() : List.of();
	}

	/**
	 * @param assetId the asset the trouble keeps happening to, if it is about one
	 * @param workaround what to do meanwhile, if anything is known to help
	 * @param knownIssue whether IT staff should recognise it; left out, it is not
	 * @param incidentIds the incidents it is behind, if any are known already
	 * @param caseIds the cases it is behind, if any are known already
	 */
	record RecordProblemRequest(@NotBlank @Size(max = 200) String title,
			@NotBlank @Size(max = 4000) String description, @NotNull ProblemCategory category, UUID assetId,
			@Size(max = 4000) String workaround, Boolean knownIssue, @Size(max = 50) List<UUID> incidentIds,
			@Size(max = 50) List<UUID> caseIds) {

		ProblemDetails details() {
			return new ProblemDetails(this.title, this.description, this.category, this.assetId, null,
					this.workaround, Boolean.TRUE.equals(this.knownIssue));
		}

	}

	/**
	 * A correction replaces what the problem says: an asset or workaround that is left out is
	 * taken off.
	 *
	 * @param rootCause what is behind it; only for a problem whose cause has been identified
	 * @param version the version the caller last read
	 */
	record ChangeProblemRequest(@NotBlank @Size(max = 200) String title,
			@NotBlank @Size(max = 4000) String description, @NotNull ProblemCategory category, UUID assetId,
			@Size(max = 4000) String rootCause, @Size(max = 4000) String workaround, @NotNull Boolean knownIssue,
			@NotNull Long version) {

		ProblemDetails details() {
			return new ProblemDetails(this.title, this.description, this.category, this.assetId, this.rootCause,
					this.workaround, this.knownIssue);
		}

	}

	/**
	 * @param note what there is to say about the move
	 * @param rootCause what is behind it; needed to reach IDENTIFIED
	 * @param resolution what was done about the cause; needed to reach RESOLVED
	 */
	record MoveProblemRequest(@NotNull ProblemStatus status, @Size(max = 2000) String note,
			@Size(max = 4000) String rootCause, @Size(max = 4000) String resolution) {
	}

	record AssignProblemRequest(@NotNull UUID membershipId) {
	}

	record UpdateRequest(@NotBlank @Size(max = 4000) String text) {
	}

	/** @param reason why the problem was entered by mistake */
	record ReasonRequest(@NotBlank @Size(max = 500) String reason) {
	}

	/**
	 * @param assignedTo the membership of whoever is to do it
	 * @param dueOn the day by which it is to be done
	 */
	record AskActionRequest(@NotBlank @Size(max = 1000) String description, @NotNull UUID assignedTo,
			@NotNull LocalDate dueOn) {
	}

	/** @param version the version of the action the caller last read */
	record ChangeActionRequest(@NotBlank @Size(max = 1000) String description, @NotNull UUID assignedTo,
			@NotNull LocalDate dueOn, @NotNull Long version) {
	}

	/** @param note what came of it, if there is anything to say */
	record CompleteActionRequest(@Size(max = 1000) String note) {
	}

	/** @param reason why it will not be done */
	record DropActionRequest(@NotBlank @Size(max = 1000) String reason) {
	}

}
