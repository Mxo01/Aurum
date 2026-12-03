import { describe, expect, it } from "vitest";
import { buildAsset, buildSnapshot } from "@/test/fixtures/portfolio";
import type { MonthKey } from "./monthly";
import {
	changedEntries,
	currentMonth,
	isSameMonth,
	monthEnd,
	monthKeyOf,
	monthLabel,
	monthStart,
	pendingRows,
	recordedSnapshot,
	shiftMonth,
	snapshotDateFor
} from "./monthly";

const ASSET_A_ID = "asset-a";
const ASSET_B_ID = "asset-b";
const RECORDED_AMOUNT = 300;
const UNRECORDED_AMOUNT = 150;
const CHANGED_AMOUNT = 350;
const INVALID_INPUT = "abc";
const FIRST_READ = 1;
const DECEMBER: MonthKey = { year: 2026, month: 11 };

function buildRow(id: string) {
	return buildAsset({ id });
}

function rowsOf(...rows: ReturnType<typeof buildRow>[]) {
	return rows;
}

interface MonthKeyCase {
	readonly label: string;
	readonly iso: string;
	readonly expected: MonthKey;
}

const MONTH_KEY_CASES: MonthKeyCase[] = [
	{ label: "a January date", iso: "2026-01-15", expected: { year: 2026, month: 0 } },
	{ label: "a December date", iso: "2026-12-31", expected: { year: 2026, month: 11 } },
	{ label: "a leap day", iso: "2024-02-29", expected: { year: 2024, month: 1 } },
	{
		label: "an instant carrying a time part",
		iso: "2026-07-01T12:30:00Z",
		expected: { year: 2026, month: 6 }
	}
];

describe("monthKeyOf", () => {
	it.each(MONTH_KEY_CASES)("should read the month of $label", ({ iso, expected }) => {
		// GIVEN
		const testSubject = monthKeyOf;

		// WHEN
		const expectedMonth = testSubject(iso);

		// THEN
		expect(expectedMonth).toEqual(expected);
	});
});

describe("currentMonth", () => {
	it("should read the year and zero-based month of the given day", () => {
		// GIVEN
		const testSubject = currentMonth;
		const mockToday = new Date(2026, 11, 3, 23, 30);

		// WHEN
		const expected = testSubject(mockToday);

		// THEN
		expect(expected).toEqual(DECEMBER);
	});
});

interface ShiftMonthCase {
	readonly label: string;
	readonly key: MonthKey;
	readonly delta: number;
	readonly expected: MonthKey;
}

const SHIFT_MONTH_CASES: ShiftMonthCase[] = [
	{
		label: "move forward inside the year",
		key: { year: 2026, month: 0 },
		delta: 1,
		expected: { year: 2026, month: 1 }
	},
	{
		label: "move backward inside the year",
		key: { year: 2026, month: 5 },
		delta: -1,
		expected: { year: 2026, month: 4 }
	},
	{
		label: "cross into January from December",
		key: { year: 2026, month: 11 },
		delta: 1,
		expected: { year: 2027, month: 0 }
	},
	{
		label: "cross into December from January",
		key: { year: 2026, month: 0 },
		delta: -1,
		expected: { year: 2025, month: 11 }
	},
	{
		label: "jump more than a year forward",
		key: { year: 2026, month: 11 },
		delta: 13,
		expected: { year: 2028, month: 0 }
	},
	{
		label: "jump more than a year backward",
		key: { year: 2026, month: 0 },
		delta: -13,
		expected: { year: 2024, month: 11 }
	}
];

describe("shiftMonth", () => {
	it.each(SHIFT_MONTH_CASES)("should $label", ({ key, delta, expected }) => {
		// GIVEN
		const testSubject = shiftMonth;

		// WHEN
		const expectedMonth = testSubject(key, delta);

		// THEN
		expect(expectedMonth).toEqual(expected);
	});
});

describe("isSameMonth", () => {
	it("should be true for the same year and month", () => {
		// GIVEN
		const testSubject = isSameMonth;

		// WHEN
		const expected = testSubject({ year: 2026, month: 11 }, { year: 2026, month: 11 });

		// THEN
		expect(expected).toBe(true);
	});

	it.each([
		{ label: "a different year", other: { year: 2025, month: 11 } },
		{ label: "a different month", other: { year: 2026, month: 10 } }
	])("should be false for $label", ({ other }) => {
		// GIVEN
		const testSubject = isSameMonth;

		// WHEN
		const expected = testSubject(DECEMBER, other);

		// THEN
		expect(expected).toBe(false);
	});
});

describe("monthLabel", () => {
	it.each([
		{ key: { year: 2026, month: 11 }, expected: "December 2026" },
		{ key: { year: 2026, month: 0 }, expected: "January 2026" },
		{ key: { year: 2026, month: 8 }, expected: "September 2026" }
	])("should title-case $expected", ({ key, expected }) => {
		// GIVEN
		const testSubject = monthLabel;

		// WHEN
		const expectedLabel = testSubject(key);

		// THEN
		expect(expectedLabel).toBe(expected);
	});
});

