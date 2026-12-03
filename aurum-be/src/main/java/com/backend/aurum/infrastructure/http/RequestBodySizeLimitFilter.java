package com.backend.aurum.infrastructure.http;

import com.backend.aurum.infrastructure.exception.ApiErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.unit.DataSize;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Rejects a request body over one ceiling before the framework parses it.
 *
 * <p>Without it the only bound on {@code /mcp} is the batch cap, which runs after the whole
 * document has been read, so a client can spend the server's heap before any tool is asked
 * to check anything. A declared length is rejected on sight; a chunked body has no length
 * to trust, so it is buffered up to the ceiling and the chain only sees it once it fits.
 * Multipart is skipped because the picture upload carries its own, larger cap.
 */
public final class RequestBodySizeLimitFilter extends OncePerRequestFilter {

	/**
	 * Two mebibytes leave room for a maximum-size MCP batch with verbose JSON and stay under
	 * the 5 MB picture cap, which is the one request shape this filter does not police.
	 */
	public static final DataSize DEFAULT_MAX_REQUEST_BODY_SIZE = DataSize.ofMegabytes(2);

	public static final String MAX_REQUEST_BODY_SIZE_PROPERTY = "http.max-request-body-size";

	static final String TOO_LARGE_MESSAGE = "The request body is too large";

	private static final Set<String> METHODS_WITH_BODY = Set.of("POST", "PUT", "PATCH", "DELETE");
	private static final int READ_CHUNK_BYTES = 8192;

	private final long maxBodyBytes;
	private final ObjectMapper objectMapper;

	public RequestBodySizeLimitFilter(long maxBodyBytes, ObjectMapper objectMapper) {
		if (maxBodyBytes < 1) {
			throw new IllegalArgumentException("The request body ceiling must be positive");
		}
		this.maxBodyBytes = maxBodyBytes;
		this.objectMapper = objectMapper;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return (
			!METHODS_WITH_BODY.contains(request.getMethod().toUpperCase(Locale.ROOT)) ||
			isMultipart(request)
		);
	}

	private static boolean isMultipart(HttpServletRequest request) {
		String contentType = request.getContentType();
		return (
			contentType != null &&
			contentType.toLowerCase(Locale.ROOT).startsWith(MediaType.MULTIPART_FORM_DATA_VALUE)
		);
	}

	@Override
	protected void doFilterInternal(
		HttpServletRequest request,
		HttpServletResponse response,
		FilterChain filterChain
	) throws ServletException, IOException {
		long declaredLength = request.getContentLengthLong();
		if (declaredLength > maxBodyBytes) {
			reject(response);
			return;
		}
		if (declaredLength >= 0) {
			filterChain.doFilter(request, response);
			return;
		}

		byte[] body = readAtMost(request.getInputStream());
		if (body == null) {
			reject(response);
			return;
		}
		filterChain.doFilter(new BufferedBodyRequest(request, body), response);
	}

	/**
	 * Reads the stream, answering {@code null} as soon as the body proves larger than the
	 * ceiling instead of holding the overflow in memory.
	 */
	private byte[] readAtMost(InputStream input) throws IOException {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		byte[] chunk = new byte[READ_CHUNK_BYTES];
		long total = 0;
		int read;
		while ((read = input.read(chunk)) != -1) {
			total += read;
			if (total > maxBodyBytes) {
				return null;
			}
			buffer.write(chunk, 0, read);
		}
		return buffer.toByteArray();
	}

	private void reject(HttpServletResponse response) throws IOException {
		response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		ApiErrorResponse error = ApiErrorResponse.of(
			HttpStatus.PAYLOAD_TOO_LARGE.value(),
			HttpStatus.PAYLOAD_TOO_LARGE.getReasonPhrase(),
			TOO_LARGE_MESSAGE
		);
		objectMapper.writeValue(response.getOutputStream(), error);
	}

	/**
	 * Hands the chain a body whose length is now known, so the parser reads the bytes the
	 * filter already accepted instead of the unbounded client stream.
	 */
	private static final class BufferedBodyRequest extends HttpServletRequestWrapper {

		private final byte[] body;

		private BufferedBodyRequest(HttpServletRequest request, byte[] body) {
			super(request);
			this.body = body;
		}

		@Override
		public ServletInputStream getInputStream() {
			ByteArrayInputStream source = new ByteArrayInputStream(body);
			return new ServletInputStream() {
				@Override
				public int read() {
					return source.read();
				}

				@Override
				public int read(byte[] destination, int offset, int length) {
					return source.read(destination, offset, length);
				}

				@Override
				public boolean isFinished() {
					return source.available() == 0;
				}

				@Override
				public boolean isReady() {
					return true;
				}

				@Override
				public void setReadListener(ReadListener readListener) {
					throw new UnsupportedOperationException("Asynchronous reads are not supported");
				}
			};
		}

		@Override
		public BufferedReader getReader() throws IOException {
			return new BufferedReader(new InputStreamReader(getInputStream(), charset()));
		}

		@Override
		public int getContentLength() {
			return body.length;
		}

		@Override
		public long getContentLengthLong() {
			return body.length;
		}

		private Charset charset() {
			String encoding = getCharacterEncoding();
			return encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding);
		}
	}
}
