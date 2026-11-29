package com.civicdesk.identity;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

	/** @param email must already be normalised with {@link UserAccount#normalizeEmail} */
	Optional<UserAccount> findByEmail(String email);

}
