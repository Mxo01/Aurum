package com.backend.aurum.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.backend.aurum.infrastructure.mcp.McpScopes;
import com.backend.aurum.infrastructure.mcp.McpSettings;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

class SecurityFilterChainTest {

	private static final String OPENID_CONFIGURATION_PATH = "/.well-known/openid-configuration";

	private static final String JWKS_PATH = "/jwks";

	private static final String WEB_AUDIENCE = "https://api.aurum-networth.com";

	private static final String MCP_AUDIENCE = "https://mcp.aurum-networth.com";

	private static final String ALLOWED_WEB_ORIGIN = "https://app.aurum-networth.com";

	private static final String ALLOWED_MCP_ORIGIN = "https://mcp.aurum-networth.com";

	private static final String DISALLOWED_ORIGIN = "https://evil.example";

	private static final String BEARER_TOKEN_HEADER = "Authorization";

	private static final String CORS_ORIGIN_HEADER = "Origin";

	private static final String CORS_REQUEST_METHOD_HEADER = "Access-Control-Request-Method";

	private static final String CORS_ALLOW_ORIGIN_HEADER = "Access-Control-Allow-Origin";

	private static final String WWW_AUTHENTICATE_HEADER = "WWW-Authenticate";

	private static final String TOKEN_VALUE = "test-token";

	private static final String TOKEN_SUBJECT = "auth0|testuser";

	private static final String JWK_KEY_ID = "test-key";

	private static final String GET_METHOD = "GET";

	private static final String OPTIONS_METHOD = "OPTIONS";

	private static final String POST_METHOD = "POST";

	private static final String METADATA_PATH = "/.well-known/oauth-protected-resource";

	private static final String PROTECTED_RESOURCE_PATH = "/assets";

	private static final String MCP_PATH = "/mcp";

	private static String jwksKeySet;

	private static HttpServer issuerServer;

	private static AnnotationConfigWebApplicationContext context;

	private static String issuerUri;

	private static FilterChainProxy testSubject;

	@BeforeAll
	static void startApplicationContext() throws IOException {
		jwksKeySet = jwksKeySet();
		issuerServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		issuerUri = "http://127.0.0.1:" + issuerServer.getAddress().getPort();
		issuerServer.createContext(OPENID_CONFIGURATION_PATH, exchange ->
			respondWith(exchange, openIdConfiguration())
		);
		issuerServer.createContext(JWKS_PATH, exchange -> respondWith(exchange, jwksKeySet));
		issuerServer.start();

		context = new AnnotationConfigWebApplicationContext();
		context.setServletContext(new MockServletContext());
		context
			.getEnvironment()
			.getPropertySources()
			.addFirst(
				new MapPropertySource(
					"security-test",
					Map.of(
						"spring.security.oauth2.resourceserver.jwt.issuer-uri",
						issuerUri,
						"spring.security.oauth2.resourceserver.jwt.audiences",
						WEB_AUDIENCE,
						"cors.allowed-origins",
						ALLOWED_WEB_ORIGIN,
						"mcp.allowed-origins",
						ALLOWED_MCP_ORIGIN + ", "
					)
				)
			);
		context.register(SecurityConfig.class, TestDependencies.class);
		context.refresh();
		testSubject = context.getBean(FilterChainProxy.class);
	}

	@AfterAll
	static void stopApplicationContext() {
		if (context != null) {
			context.close();
		}
		if (issuerServer != null) {
			issuerServer.stop(0);
		}
	}

