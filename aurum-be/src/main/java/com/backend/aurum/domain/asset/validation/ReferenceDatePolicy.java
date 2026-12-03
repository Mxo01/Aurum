package com.backend.aurum.domain.asset.validation;

import java.time.Clock;
import java.time.LocalDate;

/**
 * The reference date is a calendar date chosen by a user whose timezone the server does not know,
 * so the comparison against the server's UTC clock tolerates the skew between the two instead of
 * rejecting a legitimate "today".
 *
 * <p>The stored window is wide enough for any plausible financial history or plan and narrow enough
 * that the per-day exchange-rate cache keys and the projections that expand a date range stay
 * bounded: [1900-01-01, 2100-12-31].
 */
public final class ReferenceDatePolicy {

	public static final LocalDate EARLIEST_SUPPORTED_DATE = LocalDate.of(1900, 1, 1);

	public static final LocalDate LATEST_SUPPORTED_DATE = LocalDate.of(2100, 12, 31);

	private static final long TIMEZONE_SKEW_DAYS = 1;

	private ReferenceDatePolicy() {}

	public static boolean isTooFarInTheFuture(LocalDate referenceDate, Clock clock) {
		return referenceDate.isAfter(LocalDate.now(clock).plusDays(TIMEZONE_SKEW_DAYS));
	}

	public static boolean isOutsideSupportedWindow(LocalDate date) {
		return date.isBefore(EARLIEST_SUPPORTED_DATE) || date.isAfter(LATEST_SUPPORTED_DATE);
	}
}
