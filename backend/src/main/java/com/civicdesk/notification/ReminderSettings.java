package com.civicdesk.notification;

import jakarta.validation.constraints.Min;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * How long things may wait before somebody is reminded. The same for every institution.
 *
 * @param decisionWaitDays how many days a procurement request may wait for a decision
 * @param staleCaseDays how many days an open case may go without anything happening on it
 * @param transferWaitDays how many days an item may be on its way
 * @param warrantyNoticeDays how many days before a warranty ends its keepers are told
 * @param repeatAfterDays how many days pass before somebody is reminded of the same thing
 * again, if it is still waiting
 */
@Validated
@ConfigurationProperties("civicdesk.reminders")
public record ReminderSettings(@DefaultValue("3") @Min(1) int decisionWaitDays,
		@DefaultValue("7") @Min(1) int staleCaseDays, @DefaultValue("7") @Min(1) int transferWaitDays,
		@DefaultValue("30") @Min(1) int warrantyNoticeDays, @DefaultValue("7") @Min(1) int repeatAfterDays) {
}
