package com.civicdesk.shared.tenancy;

import java.sql.PreparedStatement;
import java.util.UUID;

import com.civicdesk.shared.security.AuthenticatedUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.Session;

import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionDefinition;

/**
 * Tells the database who each transaction is for.
 *
 * <p>Right after a transaction begins, two PostgreSQL settings are stored for that
 * transaction only: {@code app.institution_id}, the institution the work is being done for,
 * and {@code app.user_id}, the signed-in user. The row-level security policies on
 * institution-owned tables compare rows against them. PostgreSQL discards the settings
 * itself when the transaction ends, so nothing can carry over to whoever uses the connection
 * next.
 *
 * <p>A transaction with no institution and no user sets nothing, and the policies then match
 * no rows.
 *
 * <p>This is the second layer of isolation. The first is Hibernate's own filtering (see
 * {@link InstitutionScopedEntity}); this one still holds when a query bypasses Hibernate.
 */
class InstitutionAwareTransactionManager extends JpaTransactionManager {

	private static final String ANNOUNCE = "SELECT set_config('app.institution_id', ?, true),"
			+ " set_config('app.user_id', ?, true)";

	InstitutionAwareTransactionManager(EntityManagerFactory entityManagerFactory) {
		super(entityManagerFactory);
	}

	@Override
	protected void doBegin(Object transaction, TransactionDefinition definition) {
		super.doBegin(transaction, definition);
		UUID institutionId = InstitutionContext.current().orElse(null);
		UUID userId = signedInUserId();
		if (institutionId == null && userId == null) {
			return;
		}
		try {
			announce(institutionId, userId);
		}
		catch (RuntimeException ex) {
			// The transaction has started but must not be used: without the settings it
			// would run as nobody. Undo the begin so nothing is left bound to this thread.
			abandon(transaction, ex);
			throw ex;
		}
	}

	private static UUID signedInUserId() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.getPrincipal() instanceof AuthenticatedUser user) {
			return user.userId();
		}
		return null;
	}

	private void announce(UUID institutionId, UUID userId) {
		currentEntityManager().unwrap(Session.class).doWork((connection) -> {
			try (PreparedStatement statement = connection.prepareStatement(ANNOUNCE)) {
				// An empty value means "none"; the database functions read it as NULL.
				statement.setString(1, (institutionId != null) ? institutionId.toString() : "");
				statement.setString(2, (userId != null) ? userId.toString() : "");
				statement.execute();
			}
		});
	}

	private void abandon(Object transaction, RuntimeException cause) {
		try {
			EntityManager entityManager = currentEntityManager();
			if (entityManager.getTransaction().isActive()) {
				entityManager.getTransaction().rollback();
			}
		}
		catch (RuntimeException rollbackFailure) {
			cause.addSuppressed(rollbackFailure);
		}
		finally {
			doCleanupAfterCompletion(transaction);
		}
	}

	private EntityManager currentEntityManager() {
		EntityManager entityManager = EntityManagerFactoryUtils
			.getTransactionalEntityManager(obtainEntityManagerFactory());
		if (entityManager == null) {
			throw new IllegalStateException("No transactional EntityManager is bound to the current thread");
		}
		return entityManager;
	}

}
