package com.backend.aurum.domain.asset.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ReferenceDatePolicyTest {

	private static final LocalDate FIXED_TODAY = LocalDate.of(2026, 4, 20);

	private static final Clock FIXED_CLOCK = Clock.fixed(
		FIXED_TODAY.atStartOfDay(ZoneOffset.UTC).toInstant(),
		ZoneOffset.UTC
	);

	private static final LocalDate EARLIEST_SUPPORTED_DATE = LocalDate.of(1900, 1, 1);

	private static final LocalDate LATEST_SUPPORTED_DATE = LocalDate.of(2100, 12, 31);

	private static final LocalDate DAY_BEFORE_EARLIEST_SUPPORTED_DATE =
		EARLIEST_SUPPORTED_DATE.minusDays(1);

	private static final LocalDate DAY_AFTER_LATEST_SUPPORTED_DATE = LATEST_SUPPORTED_DATE.plusDays(
		1
	);

	@Test
	void earliestSupportedDate_isTheFirstDayOf1900() {
		assertThat(ReferenceDatePolicy.EARLIEST_SUPPORTED_DATE).isEqualTo(EARLIEST_SUPPORTED_DATE);
	}

	@Test
	void latestSupportedDate_isTheLastDayOf2100() {
		assertThat(ReferenceDatePolicy.LATEST_SUPPORTED_DATE).isEqualTo(LATEST_SUPPORTED_DATE);
	}

	@ParameterizedTest(name = "{0} is outside the supported window: {1}")
	@MethodSource("supportedWindowCases")
	void isOutsideSupportedWindow_answersWhetherTheDateSitsOutsideTheWindow(
		LocalDate date,
		boolean expectedOutside
	) {
		assertThat(ReferenceDatePolicy.isOutsideSupportedWindow(date)).isEqualTo(expectedOutside);
	}

	static Stream<Arguments> supportedWindowCases() {
		return Stream.of(
			Arguments.of(DAY_BEFORE_EARLIEST_SUPPORTED_DATE, true),
			Arguments.of(EARLIEST_SUPPORTED_DATE, false),
			Arguments.of(FIXED_TODAY, false),
			Arguments.of(LATEST_SUPPORTED_DATE, false),
			Arguments.of(DAY_AFTER_LATEST_SUPPORTED_DATE, true)
		);
	}

	@ParameterizedTest(name = "{0} is too far in the future: {1}")
	@MethodSource("futureCases")
	void isTooFarInTheFuture_answersWhetherTheDateIsBeyondTheTimezoneSkew(
		LocalDate date,
		boolean expectedTooFar
	) {
		assertThat(ReferenceDatePolicy.isTooFarInTheFuture(date, FIXED_CLOCK)).isEqualTo(
			expectedTooFar
		);
	}

	static Stream<Arguments> futureCases() {
		return Stream.of(
			Arguments.of(FIXED_TODAY.minusDays(1), false),
			Arguments.of(FIXED_TODAY, false),
			Arguments.of(FIXED_TODAY.plusDays(1), false),
			Arguments.of(FIXED_TODAY.plusDays(2), true)
		);
	}
}
