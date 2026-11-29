package com.civicdesk.shared.tenancy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InstitutionContextTest {

	private static final UUID A = UUID.fromString("0193a5c2-0000-7000-8000-00000000000a");

	private static final UUID B = UUID.fromString("0193a5c2-0000-7000-8000-00000000000b");

	@Test
	void thereIsNoInstitutionByDefault() {
		assertThat(InstitutionContext.current()).isEmpty();
	}

	@Test
	void institutionIsSetOnlyInsideTheBlock() {
		InstitutionContext.run(A, () -> assertThat(InstitutionContext.current()).contains(A));

		assertThat(InstitutionContext.current()).isEmpty();
	}

	@Test
	void resultOfTheBlockIsReturned() {
		UUID seen = InstitutionContext.call(A, () -> InstitutionContext.current().orElseThrow());

		assertThat(seen).isEqualTo(A);
	}

	@Test
	void institutionIsClearedEvenWhenTheBlockFails() {
		assertThatThrownBy(() -> InstitutionContext.run(A, () -> {
			throw new IllegalArgumentException("boom");
		})).isInstanceOf(IllegalArgumentException.class);

		assertThat(InstitutionContext.current()).isEmpty();
	}

	@Test
	void nestingForTheSameInstitutionIsAllowed() {
		InstitutionContext.run(A,
				() -> InstitutionContext.run(A, () -> assertThat(InstitutionContext.current()).contains(A)));
	}

	@Test
	void switchingToAnotherInstitutionInsideABlockIsRefused() {
		InstitutionContext.run(A, () -> {
			assertThatIllegalStateException().isThrownBy(() -> InstitutionContext.run(B, () -> {
			})).withMessageContaining("switching to another institution");
			assertThat(InstitutionContext.current()).contains(A);
		});
	}

	@Test
	void aMissingOrPlaceholderInstitutionIsRefused() {
		assertThatIllegalArgumentException().isThrownBy(() -> InstitutionContext.run(null, () -> {
		}));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> InstitutionContext.run(InstitutionContext.NO_INSTITUTION, () -> {
			}));
	}

	@Test
	void institutionIsNotSharedWithOtherThreads() throws Exception {
		UUID[] seenOnOtherThread = new UUID[1];

		InstitutionContext.run(A, () -> {
			Thread other = new Thread(() -> seenOnOtherThread[0] = InstitutionContext.current().orElse(null));
			other.start();
			try {
				other.join();
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
		});

		assertThat(seenOnOtherThread[0]).isNull();
	}

}