describe("monthStart", () => {
	it.each([
		{ key: { year: 2026, month: 0 }, expected: "2026-01-01" },
		{ key: { year: 2026, month: 11 }, expected: "2026-12-01" },
		{ key: { year: 999, month: 4 }, expected: "0999-05-01" }
	])("should return $expected as the first day", ({ key, expected }) => {
		// GIVEN
		const testSubject = monthStart;

		// WHEN
		const expectedStart = testSubject(key);

		// THEN
		expect(expectedStart).toBe(expected);
	});
});

describe("monthEnd", () => {
	it.each([
		{ label: "a non-leap February", key: { year: 2026, month: 1 }, expected: "2026-02-28" },
		{ label: "a leap February", key: { year: 2028, month: 1 }, expected: "2028-02-29" },
		{ label: "a 30-day month", key: { year: 2026, month: 3 }, expected: "2026-04-30" },
		{ label: "a 31-day month", key: { year: 2026, month: 11 }, expected: "2026-12-31" }
	])("should return the last day of $label", ({ key, expected }) => {
		// GIVEN
		const testSubject = monthEnd;

		// WHEN
		const expectedEnd = testSubject(key);

		// THEN
		expect(expectedEnd).toBe(expected);
	});
});

interface SnapshotDateCase {
	readonly label: string;
	readonly key: MonthKey;
	readonly today: Date;
	readonly expected: string;
}

const SNAPSHOT_DATE_CASES: SnapshotDateCase[] = [
	{
		label: "the last day of a past month",
		key: { year: 2026, month: 10 },
		today: new Date(2026, 11, 3),
		expected: "2026-11-30"
	},
	{
		label: "today in the current month",
		key: DECEMBER,
		today: new Date(2026, 11, 3),
		expected: "2026-12-03"
	},
	{
		label: "today when it is the last day of the month",
		key: DECEMBER,
		today: new Date(2026, 11, 31),
		expected: "2026-12-31"
	},
	{
		label: "today for a future month, never a future date",
		key: { year: 2027, month: 0 },
		today: new Date(2026, 11, 3),
		expected: "2026-12-03"
	}
];

describe("snapshotDateFor", () => {
	it.each(SNAPSHOT_DATE_CASES)("should return $label", ({ key, today, expected }) => {
		// GIVEN
		const testSubject = snapshotDateFor;

		// WHEN
		const expectedDate = testSubject(key, today);

		// THEN
		expect(expectedDate).toBe(expected);
	});
});

describe("recordedSnapshot", () => {
	it("should return the user snapshot recorded for the asset and month", () => {
		// GIVEN
		const testSubject = recordedSnapshot;
		const mockSchedulerSnapshot = buildSnapshot({
			assetId: ASSET_A_ID,
			referenceDate: "2026-12-05",
			source: "SCHEDULER"
		});
		const mockOtherAssetSnapshot = buildSnapshot({
			assetId: ASSET_B_ID,
			referenceDate: "2026-12-05",
			source: "USER"
		});
		const mockOtherMonthSnapshot = buildSnapshot({
			assetId: ASSET_A_ID,
			referenceDate: "2026-11-05",
			source: "USER"
		});
		const mockRecordedSnapshot = buildSnapshot({
			assetId: ASSET_A_ID,
			referenceDate: "2026-12-10",
			amountOriginalCurrency: RECORDED_AMOUNT,
			source: "USER"
		});

		// WHEN
		const expected = testSubject(
			[mockSchedulerSnapshot, mockOtherAssetSnapshot, mockOtherMonthSnapshot, mockRecordedSnapshot],
			ASSET_A_ID,
			DECEMBER
		);

		// THEN
		expect(expected).toBe(mockRecordedSnapshot);
	});

	it("should ignore snapshots written by the scheduler", () => {
		// GIVEN
		const testSubject = recordedSnapshot;
		const mockSchedulerSnapshot = buildSnapshot({
			assetId: ASSET_A_ID,
			referenceDate: "2026-12-05",
			source: "SCHEDULER"
		});

		// WHEN
		const expected = testSubject([mockSchedulerSnapshot], ASSET_A_ID, DECEMBER);

		// THEN
		expect(expected).toBeUndefined();
	});

	it("should return nothing without snapshots", () => {
		// GIVEN
		const testSubject = recordedSnapshot;

		// WHEN
		const expected = testSubject([], ASSET_A_ID, DECEMBER);

		// THEN
		expect(expected).toBeUndefined();
	});
});

