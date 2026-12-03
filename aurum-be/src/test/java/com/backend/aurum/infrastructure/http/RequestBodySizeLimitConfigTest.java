package com.backend.aurum.infrastructure.http;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestBodySizeLimitConfigTest {

	private static final ObjectMapper JSON = new ObjectMapper();

	private static final int CONFIGURED_CEILING_BYTES = 16;

	private static final String CONFIGURED_CEILING = CONFIGURED_CEILING_BYTES + "B";

	private static final String ANY_PATH = "/snapshots/bulk";

	private static final String POST_METHOD = "POST";

	private final RequestBodySizeLimitConfig testSubject = new RequestBodySizeLimitConfig();

	@Test
	void installsTheFilterAheadOfEveryOtherOneOnEveryPath() {
		// WHEN
		FilterRegistrationBean<RequestBodySizeLimitFilter> expectedRegistration =
			testSubject.requestBodySizeLimitFilter("", JSON);

		// THEN
		assertThat(expectedRegistration.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE);
		assertThat(expectedRegistration.getUrlPatterns()).containsExactly("/*");
		assertThat(expectedRegistration.getFilter()).isNotNull();
	}

	@Test
	void appliesTheDocumentedCeilingWhenThePropertyIsEmpty() throws Exception {
		// GIVEN
		FilterRegistrationBean<RequestBodySizeLimitFilter> mockRegistration =
			testSubject.requestBodySizeLimitFilter("", JSON);
		int oversizedLength =
			(int) RequestBodySizeLimitFilter.DEFAULT_MAX_REQUEST_BODY_SIZE.toBytes() + 1;
		MockHttpServletResponse mockResponse = response();

		// WHEN
		mockRegistration.getFilter().doFilter(request(oversizedLength), mockResponse, chain());

		// THEN
		assertThat(mockResponse.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE.value());
	}

	@Test
	void appliesTheConfiguredCeilingWhenThePropertyIsSet() throws Exception {
		// GIVEN
		FilterRegistrationBean<RequestBodySizeLimitFilter> mockRegistration =
			testSubject.requestBodySizeLimitFilter(CONFIGURED_CEILING, JSON);
		MockHttpServletResponse mockOverCeilingResponse = response();
		AtomicBoolean overCeilingReached = new AtomicBoolean();
		MockHttpServletResponse mockAtCeilingResponse = response();
		AtomicBoolean atCeilingReached = new AtomicBoolean();

		// WHEN
		mockRegistration
			.getFilter()
			.doFilter(
				request(CONFIGURED_CEILING_BYTES + 1),
				mockOverCeilingResponse,
				reachableChain(overCeilingReached)
			);
		mockRegistration
			.getFilter()
			.doFilter(
				request(CONFIGURED_CEILING_BYTES),
				mockAtCeilingResponse,
				reachableChain(atCeilingReached)
			);

		// THEN
		assertThat(overCeilingReached).isFalse();
		assertThat(mockOverCeilingResponse.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE.value());
		assertThat(atCeilingReached).isTrue();
	}

	private static MockHttpServletRequest request(int bodyLength) {
		MockHttpServletRequest request = new MockHttpServletRequest(POST_METHOD, ANY_PATH);
		request.setContent(new byte[bodyLength]);
		return request;
	}

	private static MockHttpServletResponse response() {
		return new MockHttpServletResponse();
	}

	private static FilterChain chain() {
		return (request, response) -> {};
	}

	private static FilterChain reachableChain(AtomicBoolean chainReached) {
		return (request, response) -> chainReached.set(true);
	}
}
