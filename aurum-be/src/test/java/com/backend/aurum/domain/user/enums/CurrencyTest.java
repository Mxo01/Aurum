package com.backend.aurum.domain.user.enums;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class CurrencyTest {

	private static final String UNKNOWN_CODE = "XYZ";

	private static final String EXACT_EURO_CODE = "EUR";

	private static final String LOWERCASE_EURO_CODE = "eur";

	private static final String MIXED_CASE_DOLLAR_CODE = "uSd";

	@ParameterizedTest(name = "{0}")
	@MethodSource("knownCodes")
	void fromValue_returnsTheCurrency_whenTheCodeMatchesIgnoringCase(
		String caseName,
		String code,
		Currency expectedCurrency
	) {
		assertThat(Currency.fromValue(code)).isEqualTo(expectedCurrency);
	}

	static Stream<Arguments> knownCodes() {
		return Stream.of(
			Arguments.of("an exact ISO code", EXACT_EURO_CODE, Currency.EUR),
			Arguments.of("a lowercase ISO code", LOWERCASE_EURO_CODE, Currency.EUR),
			Arguments.of("a mixed-case ISO code", MIXED_CASE_DOLLAR_CODE, Currency.USD)
		);
	}

	@Test
	void fromValue_throws_whenTheCodeIsUnknown() {
		assertThatThrownBy(() -> Currency.fromValue(UNKNOWN_CODE))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("Unknown currency: " + UNKNOWN_CODE);
	}

	@Test
	void getValue_returnsTheIsoCode() {
		assertThat(Currency.EUR.getValue()).isEqualTo(EXACT_EURO_CODE);
	}
}
