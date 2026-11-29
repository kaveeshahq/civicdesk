package com.civicdesk.shared.security;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * The single HTTP security policy for the application. It is default-deny: a path is reachable
 * only if it is listed here, so a new endpoint is closed until someone deliberately opens it.
 *
 * <p>Phase 1 has no way to sign in, so every path except the health check and the API
 * documentation answers 401. Phase 2 adds platform-administrator authentication and opens
 * {@code /api/v1/platform/**} to that authority.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, AuthenticationEntryPoint authenticationEntryPoint,
			AccessDeniedHandler accessDeniedHandler) throws Exception {
		http
			// No server-side session and no cookies: nothing for a cross-site request to ride on.
			// CSRF protection returns in Phase 3 together with cookie-based sign-in.
			.sessionManagement((session) -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.csrf(AbstractHttpConfigurer::disable)
			.formLogin(AbstractHttpConfigurer::disable)
			.httpBasic(AbstractHttpConfigurer::disable)
			.logout(AbstractHttpConfigurer::disable)
			.requestCache(AbstractHttpConfigurer::disable)
			.authorizeHttpRequests((requests) -> requests
				.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
				// Reachable only where springdoc is switched on (the local profile); otherwise 404.
				.requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").permitAll()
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
	 * There are no user accounts in Phase 1. Declaring this stops Spring Boot from creating its
	 * default in-memory user and printing a generated password to the log. The identity module
	 * replaces it in Phase 2.
	 */
	@Bean
	UserDetailsService userDetailsService() {
		return (username) -> {
			throw new UsernameNotFoundException("No user accounts exist yet");
		};
	}

}
