package com.civicdesk.notification;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import com.civicdesk.institution.InstitutionDirectory;
import com.civicdesk.institution.InstitutionRef;
import com.civicdesk.shared.tenancy.InstitutionContext;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.ClassUtils;

/**
 * The daily look at what is waiting: every {@link ReminderSource} is asked, for each
 * institution in use, one after the other.
 *
 * <p>Each source is asked in a transaction of its own that belongs to one institution, so it
 * sees that institution's records only, and one source failing costs neither the other
 * sources nor the other institutions their reminders. Nobody is signed in while this runs.
 *
 * <p>Should the application ever run as several copies, each of them will take the look. A
 * lock in the database, held for the length of the transaction, makes the others skip a
 * source that one of them is busy with, and what the first one wrote stops the rest from
 * reminding again.
 */
@Component
@EnableScheduling
@EnableConfigurationProperties(ReminderSettings.class)
class ReminderRun {

	private static final Logger log = LoggerFactory.getLogger(ReminderRun.class);

	private final List<ReminderSource> sources;

	private final InstitutionDirectory institutions;

	private final NotificationService notifications;

	private final ReminderSettings settings;

	private final TransactionTemplate transactions;

	private final EntityManager entityManager;

	private final ZoneId timeZone;

	/** @param timeZone decides which day it is, and so what is due or overdue */
	ReminderRun(List<ReminderSource> sources, InstitutionDirectory institutions, NotificationService notifications,
			ReminderSettings settings, TransactionTemplate transactions, EntityManager entityManager,
			@Value("${civicdesk.time-zone:Asia/Colombo}") String timeZone) {
		this.sources = sources;
		this.institutions = institutions;
		this.notifications = notifications;
		this.settings = settings;
		this.transactions = transactions;
		this.entityManager = entityManager;
		this.timeZone = ZoneId.of(timeZone);
	}

	@Scheduled(cron = "${civicdesk.reminders.cron:0 0 6 * * *}", zone = "${civicdesk.time-zone:Asia/Colombo}")
	void runDaily() {
		int reminded = runAsOf(Instant.now());
		log.info("Daily reminders: {} sent", reminded);
	}

	/**
	 * Takes the look as it would be taken at the given moment.
	 * @return how many reminders were written
	 */
	int runAsOf(Instant moment) {
		return runAsOf(moment, (institution) -> true);
	}

	/**
	 * Takes the look in those of the institutions in use that are asked for. A test looks at
	 * its own institutions this way, and not at everything the other tests left behind.
	 * @return how many reminders were written
	 */
	int runAsOf(Instant moment, Predicate<InstitutionRef> asked) {
		Instant asOf = moment.truncatedTo(ChronoUnit.MICROS);
		int reminded = 0;
		for (InstitutionRef institution : this.institutions.findActive().stream().filter(asked).toList()) {
			for (ReminderSource source : this.sources) {
				String name = ClassUtils.getUserClass(source).getSimpleName();
				try {
					reminded += InstitutionContext.call(institution.id(),
							() -> this.transactions.execute((status) -> ask(source, name, institution.id(), asOf)));
				}
				catch (RuntimeException ex) {
					// The other sources and institutions still get their turn, and tomorrow's
					// round tries this one again.
					log.error("Reminders from {} failed for institution {}", name, institution.code(), ex);
				}
			}
		}
		return reminded;
	}

	private int ask(ReminderSource source, String name, UUID institutionId, Instant asOf) {
		long key = institutionId.getLeastSignificantBits() ^ ((long) name.hashCode() << 32);
		Object free = this.entityManager.createNativeQuery("select pg_try_advisory_xact_lock(:key)")
			.setParameter("key", key)
			.getSingleResult();
		if (!Boolean.TRUE.equals(free)) {
			log.info("Reminders from {} are already being sent for this institution; skipped", name);
			return 0;
		}
		Round round = new Round(asOf);
		source.remind(round);
		return round.reminded;
	}

	private final class Round implements ReminderRound {

		private final Instant asOf;

		private int reminded;

		private Round(Instant asOf) {
			this.asOf = asOf;
		}

		@Override
		public Instant now() {
			return this.asOf;
		}

		@Override
		public LocalDate today() {
			return LocalDate.ofInstant(this.asOf, ReminderRun.this.timeZone);
		}

		@Override
		public ReminderSettings settings() {
			return ReminderRun.this.settings;
		}

		@Override
		public void remind(Notice notice, Collection<UUID> recipients) {
			this.reminded += ReminderRun.this.notifications.remind(notice, recipients, this.asOf,
					Duration.ofDays(ReminderRun.this.settings.repeatAfterDays()));
		}

	}

}