describe("pendingRows", () => {
	it("should return nothing when no row carries a value", () => {
		// GIVEN
		const testSubject = pendingRows;
		const mockRows = [buildRow(ASSET_A_ID), buildRow(ASSET_B_ID)];

		// WHEN
		const expectedEmpty = testSubject(mockRows, {}, [], DECEMBER);
		const expectedBlank = testSubject(mockRows, { [ASSET_A_ID]: "   " }, [], DECEMBER);

		// THEN
		expect(expectedEmpty).toEqual([]);
		expect(expectedBlank).toEqual([]);
	});

	it("should include a valid value with no recorded snapshot", () => {
		// GIVEN
		const testSubject = pendingRows;
		const mockRow = buildRow(ASSET_A_ID);

		// WHEN
		const expected = testSubject(rowsOf(mockRow), { [ASSET_A_ID]: " 1,000.50 " }, [], DECEMBER);

		// THEN
		expect(expected).toEqual([mockRow]);
	});

	it("should include invalid input so the save stays blocked", () => {
		// GIVEN
		const testSubject = pendingRows;
		const mockRow = buildRow(ASSET_A_ID);

		// WHEN
		const expected = testSubject(rowsOf(mockRow), { [ASSET_A_ID]: INVALID_INPUT }, [], DECEMBER);

		// THEN
		expect(expected).toEqual([mockRow]);
	});

	it("should exclude a row whose value matches the recorded snapshot", () => {
		// GIVEN
		const testSubject = pendingRows;
		const mockRow = buildRow(ASSET_A_ID);
		const mockSnapshots = [
			buildSnapshot({
				assetId: ASSET_A_ID,
				referenceDate: "2026-12-01",
				amountOriginalCurrency: RECORDED_AMOUNT,
				source: "USER"
			})
		];

		// WHEN
		const expected = testSubject(
			rowsOf(mockRow),
			{ [ASSET_A_ID]: String(RECORDED_AMOUNT) },
			mockSnapshots,
			DECEMBER
		);

		// THEN
		expect(expected).toEqual([]);
	});

	it("should include a row whose value changed since the recorded snapshot", () => {
		// GIVEN
		const testSubject = pendingRows;
		const mockRow = buildRow(ASSET_A_ID);
		const mockSnapshots = [
			buildSnapshot({
				assetId: ASSET_A_ID,
				referenceDate: "2026-12-01",
				amountOriginalCurrency: RECORDED_AMOUNT,
				source: "USER"
			})
		];

		// WHEN
		const expected = testSubject(
			rowsOf(mockRow),
			{ [ASSET_A_ID]: String(CHANGED_AMOUNT) },
			mockSnapshots,
			DECEMBER
		);

		// THEN
		expect(expected).toEqual([mockRow]);
	});
});

describe("changedEntries", () => {
	it("should build entries for changed rows using the reference date of the month", () => {
		// GIVEN
		const testSubject = changedEntries;
		const mockChangedRow = buildRow(ASSET_A_ID);
		const mockUnchangedRow = buildRow(ASSET_B_ID);
		const mockSnapshots = [
			buildSnapshot({
				assetId: ASSET_B_ID,
				referenceDate: "2026-12-01",
				amountOriginalCurrency: RECORDED_AMOUNT,
				source: "USER"
			})
		];

		// WHEN
		const expected = testSubject(
			[mockChangedRow, mockUnchangedRow],
			{ [ASSET_A_ID]: String(UNRECORDED_AMOUNT), [ASSET_B_ID]: String(RECORDED_AMOUNT) },
			mockSnapshots,
			DECEMBER,
			new Date(2026, 11, 3)
		);

		// THEN
		expect(expected).toEqual([
			{
				assetId: ASSET_A_ID,
				referenceDate: "2026-12-03",
				amountOriginalCurrency: UNRECORDED_AMOUNT
			}
		]);
	});

	it("should use the last day of a past month", () => {
		// GIVEN
		const testSubject = changedEntries;
		const mockRow = buildRow(ASSET_A_ID);

		// WHEN
		const expected = testSubject(
			rowsOf(mockRow),
			{ [ASSET_A_ID]: String(UNRECORDED_AMOUNT) },
			[],
			{ year: 2026, month: 10 },
			new Date(2026, 11, 3)
		);

		// THEN
		expect(expected).toEqual([
			{
				assetId: ASSET_A_ID,
				referenceDate: "2026-11-30",
				amountOriginalCurrency: UNRECORDED_AMOUNT
			}
		]);
	});

	it("should skip invalid input", () => {
		// GIVEN
		const testSubject = changedEntries;
		const mockRow = buildRow(ASSET_A_ID);

		// WHEN
		const expected = testSubject(
			rowsOf(mockRow),
			{ [ASSET_A_ID]: INVALID_INPUT },
			[],
			DECEMBER,
			new Date(2026, 11, 3)
		);

		// THEN
		expect(expected).toEqual([]);
	});

	it("should skip a row whose value disappears between filtering and mapping", () => {
		// GIVEN
		const testSubject = changedEntries;
		const mockRow = buildRow(ASSET_A_ID);
		const mockValues: Record<string, string> = {};
		let readCount = 0;
		Object.defineProperty(mockValues, ASSET_A_ID, {
			enumerable: true,
			get: () => {
				readCount += 1;
				return readCount === FIRST_READ ? String(UNRECORDED_AMOUNT) : undefined;
			}
		});

		// WHEN
		const expected = testSubject(rowsOf(mockRow), mockValues, [], DECEMBER, new Date(2026, 11, 3));

		// THEN
		expect(expected).toEqual([]);
	});

	it("should return nothing without rows", () => {
		// GIVEN
		const testSubject = changedEntries;

		// WHEN
		const expected = testSubject([], {}, [], DECEMBER, new Date(2026, 11, 3));

		// THEN
		expect(expected).toEqual([]);
	});
});
