package com.civicdesk.shared.tenancy;

import java.sql.PreparedStatement;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.Session;

import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.TransactionDefinition;

/**
 * Tells the database which institution each transaction is for.
 *
 * <p>Right after a transaction begins, the current institution's id is stored in the
 * PostgreSQL setting {@code app.institution_id}, for that transaction only. The row-level
 * security policies on institution-owned tables compare rows against it. PostgreSQL discards
 * the setting itself when the transaction ends, so nothing can carry over to whoever uses
 * the connection next.
 *
 * <p>A transaction with no institution sets nothing, and the policies then match no rows.
 *
 * <p>This is the second layer of isolation. The first is Hibernate's own filtering (see
 * {@link InstitutionScopedEntity}); this one still holds when a query bypasses Hibernate.
 */
class InstitutionAwareTransactionManager extends JpaTransactionManager {

	private static final String SET_INSTITUTION = "SELECT set_config('app.institution_id', ?, true)";

	InstitutionAwareTransactionManager(EntityManagerFactory entityManagerFactory) {
		super(entityManagerFactory);
	}

	@Override
	protected void doBegin(Object transaction, TransactionDefinition definition) {
		super.doBegin(transaction, definition);
		UUID institutionId = InstitutionContext.current().orElse(null);
		if (institutionId == null) {
			return;
		}
		try {
			announceInstitution(institutionId);
		}
		catch (RuntimeException ex) {
			// The transaction has started but must not be used: without the setting it would
			// run with no institution. Undo the begin so nothing is left bound to this thread.
			abandon(transaction, ex);
			throw ex;
		}
	}

	private void announceInstitution(UUID institutionId) {
		currentEntityManager().unwrap(Session.class).doWork((connection) -> {
			try (PreparedStatement statement = connection.prepareStatement(SET_INSTITUTION)) {
				statement.setString(1, institutionId.toString());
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
