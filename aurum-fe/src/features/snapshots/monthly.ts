import type { AssetDTO, CreateSnapshotDTO, SnapshotDTO } from "@/lib/api/types";
import { toDateOnly } from "@/lib/format/date";
import { parseDecimalInput } from "@/lib/validation";

export interface MonthKey {
	year: number;
	/** Zero-based, as `Date#getMonth`. */
	month: number;
}

const MONTHS_IN_YEAR = 12;
const MONTH_LABEL_LOCALE = "en-US";
const DATE_ONLY_PREFIX = 7;
const ISO_MONTH_START_DAY = 1;

function pad(value: number, length = 2) {
	return String(value).padStart(length, "0");
}

function monthIndex(key: MonthKey) {
	return key.year * MONTHS_IN_YEAR + key.month;
}

export function monthKeyOf(iso: string): MonthKey {
	const [year, month] = iso.slice(0, DATE_ONLY_PREFIX).split("-");
	return { year: Number(year), month: Number(month) - 1 };
}

export function currentMonth(today: Date): MonthKey {
	return { year: today.getFullYear(), month: today.getMonth() };
}

export function shiftMonth(key: MonthKey, delta: number): MonthKey {
	const index = monthIndex(key) + delta;
	return {
		year: Math.floor(index / MONTHS_IN_YEAR),
		month: ((index % MONTHS_IN_YEAR) + MONTHS_IN_YEAR) % MONTHS_IN_YEAR
	};
}

export function isSameMonth(a: MonthKey, b: MonthKey) {
	return a.year === b.year && a.month === b.month;
}

export function monthLabel(key: MonthKey) {
	return new Intl.DateTimeFormat(MONTH_LABEL_LOCALE, {
		month: "long",
		year: "numeric"
	}).format(new Date(key.year, key.month, ISO_MONTH_START_DAY));
}

export function monthStart(key: MonthKey) {
	return `${pad(key.year, 4)}-${pad(key.month + 1)}-${pad(ISO_MONTH_START_DAY)}`;
}

export function monthEnd(key: MonthKey) {
	const lastDay = new Date(key.year, key.month + 1, 0).getDate();
	return `${pad(key.year, 4)}-${pad(key.month + 1)}-${pad(lastDay)}`;
}

export function snapshotDateFor(key: MonthKey, today: Date) {
	const monthLastDay = monthEnd(key);
	const todayDate = toDateOnly(today);
	return todayDate < monthLastDay ? todayDate : monthLastDay;
}

export function recordedSnapshot(
	snapshots: SnapshotDTO[],
	assetId: string,
	key: MonthKey
): SnapshotDTO | undefined {
	return snapshots.find(
		snapshot =>
			snapshot.assetId === assetId &&
			snapshot.source === "USER" &&
			isSameMonth(monthKeyOf(snapshot.referenceDate), key)
	);
}

/** Rows carrying a value that is not yet recorded for the month, invalid input included. */
export function pendingRows(
	rows: AssetDTO[],
	values: Record<string, string>,
	snapshots: SnapshotDTO[],
	key: MonthKey
): AssetDTO[] {
	return rows.filter(row => {
		const raw = (values[row.id] ?? "").trim();
		if (raw === "") return false;

		const value = parseDecimalInput(raw);
		if (value === null) return true;

		const recorded = recordedSnapshot(snapshots, row.id, key);
		return recorded === undefined || recorded.amountOriginalCurrency !== value;
	});
}

export function changedEntries(
	rows: AssetDTO[],
	values: Record<string, string>,
	snapshots: SnapshotDTO[],
	key: MonthKey,
	today: Date
): CreateSnapshotDTO[] {
	const entries: CreateSnapshotDTO[] = [];
	const referenceDate = snapshotDateFor(key, today);

	for (const row of pendingRows(rows, values, snapshots, key)) {
		const value = parseDecimalInput(values[row.id] ?? "");
		if (value === null) continue;

		entries.push({ assetId: row.id, referenceDate, amountOriginalCurrency: value });
	}

	return entries;
}
