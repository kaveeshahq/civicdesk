package com.civicdesk.problem;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.civicdesk.accesscontrol.MemberDirectory;
import com.civicdesk.accesscontrol.MemberRef;
import com.civicdesk.problem.ProblemService.Person;
import com.civicdesk.shared.error.ConflictException;
import com.civicdesk.shared.error.NotFoundException;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The corrective actions of problems: what is to be done about a problem, by whom and by when,
 * and what came of it. Everything that happens to an action is also written into the timeline
 * of its problem.
 */
@Service
class ProblemActionService {

	private final ProblemRepository problems;

	private final ProblemActionRepository actions;

	private final ProblemActivityRepository activities;

	private final MemberDirectory members;

	private final ProblemActionNotices notices;

	private final ZoneId timeZone;

	/** @param timeZone decides which day it is, and so whether an action is late */
	ProblemActionService(ProblemRepository problems, ProblemActionRepository actions,
			ProblemActivityRepository activities, MemberDirectory members, ProblemActionNotices notices,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.notices = notices;
		this.problems = problems;
		this.actions = actions;
		this.activities = activities;
		this.members = members;
		this.timeZone = ZoneId.of(timeZone);
	}

	/**
	 * Asks for something to be done about a problem. Possible while the problem is being worked
	 * on; a resolved problem has nothing left to do.
	 * @param assignedTo the membership of whoever is to do it; any active member, not only IT
	 * staff
	 */
	@Transactional
	ActionView ask(UUID problemId, String description, UUID assignedTo, LocalDate dueOn, InstitutionAccess access) {
		Problem problem = load(problemId);
		problem.requireBeingWorkedOn();
		MemberRef doer = requireActive(assignedTo);
		ProblemAction action = this.actions.saveAndFlush(
				ProblemAction.ask(problem.getId(), description, assignedTo, dueOn, access.membershipId(), today()));
		note(problem, ProblemActivityType.ACTION_ADDED, access,
				action.named() + " (" + doer.displayName() + ", by " + action.getDueOn() + ")");
		this.notices.given(problem, action, access);
		return describe(List.of(action)).get(0);
	}

	/**
	 * Changes what an open action asks for, who is to do it or by when. Sending the same again
	 * changes nothing and records nothing.
	 * @param expectedVersion the version the caller last read
	 */
	@Transactional
	ActionView change(UUID problemId, UUID actionId, long expectedVersion, String description, UUID assignedTo,
			LocalDate dueOn, InstitutionAccess access) {
		Problem problem = load(problemId);
		ProblemAction action = load(problem, actionId);
		if (action.getVersion() != expectedVersion) {
			throw new ConflictException("problem.action-stale-version",
					"The action was changed after you loaded it. Reload it and apply your changes again.");
		}
		problem.requireOpen();
		String wordingBefore = action.getDescription();
		UUID doerBefore = action.getAssignedTo();
		LocalDate dueBefore = action.getDueOn();
		// Whoever already has the action may keep it even if they have left since; only someone
		// newly chosen is checked.
		if (!assignedTo.equals(doerBefore)) {
			requireActive(assignedTo);
		}
		action.change(description, assignedTo, dueOn, today());
		List<String> changes = new ArrayList<>();
		if (!wordingBefore.equals(action.getDescription())) {
			changes.add("reworded, was: " + ProblemAction.withoutFullStop(wordingBefore));
		}
		if (!doerBefore.equals(action.getAssignedTo())) {
			Map<UUID, MemberRef> names = this.members.findByIds(List.of(doerBefore, action.getAssignedTo()));
			changes.add("for " + name(names, action.getAssignedTo()) + " instead of " + name(names, doerBefore));
		}
		if (!dueBefore.equals(action.getDueOn())) {
			changes.add("due " + action.getDueOn() + " instead of " + dueBefore);
		}
		if (changes.isEmpty()) {
			return describe(List.of(action)).get(0);
		}
		this.actions.saveAndFlush(action);
		note(problem, ProblemActivityType.ACTION_CHANGED, access,
				action.named() + ". Changed: " + String.join("; ", changes));
		if (!doerBefore.equals(action.getAssignedTo())) {
			this.notices.given(problem, action, access);
		}
		return describe(List.of(action)).get(0);
	}

	/**
	 * Says an action was done.
	 * @param outcome what came of it, if there is anything to say
	 */
	@Transactional
	ActionView complete(UUID problemId, UUID actionId, String outcome, InstitutionAccess access) {
		Problem problem = load(problemId);
		ProblemAction action = load(problem, actionId);
		problem.requireOpen();
		action.complete(outcome, access.membershipId(), now());
		this.actions.saveAndFlush(action);
		note(problem, ProblemActivityType.ACTION_DONE, access,
				action.named() + ((action.getClosedNote() != null) ? ". Done: " + action.getClosedNote() : ". Done."));
		return describe(List.of(action)).get(0);
	}

