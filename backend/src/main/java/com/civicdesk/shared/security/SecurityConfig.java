package com.civicdesk.shared.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * The single HTTP security policy for the application. It is default-deny: a path is reachable
 * only if it is listed here, so a new endpoint is closed until someone deliberately opens it.
 *
 * <p>Sign-in creates a server-side session. The browser holds only a session cookie that
 * scripts cannot read. Because the browser sends that cookie automatically, every request
 * that changes something must also carry a CSRF token, which a page on another site has no
 * way to obtain.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

	public static final String LOGIN_PATH = "/api/v1/auth/login";

	public static final String LOGOUT_PATH = "/api/v1/auth/logout";

	public static final String CSRF_PATH = "/api/v1/auth/csrf";

	public static final String CURRENT_USER_PATH = "/api/v1/auth/me";

	/** The request header that must carry the CSRF token. */
	static final String CSRF_HEADER = "X-XSRF-TOKEN";

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, AuthenticationEntryPoint authenticationEntryPoint,
			AccessDeniedHandler accessDeniedHandler,
			@Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver,
			SecurityContextRepository securityContextRepository, CsrfTokenRepository csrfTokenRepository,
			ObjectProvider<UserDetailsService> userDetailsService,
			ObjectProvider<InstitutionAccessResolver> institutionAccessResolver,
			@Value("${server.servlet.session.cookie.name:JSESSIONID}") String sessionCookieName) throws Exception {
		http.securityContext((context) -> context.securityContextRepository(securityContextRepository))
			// The token travels in a cookie the front end can read and must be sent back in the
			// X-XSRF-TOKEN header.
			.csrf((csrf) -> csrf.spa().csrfTokenRepository(csrfTokenRepository))
			.formLogin(AbstractHttpConfigurer::disable)
			.httpBasic(AbstractHttpConfigurer::disable)
			// Never remember "where the user was going": that would create a session for
			// every anonymous visitor. The cache must be replaced, not just switched off,
			// because the 401 handling falls back to a session-backed one otherwise.
			.requestCache((cache) -> cache.requestCache(new NullRequestCache()))
			.logout((logout) -> logout.logoutUrl(LOGOUT_PATH)
				.logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT))
				.deleteCookies(sessionCookieName))
			.addFilterBefore(new JsonOnlyWriteFilter(resolver, CSRF_HEADER), CsrfFilter.class)
			.authorizeHttpRequests((requests) -> requests
				.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
				// Reachable only where springdoc is switched on (the local profile); otherwise 404.
				.requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").permitAll()
				.requestMatchers(HttpMethod.GET, CSRF_PATH).permitAll()
				.requestMatchers(HttpMethod.POST, LOGIN_PATH).permitAll()
				.requestMatchers(HttpMethod.GET, CURRENT_USER_PATH).authenticated()
				// An invitation link is opened by someone who may not have an account yet.
				.requestMatchers(HttpMethod.POST, "/api/v1/invitations/lookup", "/api/v1/invitations/accept")
				.permitAll()
				.requestMatchers("/api/v1/me/**").authenticated()
				.requestMatchers("/api/v1/platform/**").hasAuthority(Authorities.PLATFORM_INSTITUTION_MANAGE)
				// Being signed in is only the first condition here. InstitutionContextFilter then
				// requires active membership of the institution in the URL, and each endpoint
				// requires a permission held within it.
				.requestMatchers(InstitutionContextFilter.PATH_PREFIX + "**").authenticated()
				.anyRequest().denyAll())
			.exceptionHandling((exceptions) -> exceptions.authenticationEntryPoint(authenticationEntryPoint)
				.accessDeniedHandler(accessDeniedHandler));
		// Order matters, and filters added before the same filter run in the order they are
		// added: first bring the signed-in user up to date, then decide what they are within
		// the institution, and only then apply the authorization rules above.
		userDetailsService.ifAvailable((users) -> http.addFilterBefore(new CurrentUserRefreshFilter(users),
				AuthorizationFilter.class));
		institutionAccessResolver.ifAvailable((access) -> http
			.addFilterBefore(new InstitutionContextFilter(access, resolver), AuthorizationFilter.class));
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

	/** Checks an email and password against the stored accounts. Used by {@link SessionLogin}. */
	@Bean
	AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
		return configuration.getAuthenticationManager();
	}

	/** Where the signed-in user is kept between requests: in the server-side session. */
	@Bean
	SecurityContextRepository securityContextRepository() {
		return new HttpSessionSecurityContextRepository();
	}

	@Bean
	CsrfTokenRepository csrfTokenRepository() {
		CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
		repository.setCookieCustomizer((cookie) -> cookie.sameSite("Lax"));
		repository.setHeaderName(CSRF_HEADER);
		return repository;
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