	@Test
	void protectedResourceMetadataIsServedWithoutAuthentication() throws Exception {
		// WHEN
		MockHttpServletResponse expectedResponse = perform(GET_METHOD, METADATA_PATH, Map.of());

		// THEN
		assertThat(expectedResponse.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
	}

	@Test
	void protectedResourceMetadataSubPathsAreServedWithoutAuthentication() throws Exception {
		// WHEN
		MockHttpServletResponse expectedResponse = perform(
			GET_METHOD,
			METADATA_PATH + MCP_PATH,
			Map.of()
		);

		// THEN
		assertThat(expectedResponse.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
	}

	@Test
	void apiDocsAndHealthArePublic() throws Exception {
		// WHEN / THEN
		assertThat(perform(GET_METHOD, "/v3/api-docs", Map.of()).getStatus()).isEqualTo(
			HttpServletResponse.SC_OK
		);
		assertThat(perform(GET_METHOD, "/swagger-ui/index.html", Map.of()).getStatus()).isEqualTo(
			HttpServletResponse.SC_OK
		);
		assertThat(perform(GET_METHOD, "/actuator/health", Map.of()).getStatus()).isEqualTo(
			HttpServletResponse.SC_OK
		);
		assertThat(perform(GET_METHOD, "/error", Map.of()).getStatus()).isEqualTo(
			HttpServletResponse.SC_OK
		);
	}

	@Test
	void businessPathsRequireAuthentication() throws Exception {
		// WHEN
		MockHttpServletResponse expectedResponse = perform(
			GET_METHOD,
			PROTECTED_RESOURCE_PATH,
			Map.of()
		);

		// THEN
		assertThat(expectedResponse.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
		assertThat(expectedResponse.getHeader(WWW_AUTHENTICATE_HEADER)).startsWith("Bearer");
	}

	@Test
	void mcpRequiresAuthenticationAndAdvertisesItsResourceMetadata() throws Exception {
		// WHEN
		MockHttpServletResponse expectedResponse = perform(GET_METHOD, MCP_PATH, Map.of());

		// THEN
		assertThat(expectedResponse.getStatus()).isEqualTo(HttpServletResponse.SC_UNAUTHORIZED);
		assertThat(expectedResponse.getHeader(WWW_AUTHENTICATE_HEADER))
			.contains("realm=\"aurum-mcp\"")
			.contains("resource_metadata=")
			.contains("scope=\"mcp:read mcp:write\"");
	}

	@Test
	void mcpCorsAllowsTheConfiguredOrigin() throws Exception {
		// WHEN
		MockHttpServletResponse expectedResponse = perform(
			OPTIONS_METHOD,
			MCP_PATH,
			Map.of(CORS_ORIGIN_HEADER, ALLOWED_MCP_ORIGIN, CORS_REQUEST_METHOD_HEADER, POST_METHOD)
		);

		// THEN
		assertThat(expectedResponse.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
		assertThat(expectedResponse.getHeader(CORS_ALLOW_ORIGIN_HEADER)).isEqualTo(ALLOWED_MCP_ORIGIN);
	}

	@Test
	void mcpCorsRejectsAnUnconfiguredOrigin() throws Exception {
		// WHEN
		MockHttpServletResponse expectedResponse = perform(
			OPTIONS_METHOD,
			MCP_PATH,
			Map.of(CORS_ORIGIN_HEADER, DISALLOWED_ORIGIN, CORS_REQUEST_METHOD_HEADER, POST_METHOD)
		);

		// THEN
		assertThat(expectedResponse.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
	}

	@Test
	void webCorsAllowsTheConfiguredOrigin() throws Exception {
		// WHEN
		MockHttpServletResponse expectedResponse = perform(
			OPTIONS_METHOD,
			PROTECTED_RESOURCE_PATH,
			Map.of(CORS_ORIGIN_HEADER, ALLOWED_WEB_ORIGIN, CORS_REQUEST_METHOD_HEADER, GET_METHOD)
		);

		// THEN
		assertThat(expectedResponse.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
		assertThat(expectedResponse.getHeader(CORS_ALLOW_ORIGIN_HEADER)).isEqualTo(ALLOWED_WEB_ORIGIN);
	}

	@Test
	void webJwtDecoderAcceptsATokenForTheWebAudience() {
		// WHEN
		OAuth2TokenValidatorResult expectedResult = validatorOf("jwtDecoder").validate(
			tokenFor(issuerUri, WEB_AUDIENCE)
		);

		// THEN
		assertThat(expectedResult.hasErrors()).isFalse();
	}

	@Test
	void webJwtDecoderRejectsATokenForAnotherAudience() {
		// WHEN
		OAuth2TokenValidatorResult expectedResult = validatorOf("jwtDecoder").validate(
			tokenFor(issuerUri, MCP_AUDIENCE)
		);

		// THEN
		assertThat(expectedResult.hasErrors()).isTrue();
	}

	@Test
	void webJwtDecoderRejectsATokenWithoutAnAudience() {
		// WHEN
		Jwt mockToken = Jwt.withTokenValue(TOKEN_VALUE)
			.header("alg", "none")
			.subject(TOKEN_SUBJECT)
			.issuer(issuerUri)
			.build();
		OAuth2TokenValidatorResult expectedResult = validatorOf("jwtDecoder").validate(mockToken);

		// THEN
		assertThat(expectedResult.hasErrors()).isTrue();
	}

	@Test
	void webJwtDecoderAudiencePredicateRejectsANullAudience() {
		// GIVEN
		Predicate<Collection<String>> mockAudiencePredicate = audiencePredicateOf("jwtDecoder");

		// WHEN
		boolean expectedAccepted = mockAudiencePredicate.test(null);

		// THEN
		assertThat(expectedAccepted).isFalse();
	}

	@Test
	void webJwtDecoderRejectsATokenFromAnotherIssuer() {
		// WHEN
		OAuth2TokenValidatorResult expectedResult = validatorOf("jwtDecoder").validate(
			tokenFor("https://other.example", WEB_AUDIENCE)
		);

		// THEN
		assertThat(expectedResult.hasErrors()).isTrue();
	}

	@Test
	void mcpJwtDecoderAcceptsOnlyTheMcpAudience() {
		// WHEN
		OAuth2TokenValidatorResult expectedMcpResult = validatorOf("mcpJwtDecoder").validate(
			tokenFor(issuerUri, MCP_AUDIENCE)
		);
		OAuth2TokenValidatorResult expectedWebResult = validatorOf("mcpJwtDecoder").validate(
			tokenFor(issuerUri, WEB_AUDIENCE)
		);

		// THEN
		assertThat(expectedMcpResult.hasErrors()).isFalse();
		assertThat(expectedWebResult.hasErrors()).isTrue();
	}

	private static MockHttpServletResponse perform(
		String method,
		String path,
		Map<String, String> headers
	) throws Exception {
		MockHttpServletRequest mockRequest = new MockHttpServletRequest(method, path);
		mockRequest.setServletPath(path);
		headers.forEach(mockRequest::addHeader);
		MockHttpServletResponse expectedResponse = new MockHttpServletResponse();

		testSubject.doFilter(mockRequest, expectedResponse, (request, response) ->
			((HttpServletResponse) response).setStatus(HttpServletResponse.SC_OK)
		);

		return expectedResponse;
	}

	private static Jwt tokenFor(String issuer, String audience) {
		return Jwt.withTokenValue(TOKEN_VALUE)
			.header("alg", "none")
			.subject(TOKEN_SUBJECT)
			.issuer(issuer)
			.audience(List.of(audience))
			.build();
	}

	@SuppressWarnings("unchecked")
	private static OAuth2TokenValidator<Jwt> validatorOf(String decoderBeanName) {
		JwtDecoder mockDecoder = context.getBean(decoderBeanName, JwtDecoder.class);
		return (OAuth2TokenValidator<Jwt>) ReflectionTestUtils.getField(mockDecoder, "jwtValidator");
	}

	@SuppressWarnings("unchecked")
	private static Predicate<Collection<String>> audiencePredicateOf(String decoderBeanName) {
		Collection<OAuth2TokenValidator<Jwt>> mockDelegates = (Collection<
			OAuth2TokenValidator<Jwt>
		>) ReflectionTestUtils.getField(validatorOf(decoderBeanName), "tokenValidators");
		JwtClaimValidator<Collection<String>> mockAudienceValidator = mockDelegates
			.stream()
			.filter(JwtClaimValidator.class::isInstance)
			.map(validator -> (JwtClaimValidator<Collection<String>>) validator)
			.findFirst()
			.orElseThrow();
		return (Predicate<Collection<String>>) ReflectionTestUtils.getField(
			mockAudienceValidator,
			"test"
		);
	}

	private static String jwksKeySet() {
		try {
			RSAKey mockKey = new RSAKeyGenerator(2048)
				.keyID(JWK_KEY_ID)
				.algorithm(JWSAlgorithm.RS256)
				.generate();
			return new JWKSet(mockKey.toPublicJWK()).toString();
		} catch (JOSEException e) {
			throw new IllegalStateException(e);
		}
	}

	private static String openIdConfiguration() {
		return ("{\"issuer\":\"" + issuerUri + "\",\"jwks_uri\":\"" + issuerUri + JWKS_PATH + "\"}");
	}

	private static void respondWith(HttpExchange exchange, String body) throws IOException {
		byte[] payload = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().add("Content-Type", "application/json");
		exchange.sendResponseHeaders(200, payload.length);
		exchange.getResponseBody().write(payload);
		exchange.close();
	}

	@Configuration(proxyBeanMethods = false)
	static class TestDependencies {

		@Bean
		static PropertySourcesPlaceholderConfigurer propertySourcesPlaceholderConfigurer() {
			return new PropertySourcesPlaceholderConfigurer();
		}

		@Bean
		static JwtConverter jwtConverter() {
			return mock(JwtConverter.class);
		}

		@Bean
		static McpSettings mcpSettings() {
			return new McpSettings("https://api.test.com/mcp", MCP_AUDIENCE, issuerUri, WEB_AUDIENCE);
		}

		@Bean
		static McpBearerAuthenticationEntryPoint mcpBearerAuthenticationEntryPoint() {
			return new McpBearerAuthenticationEntryPoint(
				mcpSettings(),
				new McpScopes("mcp:read", "mcp:write")
			);
		}
	}
}
