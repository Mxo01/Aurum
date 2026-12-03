package com.backend.aurum.infrastructure.http;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.backend.aurum.infrastructure.exception.ApiErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestBodySizeLimitFilterTest {

	private static final ObjectMapper JSON = new ObjectMapper();

	private static final long MAX_BODY_BYTES =
		RequestBodySizeLimitFilter.DEFAULT_MAX_REQUEST_BODY_SIZE.toBytes();

	private static final int OVERSIZED_BODY_BYTES = (int) MAX_BODY_BYTES + 1;

	private static final int MAX_BATCH_ITEMS = 500;

	private static final String BULK_DELETE_PATH = "/snapshots/bulk";

	private static final String MCP_PATH = "/mcp";

	private static final String MULTIPART_CONTENT_TYPE =
		MediaType.MULTIPART_FORM_DATA_VALUE + "; boundary=aurum";

	private static final String EXPLICIT_CHARSET = "ISO-8859-1";

	private static final String UNICODE_BODY = "amount=12\u20AC";

	private static final byte FILLER_BYTE = 'a';

	private static final RequestBodySizeLimitFilter testSubject = new RequestBodySizeLimitFilter(
		MAX_BODY_BYTES,
		JSON
	);

	@Test
	void rejectsADeclaredBodyOverTheCeilingBeforeTheChain() throws Exception {
		// GIVEN
		MockHttpServletRequest mockRequest = request(
			"POST",
			BULK_DELETE_PATH,
			filledBody(OVERSIZED_BODY_BYTES)
		);
		MockHttpServletResponse mockResponse = new MockHttpServletResponse();
		AtomicBoolean chainReached = new AtomicBoolean();

		// WHEN
		testSubject.doFilter(mockRequest, mockResponse, reachableChain(chainReached));

		// THEN
		assertThat(chainReached).isFalse();
		assertThat(mockResponse.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE.value());
		assertThat(mockResponse.getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);
		assertThat(parse(mockResponse)).isEqualTo(
			ApiErrorResponse.of(
				HttpStatus.PAYLOAD_TOO_LARGE.value(),
				HttpStatus.PAYLOAD_TOO_LARGE.getReasonPhrase(),
				RequestBodySizeLimitFilter.TOO_LARGE_MESSAGE
			)
		);
	}

	@Test
	void passesADeclaredBodyAtTheCeilingToTheChainUnchanged() throws Exception {
		// GIVEN
		MockHttpServletRequest mockRequest = request(
			"DELETE",
			BULK_DELETE_PATH,
			filledBody((int) MAX_BODY_BYTES)
		);
		MockHttpServletResponse mockResponse = new MockHttpServletResponse();
		AtomicReference<HttpServletRequest> receivedRequest = new AtomicReference<>();

		// WHEN
		testSubject.doFilter(mockRequest, mockResponse, capturingChain(receivedRequest));

		// THEN
		assertThat(receivedRequest.get()).isSameAs(mockRequest);
		assertThat(mockResponse.getStatus()).isEqualTo(HttpStatus.OK.value());
	}

	@Test
	void rejectsAChunkedBodyOverTheCeilingBeforeTheChain() throws Exception {
		// GIVEN
		HttpServletRequest mockRequest = chunked(
			request("POST", MCP_PATH, filledBody(OVERSIZED_BODY_BYTES))
		);
		MockHttpServletResponse mockResponse = new MockHttpServletResponse();
		AtomicBoolean chainReached = new AtomicBoolean();

		// WHEN
		testSubject.doFilter(mockRequest, mockResponse, reachableChain(chainReached));

		// THEN
		assertThat(chainReached).isFalse();
		assertThat(mockResponse.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE.value());
		assertThat(parse(mockResponse)).isEqualTo(
			ApiErrorResponse.of(
				HttpStatus.PAYLOAD_TOO_LARGE.value(),
				HttpStatus.PAYLOAD_TOO_LARGE.getReasonPhrase(),
				RequestBodySizeLimitFilter.TOO_LARGE_MESSAGE
			)
		);
	}

	@Test
	void passesAChunkedBodyAtTheCeilingWithItsLengthAndContent() throws Exception {
		// GIVEN
		byte[] mockBody = filledBody((int) MAX_BODY_BYTES);
		HttpServletRequest mockRequest = chunked(request("POST", BULK_DELETE_PATH, mockBody));
		MockHttpServletResponse mockResponse = new MockHttpServletResponse();
		AtomicReference<HttpServletRequest> receivedRequest = new AtomicReference<>();

		// WHEN
		testSubject.doFilter(mockRequest, mockResponse, capturingChain(receivedRequest));

		// THEN
		HttpServletRequest expectedRequest = receivedRequest.get();
		ServletInputStream expectedStream = expectedRequest.getInputStream();
		assertThat(expectedRequest.getContentLength()).isEqualTo(mockBody.length);
		assertThat(expectedRequest.getContentLengthLong()).isEqualTo(mockBody.length);
		assertThat(expectedStream.readAllBytes()).isEqualTo(mockBody);
		assertThat(expectedStream.read()).isEqualTo(-1);
		assertThat(expectedStream.isFinished()).isTrue();
		assertThat(expectedStream.isReady()).isTrue();
		assertThatThrownBy(() -> expectedStream.setReadListener(null)).isInstanceOf(
			UnsupportedOperationException.class
		);
		assertThat(mockResponse.getStatus()).isEqualTo(HttpStatus.OK.value());
	}

	@Test
	void readsAChunkedBodyWithItsDeclaredEncoding() throws Exception {
		// GIVEN
		HttpServletRequest mockRequest = chunked(
			request("POST", BULK_DELETE_PATH, "amount=12".getBytes(UTF_8))
		);
		mockRequest.setCharacterEncoding(EXPLICIT_CHARSET);
		MockHttpServletResponse mockResponse = new MockHttpServletResponse();
		AtomicReference<HttpServletRequest> receivedRequest = new AtomicReference<>();

		// WHEN
		testSubject.doFilter(mockRequest, mockResponse, capturingChain(receivedRequest));

		// THEN
		assertThat(receivedRequest.get().getReader().readLine()).isEqualTo("amount=12");
	}

	@Test
	void rejectsANonMultipartBodyThatDeclaresAContentType() throws Exception {
		// GIVEN
		MockHttpServletRequest mockRequest = request(
			"POST",
			MCP_PATH,
			filledBody(OVERSIZED_BODY_BYTES)
		);
		mockRequest.setContentType(MediaType.APPLICATION_JSON_VALUE);
		MockHttpServletResponse mockResponse = new MockHttpServletResponse();
		AtomicBoolean chainReached = new AtomicBoolean();

		// WHEN
		testSubject.doFilter(mockRequest, mockResponse, reachableChain(chainReached));

		// THEN
		assertThat(chainReached).isFalse();
		assertThat(mockResponse.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE.value());
	}

	@Test
	void readsAChunkedBodyAsUtf8WhenNoEncodingIsDeclared() throws Exception {
		// GIVEN
		HttpServletRequest mockRequest = chunked(
			request("POST", BULK_DELETE_PATH, UNICODE_BODY.getBytes(UTF_8))
		);
		MockHttpServletResponse mockResponse = new MockHttpServletResponse();
		AtomicReference<HttpServletRequest> receivedRequest = new AtomicReference<>();

		// WHEN
		testSubject.doFilter(mockRequest, mockResponse, capturingChain(receivedRequest));

		// THEN
		assertThat(receivedRequest.get().getCharacterEncoding()).isNull();
		assertThat(receivedRequest.get().getReader().readLine()).isEqualTo(UNICODE_BODY);
	}

	@Test
	void reportsAChunkedBodyAsUnfinishedUntilItIsDrained() throws Exception {
		// GIVEN
		byte[] mockBody = filledBody((int) MAX_BODY_BYTES);
		HttpServletRequest mockRequest = chunked(request("POST", BULK_DELETE_PATH, mockBody));
		MockHttpServletResponse mockResponse = new MockHttpServletResponse();
		AtomicReference<HttpServletRequest> receivedRequest = new AtomicReference<>();

		// WHEN
		testSubject.doFilter(mockRequest, mockResponse, capturingChain(receivedRequest));

		// THEN
		ServletInputStream expectedStream = receivedRequest.get().getInputStream();
		assertThat(expectedStream.isFinished()).isFalse();
		expectedStream.readAllBytes();
		assertThat(expectedStream.isFinished()).isTrue();
	}

	@Test
	void rejectsAnOversizedBodyOnTheMcpPath() throws Exception {
		// GIVEN
		MockHttpServletRequest mockRequest = request(
			"POST",
			MCP_PATH,
			filledBody(OVERSIZED_BODY_BYTES)
		);
		MockHttpServletResponse mockResponse = new MockHttpServletResponse();
		AtomicBoolean chainReached = new AtomicBoolean();

		// WHEN
		testSubject.doFilter(mockRequest, mockResponse, reachableChain(chainReached));

		// THEN
		assertThat(chainReached).isFalse();
		assertThat(mockResponse.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE.value());
	}

	@Test
	void admitsAMaximumSizeMcpBatch() throws Exception {
		// GIVEN
		byte[] mockBatch = maximumBatch().getBytes(UTF_8);
		MockHttpServletRequest mockRequest = request("POST", MCP_PATH, mockBatch);
		MockHttpServletResponse mockResponse = new MockHttpServletResponse();
		AtomicBoolean chainReached = new AtomicBoolean();

		// WHEN
		testSubject.doFilter(mockRequest, mockResponse, reachableChain(chainReached));

		// THEN
		assertThat(mockBatch.length).isLessThan((int) MAX_BODY_BYTES);
		assertThat(chainReached).isTrue();
		assertThat(mockResponse.getStatus()).isEqualTo(HttpStatus.OK.value());
	}

	@Test
	void skipsMultipartSoThePictureUploadKeepsItsOwnCeiling() throws Exception {
		// GIVEN
		MockHttpServletRequest mockRequest = request(
			"POST",
			"/users/picture",
			filledBody(OVERSIZED_BODY_BYTES)
		);
		mockRequest.setContentType(MULTIPART_CONTENT_TYPE);
		MockHttpServletResponse mockResponse = new MockHttpServletResponse();
		AtomicBoolean chainReached = new AtomicBoolean();

		// WHEN
		testSubject.doFilter(mockRequest, mockResponse, reachableChain(chainReached));

		// THEN
		assertThat(chainReached).isTrue();
	}

	@Test
	void skipsAMethodThatCarriesNoBody() throws Exception {
		// GIVEN
		MockHttpServletRequest mockRequest = request(
			"get",
			BULK_DELETE_PATH,
			filledBody(OVERSIZED_BODY_BYTES)
		);
		MockHttpServletResponse mockResponse = new MockHttpServletResponse();
		AtomicBoolean chainReached = new AtomicBoolean();

		// WHEN
		testSubject.doFilter(mockRequest, mockResponse, reachableChain(chainReached));

		// THEN
		assertThat(chainReached).isTrue();
	}

	@Test
	void rejectsACeilingThatIsNotPositive() {
		// GIVEN / WHEN / THEN
		assertThatThrownBy(() -> new RequestBodySizeLimitFilter(0, JSON)).isInstanceOf(
			IllegalArgumentException.class
		);
	}

	private static MockHttpServletRequest request(String method, String path, byte[] body) {
		MockHttpServletRequest request = new MockHttpServletRequest(method, path);
		request.setContent(body);
		return request;
	}

	private static byte[] filledBody(int length) {
		byte[] body = new byte[length];
		Arrays.fill(body, FILLER_BYTE);
		return body;
	}

	private static HttpServletRequest chunked(HttpServletRequest request) {
		return new HttpServletRequestWrapper(request) {
			@Override
			public int getContentLength() {
				return -1;
			}

			@Override
			public long getContentLengthLong() {
				return -1;
			}
		};
	}

	private static FilterChain reachableChain(AtomicBoolean chainReached) {
		return (request, response) -> chainReached.set(true);
	}

	private static FilterChain capturingChain(AtomicReference<HttpServletRequest> receivedRequest) {
		return (request, response) -> receivedRequest.set((HttpServletRequest) request);
	}

	private static ApiErrorResponse parse(MockHttpServletResponse response) throws Exception {
		return JSON.readValue(response.getContentAsByteArray(), ApiErrorResponse.class);
	}

	private static String maximumBatch() throws Exception {
		List<Map<String, Object>> items = IntStream.range(0, MAX_BATCH_ITEMS)
			.mapToObj(index ->
				Map.<String, Object>of(
					"assetId",
					"8f14e45f-ceea-467a-9c1e-7c0f5e2d9b0" + (index % 10),
					"name",
					"Batch asset " + index,
					"initialValue",
					index,
					"originalCurrency",
					"EUR",
					"categoryId",
					"3f2504e0-4f89-41d3-9a0c-0305e82c3301",
					"referenceDate",
					"2026-01-31",
					"exchangeRateToBase",
					"1.0"
				)
			)
			.toList();
		return JSON.writeValueAsString(
			Map.of(
				"jsonrpc",
				"2.0",
				"id",
				1,
				"method",
				"tools/call",
				"params",
				Map.of("name", "create_assets", "arguments", Map.of("items", items))
			)
		);
	}
}
