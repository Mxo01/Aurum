package com.backend.aurum.domain.user.enums;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class LocaleTest {

	private static final String UNKNOWN_TAG = "de-DE";

	private static final String EXACT_ENGLISH_TAG = "en-US";

	private static final String LOWERCASE_ENGLISH_TAG = "en-us";

	private static final String MIXED_CASE_FRENCH_TAG = "FR-fr";

	@ParameterizedTest(name = "{0}")
	@MethodSource("knownTags")
	void fromTag_returnsTheLocale_whenTheTagMatchesIgnoringCase(
		String caseName,
		String tag,
		Locale expectedLocale
	) {
		assertThat(Locale.fromTag(tag)).isEqualTo(expectedLocale);
	}

	static Stream<Arguments> knownTags() {
		return Stream.of(
			Arguments.of("an exact language tag", EXACT_ENGLISH_TAG, Locale.EN_US),
			Arguments.of("a lowercase language tag", LOWERCASE_ENGLISH_TAG, Locale.EN_US),
			Arguments.of("a mixed-case language tag", MIXED_CASE_FRENCH_TAG, Locale.FR)
		);
	}

	@Test
	void fromTag_throws_whenTheTagIsUnknown() {
		assertThatThrownBy(() -> Locale.fromTag(UNKNOWN_TAG))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Unknown locale: " + UNKNOWN_TAG);
	}

	@Test
	void getTag_returnsTheLanguageTag() {
		assertThat(Locale.EN_US.getTag()).isEqualTo(EXACT_ENGLISH_TAG);
	}
}
