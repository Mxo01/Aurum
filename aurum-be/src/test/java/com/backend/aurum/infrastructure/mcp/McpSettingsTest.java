package com.backend.aurum.infrastructure.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URISyntaxException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class McpSettingsTest {

	private static final String RESOURCE_URL = "https://api.test.com/mcp";
	private static final String MCP_AUDIENCE = "https://mcp.test.com";
	private static final String ISSUER = "https://auth.test.com/";
	private static final String WEB_AUDIENCE = "https://web.test.com";
	private static final String OTHER_WEB_AUDIENCE = "https://app.test.com";
	private static final String AUDIENCE_COLLISION =
		"mcp.audience must differ from the web audience, or a browser token would be accepted by the MCP endpoint";
	private static final String ISSUER_NOT_ABSOLUTE =
		"Authorization server issuer must be an absolute http(s) URI";
	private static final String ISSUER_NOT_A_URI = "Authorization server issuer is not a valid URI";

	@Test
	void audienceDefaultsToTheResourceUri() {
		McpSettings testSubject = new McpSettings(RESOURCE_URL, "", ISSUER, WEB_AUDIENCE);

		assertThat(testSubject.resourceUrl()).isEqualTo(RESOURCE_URL);
		assertThat(testSubject.audience()).isEqualTo(RESOURCE_URL);
		assertThat(testSubject.issuer()).isEqualTo(ISSUER);
		assertThat(testSubject.metadataUrl()).isEqualTo(
			"https://api.test.com/.well-known/oauth-protected-resource/mcp"
		);
	}

	@Test
	void explicitAudienceIsKept() {
		McpSettings testSubject = new McpSettings(
			RESOURCE_URL,
			"https://mcp.test.com",
			ISSUER,
			WEB_AUDIENCE
		);

		assertThat(testSubject.audience()).isEqualTo("https://mcp.test.com");
	}

	@ParameterizedTest(name = "web audiences \"{0}\"")
	@ValueSource(strings = { "", "  " })
	void keepsTheExplicitAudienceWhenNoWebAudienceIsConfigured(String webAudiences) {
		McpSettings testSubject = new McpSettings(RESOURCE_URL, MCP_AUDIENCE, ISSUER, webAudiences);

		assertThat(testSubject.audience()).isEqualTo(MCP_AUDIENCE);
	}

	@Test
	void resourceIsCanonicalizedButTheAudienceIsKeptExactly() {
		McpSettings testSubject = new McpSettings(
			"https://api.test.com/mcp/",
			"https://api.test.com/mcp/",
			ISSUER,
			WEB_AUDIENCE
		);

		assertThat(testSubject.resourceUrl()).isEqualTo(RESOURCE_URL);
		assertThat(testSubject.audience()).isEqualTo("https://api.test.com/mcp/");
	}

	@Test
	void rejectsAnExplicitAudienceEqualToTheWebAudience() {
		assertThatThrownBy(() -> new McpSettings(RESOURCE_URL, WEB_AUDIENCE, ISSUER, WEB_AUDIENCE))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage(AUDIENCE_COLLISION);
	}

	@Test
	void rejectsAnExplicitAudienceEqualToAnyOfSeveralWebAudiences() {
		assertThatThrownBy(() ->
			new McpSettings(RESOURCE_URL, WEB_AUDIENCE, ISSUER, OTHER_WEB_AUDIENCE + ", " + WEB_AUDIENCE)
		)
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage(AUDIENCE_COLLISION);
	}

	@Test
	void defaultsTheAudienceToTheResourceUriWhenNoWebAudienceIsConfigured() {
		McpSettings testSubject = new McpSettings(RESOURCE_URL, "", ISSUER, "");

		assertThat(testSubject.audience()).isEqualTo(RESOURCE_URL);
	}

	@Test
	void defaultsTheAudienceToTheResourceUriEvenWhenItMatchesTheWebAudience() {
		McpSettings testSubject = new McpSettings(RESOURCE_URL, "", ISSUER, RESOURCE_URL);

		assertThat(testSubject.audience()).isEqualTo(RESOURCE_URL);
	}

	@Test
	void rejectsAnInvalidResource() {
		assertThatThrownBy(() -> new McpSettings("not-a-uri", "", ISSUER, WEB_AUDIENCE)).isInstanceOf(
			IllegalArgumentException.class
		);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("issuersThatAreNotAbsoluteWithAHost")
	void rejectsAnIssuerThatIsNotAnAbsoluteUriWithAHost(String scenario, String issuer) {
		assertThatThrownBy(() -> new McpSettings(RESOURCE_URL, "", issuer, WEB_AUDIENCE))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage(ISSUER_NOT_ABSOLUTE);
	}

	private static Stream<Arguments> issuersThatAreNotAbsoluteWithAHost() {
		return Stream.of(
			Arguments.of("a relative reference", "not-a-uri"),
			Arguments.of("an absolute uri without a host", "urn:auth.test.com"),
			Arguments.of("an issuer with a query", "https://auth.test.com/?tenant=1"),
			Arguments.of("an issuer with a fragment", "https://auth.test.com/#tenant")
		);
	}

	@Test
	void rejectsAnIssuerThatIsNotAValidUri() {
		assertThatThrownBy(() ->
			new McpSettings(RESOURCE_URL, "", "https://auth.test.com/not a uri", WEB_AUDIENCE)
		)
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage(ISSUER_NOT_A_URI)
			.hasCauseInstanceOf(URISyntaxException.class);
	}

	@Test
	void rejectsABlankIssuer() {
		assertThatThrownBy(() -> new McpSettings(RESOURCE_URL, "", " ", WEB_AUDIENCE)).isInstanceOf(
			IllegalArgumentException.class
		);
	}
}
