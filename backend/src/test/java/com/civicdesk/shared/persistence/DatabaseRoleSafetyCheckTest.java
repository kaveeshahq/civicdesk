package com.civicdesk.shared.persistence;

import com.civicdesk.shared.persistence.DatabaseRoleSafetyCheck.RoleFacts;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class DatabaseRoleSafetyCheckTest {

	@Test
	void acceptsARestrictedRole() {
		assertThatCode(() -> DatabaseRoleSafetyCheck.verify(new RoleFacts("civicdesk_app", false, false, 0)))
			.doesNotThrowAnyException();
	}

	@Test
	void rejectsASuperuser() {
		assertThatIllegalStateException()
			.isThrownBy(() -> DatabaseRoleSafetyCheck.verify(new RoleFacts("postgres", true, false, 0)))
			.withMessageContaining("superuser");
	}

	@Test
	void rejectsARoleThatBypassesRowLevelSecurity() {
		assertThatIllegalStateException()
			.isThrownBy(() -> DatabaseRoleSafetyCheck.verify(new RoleFacts("sneaky", false, true, 0)))
			.withMessageContaining("BYPASSRLS");
	}

	@Test
	void rejectsARoleThatOwnsTables() {
		assertThatIllegalStateException()
			.isThrownBy(() -> DatabaseRoleSafetyCheck.verify(new RoleFacts("civicdesk_owner", false, false, 3)))
			.withMessageContaining("owns 3 table(s)");
	}

	@Test
	void rejectsAnUnknownRole() {
		assertThatIllegalStateException().isThrownBy(() -> DatabaseRoleSafetyCheck.verify(null));
	}

}
