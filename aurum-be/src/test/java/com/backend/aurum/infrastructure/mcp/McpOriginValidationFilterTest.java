package com.backend.aurum.infrastructure.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class McpOriginValidationFilterTest {

	private static final String MCP_PATH = "/mcp";
	private static final String EVIL_ORIGIN = "https://evil.test";
	private static final String CONFIGURED_ORIGIN = "https://app.test";

	@Test
	void allowsRequestsWithoutAnOrigin() throws Exception {
		McpOriginValidationFilter testSubject = new McpOriginValidationFilter("");
		MockHttpServletRequest request = new MockHttpServletRequest("POST", MCP_PATH);
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		testSubject.doFilter(request, response, chain);

		assertThat(chain.getRequest()).isNotNull();
		assertThat(response.getStatus()).isEqualTo(200);
	}

	@Test
	void rejectsABrowserOriginWhenTheAllowlistIsEmpty() throws Exception {
		McpOriginValidationFilter testSubject = new McpOriginValidationFilter("");
		MockHttpServletRequest request = requestWithOrigin(MCP_PATH, EVIL_ORIGIN);
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		testSubject.doFilter(request, response, chain);

		assertThat(chain.getRequest()).isNull();
		assertThat(response.getStatus()).isEqualTo(403);
		assertThat(response.getContentAsString()).contains("invalid_origin");
	}

	@Test
	void allowsAConfiguredOrigin() throws Exception {
		McpOriginValidationFilter testSubject = new McpOriginValidationFilter(
			"https://claude.ai, " + CONFIGURED_ORIGIN + "/"
		);
		MockHttpServletRequest request = requestWithOrigin(MCP_PATH, CONFIGURED_ORIGIN);
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		testSubject.doFilter(request, response, chain);

		assertThat(chain.getRequest()).isNotNull();
	}

	@Test
	void blocksEveryBrowserOriginWhenNoAllowlistIsConfigured() throws Exception {
		McpOriginValidationFilter testSubject = new McpOriginValidationFilter(null);
		MockHttpServletRequest request = requestWithOrigin(MCP_PATH, EVIL_ORIGIN);
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		testSubject.doFilter(request, response, chain);

		assertThat(chain.getRequest()).isNull();
		assertThat(response.getStatus()).isEqualTo(403);
	}

	@Test
	void ignoresEmptyEntriesInTheAllowlist() throws Exception {
		McpOriginValidationFilter testSubject = new McpOriginValidationFilter(" ," + CONFIGURED_ORIGIN);
		MockHttpServletRequest request = requestWithOrigin(MCP_PATH, CONFIGURED_ORIGIN);
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		testSubject.doFilter(request, response, chain);

		assertThat(chain.getRequest()).isNotNull();
	}

	@Test
	void doesNotTurnAnEmptyAllowlistEntryIntoAWildcard() throws Exception {
		McpOriginValidationFilter testSubject = new McpOriginValidationFilter(" ," + CONFIGURED_ORIGIN);
		MockHttpServletRequest request = requestWithOrigin(MCP_PATH, EVIL_ORIGIN);
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		testSubject.doFilter(request, response, chain);

		assertThat(chain.getRequest()).isNull();
		assertThat(response.getStatus()).isEqualTo(403);
	}

	@Test
	void leavesRequestsAloneWhenTheirPathCannotBeRead() throws Exception {
		McpOriginValidationFilter testSubject = new McpOriginValidationFilter("");
		MockHttpServletRequest request = requestWithOrigin(MCP_PATH, EVIL_ORIGIN);
		request.setRequestURI(null);
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		testSubject.doFilter(request, response, chain);

		assertThat(chain.getRequest()).isNotNull();
		assertThat(response.getStatus()).isEqualTo(200);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("mcpPathVariants")
	void rejectsABrowserOriginOnEveryVariantOfTheMcpPath(String scenario, String path)
		throws Exception {
		// GIVEN
		McpOriginValidationFilter testSubject = new McpOriginValidationFilter("");
		MockHttpServletRequest request = requestWithOrigin(path, EVIL_ORIGIN);
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		// WHEN
		testSubject.doFilter(request, response, chain);

		// THEN
		assertThat(chain.getRequest()).isNull();
		assertThat(response.getStatus()).isEqualTo(403);
	}

	private static Stream<Arguments> mcpPathVariants() {
		return Stream.of(
			Arguments.of("an encoded m", "/%6dcp"),
			Arguments.of("an encoded uppercase M", "/%6Dcp"),
			Arguments.of("an encoded leading slash", "/%2Fmcp"),
			Arguments.of("a duplicate leading slash", "//mcp"),
			Arguments.of("a duplicate trailing slash", "/mcp//"),
			Arguments.of("a dot segment before the path", "/./mcp"),
			Arguments.of("a dot segment that resolves to the path", "/assets/../mcp"),
			Arguments.of("a dot segment after the path", "/mcp/."),
			Arguments.of("a trailing slash", "/mcp/"),
			Arguments.of("a path parameter", "/mcp;jsessionid=abc"),
			Arguments.of("an encoded path parameter", "/mcp%3Bjsessionid=abc"),
			Arguments.of("an encoded dot segment in the middle", "/assets/%2e%2e/mcp"),
			Arguments.of("an encoded dot segment after the path", "/mcp/%2e"),
			Arguments.of("a dot segment that climbs above the root", "/../mcp")
		);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("otherPathVariants")
	void leavesPathsThatAreNotTheMcpPathAlone(String scenario, String path) throws Exception {
		// GIVEN
		McpOriginValidationFilter testSubject = new McpOriginValidationFilter("");
		MockHttpServletRequest request = requestWithOrigin(path, EVIL_ORIGIN);
		MockHttpServletResponse response = new MockHttpServletResponse();
		MockFilterChain chain = new MockFilterChain();

		// WHEN
		testSubject.doFilter(request, response, chain);

		// THEN
		assertThat(chain.getRequest()).isNotNull();
		assertThat(response.getStatus()).isEqualTo(200);
	}

	private static Stream<Arguments> otherPathVariants() {
		return Stream.of(
			Arguments.of("the web assets path", "/assets"),
			Arguments.of("a prefix of the mcp path", "/mc"),
			Arguments.of("a longer mcp path", "/mcp/assets"),
			Arguments.of("a malformed escape", "/mcp%zz"),
			Arguments.of("a malformed escape in the first segment", "/%zz/mcp"),
			Arguments.of("an escape with an invalid low nibble", "/mcp%1z"),
			Arguments.of("a truncated escape", "/mcp%"),
			Arguments.of("a decoded dot resolving away from the path", "/mcp/%2e%2e/assets"),
			Arguments.of("a dot resolving away from the path", "/mcp/../assets")
		);
	}

	private static MockHttpServletRequest requestWithOrigin(String path, String origin) {
		MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
		request.addHeader("Origin", origin);
		return request;
	}
}
