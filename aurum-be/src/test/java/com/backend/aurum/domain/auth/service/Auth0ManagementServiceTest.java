package com.backend.aurum.domain.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.auth0.client.mgmt.ManagementApi;
import com.auth0.net.client.Auth0HttpClient;
import com.auth0.net.client.Auth0HttpRequest;
import com.auth0.net.client.Auth0HttpResponse;
import java.time.Instant;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class Auth0ManagementServiceTest {

	private static final String DOMAIN = "test.auth0.com";

	private static final String CLIENT_ID = "testClientId";

	private static final String CLIENT_SECRET = "testClientSecret";

	private static final String CACHED_TOKEN = "cached_token_value";

	private static final String FIRST_FETCHED_TOKEN = "first_fetched_token_value";

	private static final String SECOND_FETCHED_TOKEN = "second_fetched_token_value";

	private static final long TOKEN_LIFETIME_SECONDS = 86_400L;

	private static final int SUCCESS_STATUS = 200;

	private static final long CACHED_TOKEN_SECONDS_LEFT = 300L;

	private static final long EXPIRED_SECONDS_AGO = 60L;

	private static final String TOKEN_BODY_TEMPLATE =
		"{\"access_token\":\"%s\",\"token_type\":\"Bearer\",\"expires_in\":%d}";

	@Mock
	private Auth0HttpClient httpClient;

	private Auth0ManagementService testSubject;

	@BeforeEach
	void setUp() {
		testSubject = new Auth0ManagementService();
		givenCredentials();
	}

	@Test
	void getAccessToken_returnsCachedToken_whenTokenIsStillValid() throws Exception {
		// GIVEN
		ReflectionTestUtils.setField(testSubject, "cachedToken", CACHED_TOKEN);
		ReflectionTestUtils.setField(
			testSubject,
			"expiresAt",
			Instant.now().plusSeconds(CACHED_TOKEN_SECONDS_LEFT)
		);

		// WHEN
		String expectedToken = testSubject.getAccessToken();

		// THEN
		assertThat(expectedToken).isEqualTo(CACHED_TOKEN);
	}

	@Test
	void getManagementAPI_buildsAClient_whenTheCachedTokenIsStillValid() throws Exception {
		// GIVEN
		ReflectionTestUtils.setField(testSubject, "cachedToken", CACHED_TOKEN);
		ReflectionTestUtils.setField(
			testSubject,
			"expiresAt",
			Instant.now().plusSeconds(CACHED_TOKEN_SECONDS_LEFT)
		);

		// WHEN
		ManagementApi expectedClient = testSubject.getManagementAPI();

		// THEN
		assertThat(expectedClient).isNotNull();
	}

	@Test
	void getAccessToken_requestsANewToken_whenNoTokenIsCached() throws Exception {
		// GIVEN
		testSubject = new Auth0ManagementService(httpClient);
		givenCredentials();
		givenTokenResponses(FIRST_FETCHED_TOKEN);

		// WHEN
		String expectedToken = testSubject.getAccessToken();

		// THEN
		assertThat(expectedToken).isEqualTo(FIRST_FETCHED_TOKEN);
	}

	@Test
	void getAccessToken_requestsANewToken_whenTheCachedTokenHasNoExpiry() throws Exception {
		// GIVEN
		testSubject = new Auth0ManagementService(httpClient);
		givenCredentials();
		ReflectionTestUtils.setField(testSubject, "cachedToken", CACHED_TOKEN);
		givenTokenResponses(FIRST_FETCHED_TOKEN);

		// WHEN
		String expectedToken = testSubject.getAccessToken();

		// THEN
		assertThat(expectedToken).isEqualTo(FIRST_FETCHED_TOKEN);
	}

	@Test
	void getAccessToken_requestsANewToken_whenTheCachedTokenIsExpired() throws Exception {
		// GIVEN
		testSubject = new Auth0ManagementService(httpClient);
		givenCredentials();
		ReflectionTestUtils.setField(testSubject, "cachedToken", CACHED_TOKEN);
		ReflectionTestUtils.setField(
			testSubject,
			"expiresAt",
			Instant.now().minusSeconds(EXPIRED_SECONDS_AGO)
		);
		givenTokenResponses(FIRST_FETCHED_TOKEN);

		// WHEN
		String expectedToken = testSubject.getAccessToken();

		// THEN
		assertThat(expectedToken).isEqualTo(FIRST_FETCHED_TOKEN);
	}

	@Test
	void getAccessToken_keepsTheCachedToken_whenASecondResponseIsAvailable() throws Exception {
		// GIVEN
		testSubject = new Auth0ManagementService(httpClient);
		givenCredentials();
		givenTokenResponses(FIRST_FETCHED_TOKEN, SECOND_FETCHED_TOKEN);

		// WHEN
		String expectedFirstToken = testSubject.getAccessToken();
		String expectedSecondToken = testSubject.getAccessToken();

		// THEN
		assertThat(expectedFirstToken).isEqualTo(FIRST_FETCHED_TOKEN);
		assertThat(expectedSecondToken).isEqualTo(FIRST_FETCHED_TOKEN);
	}

	private void givenCredentials() {
		ReflectionTestUtils.setField(testSubject, "domain", DOMAIN);
		ReflectionTestUtils.setField(testSubject, "clientId", CLIENT_ID);
		ReflectionTestUtils.setField(testSubject, "clientSecret", CLIENT_SECRET);
	}

	private void givenTokenResponses(String... accessTokens) throws Exception {
		Auth0HttpResponse[] responses = new Auth0HttpResponse[accessTokens.length];
		for (int i = 0; i < accessTokens.length; i++) {
			responses[i] = tokenResponse(accessTokens[i]);
		}
		when(httpClient.sendRequest(any(Auth0HttpRequest.class))).thenReturn(
			responses[0],
			Arrays.copyOfRange(responses, 1, responses.length)
		);
	}

	private static Auth0HttpResponse tokenResponse(String accessToken) {
		return Auth0HttpResponse.newBuilder()
			.withStatusCode(SUCCESS_STATUS)
			.withBody(TOKEN_BODY_TEMPLATE.formatted(accessToken, TOKEN_LIFETIME_SECONDS))
			.build();
	}
}
