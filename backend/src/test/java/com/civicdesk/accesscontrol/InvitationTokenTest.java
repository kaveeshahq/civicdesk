package com.civicdesk.accesscontrol;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class InvitationTokenTest {

	private static final UUID INSTITUTION = UUID.fromString("0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c");

	@Test
	void aGeneratedTokenCanBeReadBackFromItsText() {
		InvitationToken token = InvitationToken.generate(INSTITUTION);

		assertThat(InvitationToken.parse(token.value())).contains(token);
		assertThat(token.value()).startsWith(INSTITUTION + ".").hasSize(36 + 1 + 43);
	}

	@Test
	void everyTokenIsDifferent() {
		Set<String> secrets = new HashSet<>();
		for (int i = 0; i < 1000; i++) {
			secrets.add(InvitationToken.generate(INSTITUTION).secret());
		}

		assertThat(secrets).hasSize(1000);
	}

	@Test
	void theStoredHashIsNotTheSecretAndIsTheSameEveryTime() {
		InvitationToken token = InvitationToken.generate(INSTITUTION);

		assertThat(token.hash()).hasSize(64).matches("[0-9a-f]+").doesNotContain(token.secret());
		assertThat(token.hash()).isEqualTo(InvitationToken.parse(token.value()).orElseThrow().hash());
		assertThat(InvitationToken.generate(INSTITUTION).hash()).isNotEqualTo(token.hash());
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", "nonsense", "0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c",
			"0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c.", "0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c.tooshort",
			"not-a-uuid-not-a-uuid-not-a-uuid-123.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
			"0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA!",
			"0193a5c2-7d1e-7c3a-9f4b-2a6d8e1f0b3c.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" })
	void anythingOfTheWrongShapeIsRejected(String value) {
		assertThat(InvitationToken.parse(value)).isEmpty();
	}

	@Test
	void printingATokenDoesNotRevealTheSecret() {
		InvitationToken token = InvitationToken.generate(INSTITUTION);

		assertThat(token.toString()).doesNotContain(token.secret());
	}

}
