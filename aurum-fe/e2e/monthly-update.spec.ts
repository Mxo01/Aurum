import type { Request } from "@playwright/test";
import { buildAsset, expect, test } from "./fixtures/aurum";

const ASSETS_PAGE = "/assets";
const SNAPSHOTS_PATH = "/snapshots";
const POST_METHOD = "POST";

const FIXED_NOW = new Date("2026-03-15T12:00:00");
const SHEET_TITLE = "Update March 2026";
const UPDATED_TOAST = "March 2026 updated";
const LEGACY_MONTH_LABEL = "This month";
const SNAPSHOT_DATE_LABEL = "Snapshot date";

const TARGET_ASSET_ID = "a1";
const TARGET_ASSET_NAME = "Apartment Berlin";
const TARGET_VALUE_LABEL = `${TARGET_ASSET_NAME} value for March 2026`;
const TYPED_VALUE = "450000";
const TYPED_AMOUNT = 450000;
const TYPED_VALUE_DISPLAY = "€450,000.00";
// Today, not the end of the month: the sheet records the value on the day it is entered.
const SNAPSHOT_REFERENCE_DATE = "2026-03-15";
const SNAPSHOT_DATE_DISPLAY = "Mar 15, 2026";

const HISTORY_TITLE = `History · ${TARGET_ASSET_NAME}`;

const AUTOMATIC_LIABILITY = { id: "a4", name: "Car Loan" };

interface SnapshotPayload {
	assetId: string;
	referenceDate: string;
	amountOriginalCurrency: number;
}

function isRecord(value: unknown): value is Record<string, unknown> {
	return typeof value === "object" && value !== null;
}

function isSnapshotPost(request: Request) {
	return request.method() === POST_METHOD && new URL(request.url()).pathname === SNAPSHOTS_PATH;
}

// The captured bytes are the assertion's source of truth: a payload that stopped carrying the
// asset, the date or the amount must break this spec instead of passing on an empty body.
function snapshotPayloadOf(request: Request): SnapshotPayload {
	const body = request.postData();
	const parsed: unknown = body === null ? null : JSON.parse(body);

	if (
		!isRecord(parsed) ||
		typeof parsed.assetId !== "string" ||
		typeof parsed.referenceDate !== "string" ||
		typeof parsed.amountOriginalCurrency !== "number"
	) {
		throw new Error(`Not a snapshot payload: ${String(body)}`);
	}

	return {
		assetId: parsed.assetId,
		referenceDate: parsed.referenceDate,
		amountOriginalCurrency: parsed.amountOriginalCurrency
	};
}

test("records one monthly value on today and shows it in the history", async ({ page, api }) => {
	await page.clock.install({ time: FIXED_NOW });
	api.assets.push(
		buildAsset({
			id: AUTOMATIC_LIABILITY.id,
			name: AUTOMATIC_LIABILITY.name,
			categoryId: "c6",
			type: "LIABILITY",
			liabilityType: "AUTOMATIC",
			paymentFrequency: "MONTHLY",
			paymentAmount: 500,
			initialValue: 12000,
			latestValue: 12000,
			latestValueBase: 12000,
			previousValue: 12000
		})
	);

	await page.goto(ASSETS_PAGE);
	await page.getByRole("button", { name: "Update month" }).click();

	const sheet = page.getByRole("dialog", { name: SHEET_TITLE });
	await expect(sheet.getByRole("heading", { name: SHEET_TITLE })).toBeVisible();
	await expect(sheet.getByText(AUTOMATIC_LIABILITY.name)).toHaveCount(0);
	await expect(sheet.getByText(LEGACY_MONTH_LABEL)).toHaveCount(0);
	await expect(sheet.getByLabel(SNAPSHOT_DATE_LABEL)).toHaveCount(0);

	const value = sheet.getByLabel(TARGET_VALUE_LABEL);
	await value.fill(TYPED_VALUE);

	const posted = page.waitForRequest(isSnapshotPost);
	await value.press("ControlOrMeta+Enter");

	const payload = snapshotPayloadOf(await posted);
	expect(payload.assetId).toBe(TARGET_ASSET_ID);
	expect(payload.referenceDate).toBe(SNAPSHOT_REFERENCE_DATE);
	expect(payload.amountOriginalCurrency).toBe(TYPED_AMOUNT);

	await expect(page.getByText(UPDATED_TOAST, { exact: true })).toBeVisible();
	await expect(page.getByRole("dialog")).toHaveCount(0);

	await page
		.getByRole("button", { name: `Actions for ${TARGET_ASSET_NAME}` })
		.filter({ visible: true })
		.first()
		.click();
	await page.getByRole("menuitem", { name: "History" }).click();

	const history = page.getByRole("dialog", { name: HISTORY_TITLE });
	await expect(history.getByRole("heading", { name: HISTORY_TITLE })).toBeVisible();

	const row = history.getByRole("row").filter({ hasText: SNAPSHOT_DATE_DISPLAY });
	await expect(row).toHaveCount(1);
	await expect(row).toContainText(TYPED_VALUE_DISPLAY);
});
