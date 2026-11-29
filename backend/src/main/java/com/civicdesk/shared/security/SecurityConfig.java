package com.civicdesk.shared.security;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * The single HTTP security policy for the application. It is default-deny: a path is reachable
 * only if it is listed here, so a new endpoint is closed until someone deliberately opens it.
 *
 * <p>Sign-in is HTTP Basic for now, checked on every request with no server-side session.
 * That is a stopgap for Phase 2, where the only users are Platform Administrators calling the
 * API directly. Phase 3 replaces it with a session cookie and CSRF protection for the
 * browser application; the authorization rules below stay as they are.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, AuthenticationEntryPoint authenticationEntryPoint,
			AccessDeniedHandler accessDeniedHandler,
			@Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) throws Exception {
		http
			// No server-side session and no cookies: nothing for a cross-site request to ride on.
			.sessionManagement((session) -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.csrf(AbstractHttpConfigurer::disable)
			.formLogin(AbstractHttpConfigurer::disable)
			.logout(AbstractHttpConfigurer::disable)
			.requestCache(AbstractHttpConfigurer::disable)
			// The custom entry point answers 401 without a "WWW-Authenticate" header, so a
			// browser never shows its own password prompt or remembers the credentials.
			.httpBasic((basic) -> basic.authenticationEntryPoint(authenticationEntryPoint))
			.addFilterBefore(new JsonOnlyWriteFilter(resolver), BasicAuthenticationFilter.class)
			.authorizeHttpRequests((requests) -> requests
				.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
				// Reachable only where springdoc is switched on (the local profile); otherwise 404.
				.requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").permitAll()
				.requestMatchers("/api/v1/platform/**").hasAuthority(Authorities.PLATFORM_INSTITUTION_MANAGE)
				.anyRequest().denyAll())
			.exceptionHandling((exceptions) -> exceptions.authenticationEntryPoint(authenticationEntryPoint)
				.accessDeniedHandler(accessDeniedHandler));
		return http.build();
	}

	/**
	 * Hands 401s raised in the filter chain to the MVC exception handling, so they are rendered
	 * by the same code as every other error.
	 */
	@Bean
	AuthenticationEntryPoint authenticationEntryPoint(
			@Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
		return (request, response, exception) -> resolver.resolveException(request, response, null, exception);
	}

	/** Same as above, for 403s. */
	@Bean
	AccessDeniedHandler accessDeniedHandler(@Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
		return (request, response, exception) -> resolver.resolveException(request, response, null, exception);
	}

	/**
	 * Hashes passwords with bcrypt and labels each hash with its algorithm, so the algorithm
	 * can be upgraded later without invalidating existing passwords.
	 */
	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

}
