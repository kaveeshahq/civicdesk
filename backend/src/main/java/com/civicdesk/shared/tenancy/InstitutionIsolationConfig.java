package com.civicdesk.shared.tenancy;

import jakarta.persistence.EntityManagerFactory;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

/** Replaces Spring Boot's default transaction manager with the institution-aware one. */
@Configuration(proxyBeanMethods = false)
class InstitutionIsolationConfig {

	@Bean
	PlatformTransactionManager transactionManager(EntityManagerFactory entityManagerFactory) {
		return new InstitutionAwareTransactionManager(entityManagerFactory);
	}

}
