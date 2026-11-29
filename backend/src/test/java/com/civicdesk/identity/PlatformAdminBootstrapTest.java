package com.civicdesk.identity;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PlatformAdminBootstrapTest {

	private static final String STRONG_PASSWORD = "a-long-enough-password";

	private final UserAccountRepository accounts = mock(UserAccountRepository.class);

	private final PlatformAdminGrantRepository grants = mock(PlatformAdminGrantRepository.class);

	private final PasswordEncoder passwordEncoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();

	private TransactionTemplate transactionTemplate;

	@BeforeEach
	void setUp() {
		PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
		when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
		this.transactionTemplate = new TransactionTemplate(transactionManager);
		when(this.accounts.save(any(UserAccount.class))).thenAnswer((invocation) -> {
			UserAccount saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", UUID.randomUUID());
			return saved;
		});
	}

	private void runWith(String email, String password) {
		new PlatformAdminBootstrap(new BootstrapPlatformAdminProperties(email, password, "Platform Administrator"),
				this.accounts, this.grants, this.passwordEncoder, this.transactionTemplate)
			.run(new DefaultApplicationArguments());
	}

	@Test
	void createsTheFirstAdministratorOnAnEmptySystem() {
		when(this.grants.count()).thenReturn(0L);
		when(this.accounts.findByEmail("admin@example.test")).thenReturn(Optional.empty());

		runWith("  Admin@Example.Test ", STRONG_PASSWORD);

		ArgumentCaptor<UserAccount> account = ArgumentCaptor.forClass(UserAccount.class);
		verify(this.accounts).save(account.capture());
		assertThat(account.getValue().getEmail()).isEqualTo("admin@example.test");
		assertThat(account.getValue().isEnabled()).isTrue();
		assertThat(account.getValue().getPasswordHash()).isNotEqualTo(STRONG_PASSWORD).startsWith("{bcrypt}");
		assertThat(this.passwordEncoder.matches(STRONG_PASSWORD, account.getValue().getPasswordHash())).isTrue();

		ArgumentCaptor<PlatformAdminGrant> grant = ArgumentCaptor.forClass(PlatformAdminGrant.class);
		verify(this.grants).save(grant.capture());
		assertThat(grant.getValue().getUserId()).isEqualTo(account.getValue().getId());
		assertThat(grant.getValue().isActive()).isTrue();
	}

	/**
	 * The count includes revoked grants. If the last administrator is revoked, credentials
	 * left in the environment must not quietly create a new one.
	 */
	@Test
	void doesNothingOnceAnyGrantHasEverExisted() {
		when(this.grants.count()).thenReturn(1L);

		runWith("admin@example.test", STRONG_PASSWORD);

		verify(this.accounts, never()).save(any());
		verify(this.grants, never()).save(any());
	}

	@Test
	void doesNothingWhenNoCredentialsAreConfigured() {
		when(this.grants.count()).thenReturn(0L);

		runWith("", "");

		verify(this.accounts, never()).save(any());
		verify(this.grants, never()).save(any());
	}

	@Test
	void refusesAShortPassword() {
		when(this.grants.count()).thenReturn(0L);

		assertThatIllegalStateException().isThrownBy(() -> runWith("admin@example.test", "short"))
			.withMessageContaining("at least 12 characters");
		verify(this.accounts, never()).save(any());
	}

	@Test
	void refusesAMissingPasswordWhenOnlyTheEmailIsSet() {
		when(this.grants.count()).thenReturn(0L);

		assertThatIllegalStateException().isThrownBy(() -> runWith("admin@example.test", ""));
		verify(this.accounts, never()).save(any());
	}

	@Test
	void refusesSomethingThatIsNotAnEmailAddress() {
		when(this.grants.count()).thenReturn(0L);

		assertThatIllegalStateException().isThrownBy(() -> runWith("not-an-email", STRONG_PASSWORD))
			.withMessageContaining("valid email");
		verify(this.accounts, never()).save(any());
	}

	@Test
	void neverPromotesAnAccountThatAlreadyExists() {
		when(this.grants.count()).thenReturn(0L);
		when(this.accounts.findByEmail("admin@example.test"))
			.thenReturn(Optional.of(UserAccount.create("admin@example.test", "Someone", null)));

		assertThatIllegalStateException().isThrownBy(() -> runWith("admin@example.test", STRONG_PASSWORD))
			.withMessageContaining("already exists");
		verify(this.accounts, never()).save(any());
		verify(this.grants, never()).save(any());
	}

	@Test
	void propertiesNeverPrintThePassword() {
		assertThat(new BootstrapPlatformAdminProperties("admin@example.test", STRONG_PASSWORD, "Admin").toString())
			.doesNotContain(STRONG_PASSWORD);
	}

}