	/** Gives an action up, with the reason. It stays on record. */
	@Transactional
	ActionView drop(UUID problemId, UUID actionId, String reason, InstitutionAccess access) {
		Problem problem = load(problemId);
		ProblemAction action = load(problem, actionId);
		problem.requireOpen();
		action.drop(reason, access.membershipId(), now());
		this.actions.saveAndFlush(action);
		note(problem, ProblemActivityType.ACTION_DROPPED, access,
				action.named() + ". Dropped: " + action.getClosedNote());
		return describe(List.of(action)).get(0);
	}

	/** The actions of a problem, open or not: those due soonest first. */
	@Transactional(readOnly = true)
	List<ActionView> of(UUID problemId) {
		Problem problem = load(problemId);
		return describe(this.actions.findByProblemIdOrderByDueOnAscCreatedAtAscIdAsc(problem.getId()));
	}

	/**
	 * Every action that is still to be done, across all problems: those due soonest first, so
	 * the late ones lead.
	 */
	@Transactional(readOnly = true)
	List<OpenAction> open() {
		List<ProblemAction> found = this.actions.findByStatusOrderByDueOnAscCreatedAtAscIdAsc(ProblemActionStatus.OPEN);
		Map<UUID, Problem> of = this.problems
			.findAllById(found.stream().map(ProblemAction::getProblemId).distinct().toList())
			.stream()
			.collect(Collectors.toMap(Problem::getId, Function.identity()));
		List<ActionView> views = describe(found);
		List<OpenAction> open = new ArrayList<>();
		for (int i = 0; i < found.size(); i++) {
			Problem problem = of.get(found.get(i).getProblemId());
			open.add(new OpenAction(new ProblemSummary(problem.getId(), problem.getProblemNumber(), problem.getTitle(),
					problem.getStatus()), views.get(i)));
		}
		return open;
	}

	private MemberRef requireActive(UUID membershipId) {
		MemberRef member = this.members.find(membershipId)
			.orElseThrow(() -> new NotFoundException("membership.not-found",
					"No member has the id " + membershipId + "."));
		if (!member.active()) {
			throw new ConflictException("problem.action-assignee-not-active",
					member.displayName() + " is not an active member, so cannot be given something to do.");
		}
		return member;
	}

	private Problem load(UUID problemId) {
		return this.problems.findById(problemId)
			.orElseThrow(() -> new NotFoundException("problem.not-found", "No problem has the id " + problemId + "."));
	}

	/** An action asked for under another problem is reported exactly like one that does not exist. */
	private ProblemAction load(Problem problem, UUID actionId) {
		return this.actions.findByIdAndProblemId(actionId, problem.getId())
			.orElseThrow(() -> new NotFoundException("problem.action-not-found",
					problem.getProblemNumber() + " has no action with the id " + actionId + "."));
	}

	private void note(Problem problem, ProblemActivityType type, InstitutionAccess access, String note) {
		this.activities.save(ProblemActivity.of(problem.getId(), type, access.membershipId(), note));
	}

	private LocalDate today() {
		return LocalDate.now(this.timeZone);
	}

	private static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MICROS);
	}

	private static String name(Map<UUID, MemberRef> names, UUID membershipId) {
		return names.containsKey(membershipId) ? names.get(membershipId).displayName() : "(unknown member)";
	}

	private List<ActionView> describe(List<ProblemAction> found) {
		Set<UUID> people = new HashSet<>();
		for (ProblemAction action : found) {
			people.add(action.getAssignedTo());
			people.add(action.getAddedBy());
			if (action.getClosedBy() != null) {
				people.add(action.getClosedBy());
			}
		}
		Map<UUID, MemberRef> names = this.members.findByIds(people);
		LocalDate today = today();
		return found.stream()
			.map((action) -> new ActionView(action.getId(), action.getDescription(),
					Person.of(names.get(action.getAssignedTo())), action.getDueOn(), action.getStatus(),
					action.isOverdue(today), Person.of(names.get(action.getAddedBy())), action.getClosedAt(),
					(action.getClosedBy() != null) ? Person.of(names.get(action.getClosedBy())) : null,
					action.getClosedNote(), action.getVersion(), action.getCreatedAt()))
			.toList();
	}

	/**
	 * A corrective action.
	 *
	 * @param assignedTo whoever is to do it
	 * @param overdue whether it is still open after the day it was due
	 * @param addedBy whoever asked for it
	 * @param closedNote what came of it, or why it was dropped
	 */
	record ActionView(UUID id, String description, Person assignedTo, LocalDate dueOn, ProblemActionStatus status,
			boolean overdue, Person addedBy, Instant closedAt, Person closedBy, String closedNote, long version,
			Instant createdAt) {
	}

	/** A problem in a few words, for lists that are about something else. */
	record ProblemSummary(UUID id, String problemNumber, String title, ProblemStatus status) {
	}

	/** An action that is still to be done, with the problem it belongs to. */
	record OpenAction(ProblemSummary problem, ActionView action) {
	}

}
