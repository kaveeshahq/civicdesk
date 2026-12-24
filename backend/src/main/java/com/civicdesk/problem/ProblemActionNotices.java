package com.civicdesk.problem;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.civicdesk.notification.Notice;
import com.civicdesk.notification.NotificationKind;
import com.civicdesk.notification.NotificationSubject;
import com.civicdesk.notification.Notifier;
import com.civicdesk.notification.ReminderRound;
import com.civicdesk.notification.ReminderSource;
import com.civicdesk.shared.security.InstitutionAccess;

import org.springframework.stereotype.Component;

/**
 * Tells whoever is to do something about a problem that it is theirs, and reminds them when it
 * is nearly due and when it is late.
 *
 * <p>An action can be given to any working member, also to one who may not open problems. They
 * are told all the same, because the action is theirs to do: the notice says what is asked and
 * by when, and of the problem only its number.
 */
@Component
class ProblemActionNotices implements ReminderSource {

	private final Notifier notifier;

	private final ProblemActionRepository actions;

	private final ProblemRepository problems;

	ProblemActionNotices(Notifier notifier, ProblemActionRepository actions, ProblemRepository problems) {
		this.notifier = notifier;
		this.actions = actions;
		this.problems = problems;
	}

	void given(Problem problem, ProblemAction action, InstitutionAccess access) {
		this.notifier.tell(notice(NotificationKind.ACTION_ASSIGNED, problem, action,
				"You were asked to do this by " + action.getDueOn() + ": " + action.named() + "."),
				List.of(action.getAssignedTo()), access.membershipId());
	}

	/** Reminds of every action still to be done that is due tomorrow, or was due before today. */
	@Override
	public void remind(ReminderRound round) {
		LocalDate today = round.today();
		List<ProblemAction> open = this.actions.findByStatusOrderByDueOnAscCreatedAtAscIdAsc(ProblemActionStatus.OPEN)
			.stream()
			.filter((action) -> action.getDueOn().isBefore(today) || action.getDueOn().equals(today.plusDays(1)))
			.toList();
		if (open.isEmpty()) {
			return;
		}
		Map<UUID, Problem> of = this.problems
			.findAllById(open.stream().map(ProblemAction::getProblemId).distinct().toList())
			.stream()
			.collect(Collectors.toMap(Problem::getId, Function.identity()));
		for (ProblemAction action : open) {
			Problem problem = of.get(action.getProblemId());
			boolean late = action.getDueOn().isBefore(today);
			round.remind(notice(late ? NotificationKind.ACTION_OVERDUE : NotificationKind.ACTION_DUE_SOON, problem,
					action, late ? "This was due on " + action.getDueOn() + " and is not done: " + action.named() + "."
							: "This is due tomorrow: " + action.named() + "."),
					List.of(action.getAssignedTo()));
		}
	}

	private static Notice notice(NotificationKind kind, Problem problem, ProblemAction action, String message) {
		return new Notice(kind, NotificationSubject.PROBLEM, problem.getId(), problem.getProblemNumber(),
				action.getId(), message);
	}

}
