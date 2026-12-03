import { act, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { createElement } from "react";
import { toast } from "sonner";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { AssetDTO, CreateSnapshotDTO, SnapshotDTO } from "@/lib/api/types";
import { env } from "@/lib/env";
import { buildAsset, buildSnapshot } from "@/test/fixtures/portfolio";
import { server } from "@/test/msw/server";
import { renderWithProviders } from "@/test/render";
import { MonthlyUpdateSheet } from "./monthly-update-sheet";

vi.mock("sonner", () => ({ toast: { success: vi.fn(), error: vi.fn() } }));

const testSubject = MonthlyUpdateSheet;

const SYSTEM_TIME = new Date(2026, 11, 3, 12);
const CURRENT_MONTH_LABEL = "December 2026";
const PREVIOUS_MONTH_LABEL = "November 2026";
const CURRENT_MONTH_TITLE = `Update ${CURRENT_MONTH_LABEL}`;
const PREVIOUS_MONTH_TITLE = `Update ${PREVIOUS_MONTH_LABEL}`;
const CASH_CATEGORY = "Cash";
const INVESTMENTS_CATEGORY = "Investments";
const CASH_ASSET_COUNT = 2;
const INVESTMENTS_ASSET_COUNT = 1;

const PREVIOUS_MONTH_BUTTON = "Previous month";
const NEXT_MONTH_BUTTON = "Next month";
const RECORDED_BADGE = "Recorded";
const NO_VALUE_YET = "No value yet";
const SNAPSHOTS_ERROR_TITLE = "Could not load snapshots";
const TRY_AGAIN_BUTTON = "Try again";
const EMPTY_TITLE = "No assets to update";
const EMPTY_DESCRIPTION = "Only manual assets can be updated here.";
const SAVE_ONE_LABEL = "Save 1 value";
const SAVE_TWO_LABEL = "Save 2 values";
const SAVE_NONE_LABEL = "Save 0 values";
const PENDING_ONE_LABEL = "1 value to save";
const PENDING_ZERO_LABEL = "0 values to save";
const SKELETON_CLASS = "animate-pulse";
const SKELETON_COUNT = 3;

const USD_LAST_VALUE = "$1,234.50";
const EUR_LAST_VALUE = "€5,000.00";

const INVALID_AMOUNT_MESSAGE = "Enter a number";
const NEGATIVE_AMOUNT_MESSAGE = "Cannot be negative";

const alphaAsset: AssetDTO = buildAsset({
	id: "asset-alpha",
	name: "Alpha fund",
	categoryName: INVESTMENTS_CATEGORY,
	categoryIcon: "wallet",
	originalCurrency: "USD",
	latestValue: 1234.5,
	latestValueCurrency: "USD",
	liabilityType: "MANUAL"
});

const betaAsset: AssetDTO = buildAsset({
	id: "asset-beta",
	name: "Beta account",
	categoryName: CASH_CATEGORY,
	originalCurrency: "EUR",
	latestValue: 5000,
	latestValueCurrency: null,
	liabilityType: "MANUAL"
});

const gammaAsset: AssetDTO = buildAsset({
	id: "asset-gamma",
	name: "Gamma bond",
	categoryName: CASH_CATEGORY,
	originalCurrency: "EUR",
	latestValue: null,
	latestValueCurrency: null,
	liabilityType: null
});

const automaticAsset: AssetDTO = buildAsset({
	id: "asset-automatic",
	name: "Mortgage payment",
	categoryName: CASH_CATEGORY,
	originalCurrency: "EUR",
	latestValue: 900,
	liabilityType: "AUTOMATIC",
	paymentFrequency: "MONTHLY",
	paymentAmount: 900
});

type SnapshotPost = (body: CreateSnapshotDTO) => Response;

interface ModifierCase {
	label: string;
	modifiers: { metaKey?: boolean; ctrlKey?: boolean };
}

const MODIFIER_CASES: ModifierCase[] = [
	{ label: "Meta", modifiers: { metaKey: true } },
	{ label: "Control", modifiers: { ctrlKey: true } }
];

interface InvalidValueCase {
	label: string;
	value: string;
	message: string;
}

const INVALID_VALUE_CASES: InvalidValueCase[] = [
	{ label: "unparsable", value: "abc", message: INVALID_AMOUNT_MESSAGE },
	{ label: "negative", value: "-5", message: NEGATIVE_AMOUNT_MESSAGE }
];

function snapshotsUrl() {
	return `${env.apiUrl}/snapshots`;
}

function valueInputLabel(asset: AssetDTO, month = CURRENT_MONTH_LABEL) {
	return `${asset.name} value for ${month}`;
}

function buildRecordedSnapshot(overrides: Partial<SnapshotDTO> = {}): SnapshotDTO {
	return buildSnapshot({
		id: "snapshot-alpha-current",
		assetId: alphaAsset.id,
		assetName: alphaAsset.name,
		referenceDate: "2026-12-01",
		amountOriginalCurrency: alphaAsset.latestValue ?? 0,
		currency: "USD",
		exchangeRateToBase: 1,
		amountBaseCurrency: alphaAsset.latestValue ?? 0,
		source: "USER",
		...overrides
	});
}

function useSnapshotsFixture(snapshots: SnapshotDTO[]) {
	server.use(http.get(snapshotsUrl(), () => HttpResponse.json(snapshots)));
}

function useDeferredSnapshotsFixture(snapshots: SnapshotDTO[]) {
	let release: (() => void) | undefined;
	const gate = new Promise<void>(resolve => {
		release = resolve;
	});

	server.use(
		http.get(snapshotsUrl(), async () => {
			await gate;
			return HttpResponse.json(snapshots);
		})
	);

	return {
		release: () => {
			release?.();
		},
		isReleased: () => release !== undefined
	};
}

function usePostFixture(respond: SnapshotPost = () => HttpResponse.json(buildSnapshot())) {
	const posted: CreateSnapshotDTO[] = [];

	server.use(
		http.post(snapshotsUrl(), async ({ request }) => {
			const body = (await request.json()) as CreateSnapshotDTO;
			posted.push(body);
			return respond(body);
		})
	);

	return posted;
}

interface RenderSheetOptions {
	assets?: AssetDTO[];
	open?: boolean;
	onOpenChange?: (open: boolean) => void;
}

const DEFAULT_ASSETS: AssetDTO[] = [betaAsset, alphaAsset, automaticAsset, gammaAsset];

function renderSheet({
	assets = DEFAULT_ASSETS,
	open = true,
	onOpenChange = vi.fn()
}: RenderSheetOptions = {}) {
	return renderWithProviders(createElement(testSubject, { open, onOpenChange, assets }));
}

beforeEach(() => {
	vi.setSystemTime(SYSTEM_TIME);
	vi.mocked(toast.success).mockClear();
	vi.mocked(toast.error).mockClear();
	useSnapshotsFixture([]);
});

afterEach(() => {
	vi.useRealTimers();
});

describe("MonthlyUpdateSheet", () => {
	it("should render no body while closed", () => {
		// GIVEN
		const onOpenChange = vi.fn();

		// WHEN
		renderSheet({ open: false, onOpenChange, assets: [alphaAsset] });

		// THEN
		expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
		expect(screen.queryByText(CURRENT_MONTH_TITLE)).not.toBeInTheDocument();
	});

	it("should open on the current month with sorted, counted category groups", async () => {
		// GIVEN

		// WHEN
		renderSheet();

		// THEN
		expect(await screen.findByText(CURRENT_MONTH_TITLE)).toBeInTheDocument();
		await screen.findByLabelText(valueInputLabel(betaAsset));
		expect(screen.getByText(CURRENT_MONTH_LABEL)).toBeInTheDocument();
		expect(screen.getByText(/Values are recorded for the selected month/)).toBeInTheDocument();

		const headings = await screen.findAllByRole("heading", { level: 3 });
		expect(headings.map(heading => heading.textContent)).toEqual([
			CASH_CATEGORY,
			INVESTMENTS_CATEGORY
		]);

		const cashHeading = headings[0] as HTMLElement;
		const investmentsHeading = headings[1] as HTMLElement;
		const cashSection = cashHeading.closest("section") as HTMLElement;
		const investmentsSection = investmentsHeading.closest("section") as HTMLElement;

		expect(within(cashSection).getByText(String(CASH_ASSET_COUNT))).toBeInTheDocument();
		expect(
			within(investmentsSection).getByText(String(INVESTMENTS_ASSET_COUNT))
		).toBeInTheDocument();

		const categoryIcon = cashHeading.previousElementSibling;
		expect(categoryIcon?.tagName.toLowerCase()).toBe("svg");
		expect(categoryIcon).toHaveAttribute("aria-hidden", "true");

		expect(screen.getByRole("button", { name: PREVIOUS_MONTH_BUTTON })).toBeEnabled();
		expect(screen.getByRole("button", { name: NEXT_MONTH_BUTTON })).toBeDisabled();
	});

	it("should omit automatic liabilities from rows and counts", async () => {
		// GIVEN

		// WHEN
		renderSheet();

		// THEN
		await screen.findByLabelText(valueInputLabel(betaAsset));
		expect(screen.queryByText(automaticAsset.name)).not.toBeInTheDocument();
		expect(screen.queryByText("Automatic")).not.toBeInTheDocument();
		expect(screen.getAllByRole("textbox")).toHaveLength(DEFAULT_ASSETS.length - 1);
		expect(
			within(
				screen.getByRole("heading", { name: CASH_CATEGORY }).closest("section") as HTMLElement
			).getByText(String(CASH_ASSET_COUNT))
		).toBeInTheDocument();
	});

	it("should show the empty state without manual assets", async () => {
		// GIVEN

		// WHEN
		renderSheet({ assets: [automaticAsset] });

		// THEN
		expect(await screen.findByText(EMPTY_TITLE)).toBeInTheDocument();
		expect(screen.getByText(EMPTY_DESCRIPTION)).toBeInTheDocument();
		expect(screen.getByText(CURRENT_MONTH_TITLE)).toBeInTheDocument();
		expect(screen.queryByRole("textbox")).not.toBeInTheDocument();
	});

	it("should drop the date field and the This month shortcut", async () => {
		// GIVEN

		// WHEN
		renderSheet();

		// THEN
		await screen.findByLabelText(valueInputLabel(alphaAsset));
		expect(screen.queryByLabelText(/snapshot date/i)).not.toBeInTheDocument();
		expect(screen.queryByRole("button", { name: /this month/i })).not.toBeInTheDocument();
		expect(screen.queryByText(/this month/i)).not.toBeInTheDocument();
	});

	it("should prefill the recorded USER value for the month and badge the row", async () => {
		// GIVEN
		useSnapshotsFixture([
			buildRecordedSnapshot(),
			buildRecordedSnapshot({
				id: "snapshot-beta-scheduler",
				assetId: betaAsset.id,
				assetName: betaAsset.name,
				referenceDate: "2026-12-02",
				amountOriginalCurrency: 999,
				currency: "EUR",
				source: "SCHEDULER"
			}),
			buildRecordedSnapshot({
				id: "snapshot-beta-previous",
				assetId: betaAsset.id,
				assetName: betaAsset.name,
				referenceDate: "2026-11-30",
				amountOriginalCurrency: 777,
				currency: "EUR"
			})
		]);

		// WHEN
		renderSheet({ assets: [alphaAsset, betaAsset] });

		// THEN
		const alphaInput = await screen.findByLabelText(valueInputLabel(alphaAsset));
		expect(alphaInput).toHaveValue("1234.5");

		const betaInput = screen.getByLabelText(valueInputLabel(betaAsset));
		expect(betaInput).toHaveValue("");

		const badges = screen.getAllByText(RECORDED_BADGE);
		expect(badges).toHaveLength(1);
		expect(badges[0]?.parentElement).toHaveTextContent(alphaAsset.name);
		expect(screen.getByText(PENDING_ZERO_LABEL)).toBeInTheDocument();
	});

	it("should leave untouched rows empty and disabled while formatting their last value", async () => {
		// GIVEN

		// WHEN
		renderSheet({ assets: [alphaAsset, betaAsset, gammaAsset] });

		// THEN
		const alphaInput = await screen.findByLabelText(valueInputLabel(alphaAsset));
		const betaInput = screen.getByLabelText(valueInputLabel(betaAsset));
		const gammaInput = screen.getByLabelText(valueInputLabel(gammaAsset));

		expect(alphaInput).toHaveValue("");
		expect(alphaInput).toHaveAttribute("placeholder", String(alphaAsset.latestValue));
		expect(betaInput).toHaveValue("");
		expect(betaInput).toHaveAttribute("placeholder", String(betaAsset.latestValue));
		expect(gammaInput).toHaveValue("");
		expect(gammaInput).toHaveAttribute("placeholder", "0");

		expect(screen.getByText(`Last value: ${USD_LAST_VALUE}`)).toBeInTheDocument();
		expect(screen.getByText(`Last value: ${EUR_LAST_VALUE}`)).toBeInTheDocument();
		expect(screen.getByText(NO_VALUE_YET)).toBeInTheDocument();

		expect(screen.getByText(PENDING_ZERO_LABEL)).toBeInTheDocument();
		expect(screen.getByRole("button", { name: SAVE_NONE_LABEL })).toBeDisabled();
	});

	it.each(INVALID_VALUE_CASES)(
		"should block a $label value with an inline error and never save",
		async ({ value, message }) => {
			// GIVEN
			const posted = usePostFixture();

			// WHEN
			renderSheet({ assets: [alphaAsset] });
			const input = await screen.findByLabelText(valueInputLabel(alphaAsset));
			fireEvent.change(input, { target: { value } });
			fireEvent.click(screen.getByRole("button", { name: SAVE_ONE_LABEL }));

			// THEN
			expect(screen.getByRole("alert")).toHaveTextContent(message);
			expect(input).toHaveAttribute("aria-invalid", "true");
			expect(posted).toHaveLength(0);
			expect(toast.success).not.toHaveBeenCalled();
			expect(toast.error).not.toHaveBeenCalled();
		}
	);

	it("should focus the first invalid row and clear only the edited error", async () => {
		// GIVEN
		const posted = usePostFixture();

		// WHEN
		renderSheet({ assets: [alphaAsset, betaAsset, gammaAsset] });
		const alphaInput = await screen.findByLabelText(valueInputLabel(alphaAsset));
		const betaInput = screen.getByLabelText(valueInputLabel(betaAsset));
		const gammaInput = screen.getByLabelText(valueInputLabel(gammaAsset));
		fireEvent.change(alphaInput, { target: { value: "abc" } });
		fireEvent.change(betaInput, { target: { value: "-5" } });
		fireEvent.click(screen.getByRole("button", { name: SAVE_TWO_LABEL }));

		// THEN
		expect(screen.getAllByRole("alert")).toHaveLength(2);
		expect(document.activeElement).toBe(betaInput);
		expect(posted).toHaveLength(0);

		// WHEN
		fireEvent.change(alphaInput, { target: { value: "12" } });

		// THEN
		const remainingAlerts = screen.getAllByRole("alert");
		expect(remainingAlerts).toHaveLength(1);
		expect(remainingAlerts[0]).toHaveTextContent(NEGATIVE_AMOUNT_MESSAGE);
		expect(alphaInput).not.toHaveAttribute("aria-invalid");

		// WHEN
		fireEvent.change(gammaInput, { target: { value: "7" } });

		// THEN
		expect(screen.getAllByRole("alert")).toHaveLength(1);
	});

	it("should not save when every row is untouched", async () => {
		// GIVEN
		const posted = usePostFixture();
		const onOpenChange = vi.fn();

		// WHEN
		renderSheet({ assets: [alphaAsset], onOpenChange });
		await screen.findByLabelText(valueInputLabel(alphaAsset));
		fireEvent.keyDown(window, { key: "Enter", metaKey: true });

		// THEN
		expect(posted).toHaveLength(0);
		expect(toast.success).not.toHaveBeenCalled();
		expect(onOpenChange).not.toHaveBeenCalled();
		expect(screen.queryByRole("alert")).not.toBeInTheDocument();
	});

	it("should ignore non-shortcut keys", async () => {
		// GIVEN
		const posted = usePostFixture();

		// WHEN
		renderSheet({ assets: [alphaAsset] });
		const input = await screen.findByLabelText(valueInputLabel(alphaAsset));
		fireEvent.change(input, { target: { value: "10" } });
		fireEvent.keyDown(window, { key: "a" });
		fireEvent.keyDown(window, { key: "Enter" });

		// THEN
		expect(posted).toHaveLength(0);
		expect(screen.getByText(PENDING_ONE_LABEL)).toBeInTheDocument();
	});

	it("should save from the footer button and close with a toast", async () => {
		// GIVEN
		const onOpenChange = vi.fn();
		const posted = usePostFixture();

		// WHEN
		renderSheet({ assets: [alphaAsset, betaAsset], onOpenChange });
		const betaInput = await screen.findByLabelText(valueInputLabel(betaAsset));
		fireEvent.change(betaInput, { target: { value: "1500" } });
		fireEvent.click(screen.getByRole("button", { name: SAVE_ONE_LABEL }));

		// THEN
		await waitFor(() =>
			expect(toast.success).toHaveBeenCalledWith(`${CURRENT_MONTH_LABEL} updated`)
		);
		expect(onOpenChange).toHaveBeenCalledWith(false);
		expect(posted).toHaveLength(1);
		expect(posted[0]).toMatchObject({
			assetId: betaAsset.id,
			amountOriginalCurrency: 1500
		});
	});

	it.each(MODIFIER_CASES)("should save on $label+Enter", async ({ modifiers }) => {
		// GIVEN
		const posted = usePostFixture();

		// WHEN
		renderSheet({ assets: [alphaAsset] });
		const input = await screen.findByLabelText(valueInputLabel(alphaAsset));
		fireEvent.change(input, { target: { value: "2000" } });
		fireEvent.keyDown(input, { key: "Enter", ...modifiers });

		// THEN
		await waitFor(() =>
			expect(toast.success).toHaveBeenCalledWith(`${CURRENT_MONTH_LABEL} updated`)
		);
		expect(posted[0]).toMatchObject({ assetId: alphaAsset.id, amountOriginalCurrency: 2000 });
	});

	it("should skip a shortcut save while the mutation is pending", async () => {
		// GIVEN
		let releasePost: (() => void) | undefined;
		const posted: CreateSnapshotDTO[] = [];
		server.use(
			http.post(snapshotsUrl(), async ({ request }) => {
				posted.push((await request.json()) as CreateSnapshotDTO);
				await new Promise<void>(resolve => {
					releasePost = resolve;
				});
				return HttpResponse.json(buildSnapshot());
			})
		);

		// WHEN
		renderSheet({ assets: [alphaAsset] });
		const input = await screen.findByLabelText(valueInputLabel(alphaAsset));
		fireEvent.change(input, { target: { value: "100" } });
		const saveButton = screen.getByRole("button", { name: SAVE_ONE_LABEL });
		fireEvent.click(saveButton);
		await waitFor(() => expect(posted).toHaveLength(1));
		expect(saveButton).toBeDisabled();

		// WHEN
		fireEvent.keyDown(window, { key: "Enter", metaKey: true });

		// THEN
		expect(posted).toHaveLength(1);

		// WHEN
		await act(async () => {
			releasePost?.();
		});

		// THEN
		await waitFor(() =>
			expect(toast.success).toHaveBeenCalledWith(`${CURRENT_MONTH_LABEL} updated`)
		);
		expect(posted).toHaveLength(1);
	});

	it("should keep only the failed rows after a partial failure", async () => {
		// GIVEN
		const onOpenChange = vi.fn();
		const posted = usePostFixture(body =>
			body.assetId === betaAsset.id
				? new HttpResponse(null, { status: 500 })
				: HttpResponse.json(buildSnapshot())
		);

		// WHEN
		renderSheet({ assets: [alphaAsset, betaAsset], onOpenChange });
		const alphaInput = await screen.findByLabelText(valueInputLabel(alphaAsset));
		const betaInput = screen.getByLabelText(valueInputLabel(betaAsset));
		fireEvent.change(alphaInput, { target: { value: "20" } });
		fireEvent.change(betaInput, { target: { value: "150" } });

		// THEN
		expect(screen.getByText("2 values to save")).toBeInTheDocument();
		fireEvent.click(screen.getByRole("button", { name: SAVE_TWO_LABEL }));

		// THEN
		await waitFor(() => expect(toast.error).toHaveBeenCalledWith("Saved 1 of 2; 1 failed"));
		expect(onOpenChange).not.toHaveBeenCalledWith(false);
		expect(posted).toHaveLength(2);

		expect(alphaInput).toHaveValue("");
		expect(betaInput).toHaveValue("150");
		expect(screen.getByText(PENDING_ONE_LABEL)).toBeInTheDocument();
		expect(screen.queryByRole("alert")).not.toBeInTheDocument();
	});

	it("should show the loading skeleton until the snapshots arrive", async () => {
		// GIVEN
		const deferred = useDeferredSnapshotsFixture([]);

		// WHEN
		renderSheet({ assets: [alphaAsset] });

		// THEN
		expect(document.querySelectorAll(`.${SKELETON_CLASS}`)).toHaveLength(SKELETON_COUNT);
		expect(screen.queryByLabelText(valueInputLabel(alphaAsset))).not.toBeInTheDocument();

		// WHEN
		await waitFor(() => expect(deferred.isReleased()).toBe(true));
		await act(async () => {
			deferred.release();
		});

		// THEN
		expect(await screen.findByLabelText(valueInputLabel(alphaAsset))).toBeInTheDocument();
	});

	it("should return early on a shortcut save while the snapshots load", async () => {
		// GIVEN
		const posted = usePostFixture();
		const deferred = useDeferredSnapshotsFixture([]);

		// WHEN
		renderSheet({ assets: [alphaAsset] });
		await waitFor(() => expect(deferred.isReleased()).toBe(true));
		fireEvent.keyDown(window, { key: "Enter", metaKey: true });

		// THEN
		expect(posted).toHaveLength(0);
		expect(toast.success).not.toHaveBeenCalled();

		// WHEN
		await act(async () => {
			deferred.release();
		});

		// THEN
		expect(await screen.findByLabelText(valueInputLabel(alphaAsset))).toBeInTheDocument();
	});

	it("should offer a retry when the snapshots request fails", async () => {
		// GIVEN
		let requests = 0;
		server.use(
			http.get(snapshotsUrl(), () => {
				requests += 1;
				return requests === 1 ? new HttpResponse(null, { status: 503 }) : HttpResponse.json([]);
			})
		);

		// WHEN
		renderSheet({ assets: [alphaAsset] });

		// THEN
		expect(await screen.findByText(SNAPSHOTS_ERROR_TITLE)).toBeInTheDocument();
		expect(screen.getByText(CURRENT_MONTH_TITLE)).toBeInTheDocument();
		expect(
			screen.getByText("The monthly values need the existing snapshots to compare against.")
		).toBeInTheDocument();

		// WHEN
		fireEvent.click(screen.getByRole("button", { name: TRY_AGAIN_BUTTON }));

		// THEN
		expect(await screen.findByLabelText(valueInputLabel(alphaAsset))).toBeInTheDocument();
		expect(screen.queryByText(SNAPSHOTS_ERROR_TITLE)).not.toBeInTheDocument();
	});

	it("should navigate between months and disable Next on the current month", async () => {
		// GIVEN

		// WHEN
		renderSheet({ assets: [alphaAsset] });
		await screen.findByLabelText(valueInputLabel(alphaAsset));
		fireEvent.click(screen.getByRole("button", { name: PREVIOUS_MONTH_BUTTON }));

		// THEN
		expect(screen.getByText(PREVIOUS_MONTH_TITLE)).toBeInTheDocument();
		expect(screen.getByText(PREVIOUS_MONTH_LABEL)).toBeInTheDocument();
		expect(
			screen.getByLabelText(valueInputLabel(alphaAsset, PREVIOUS_MONTH_LABEL))
		).toBeInTheDocument();
		expect(screen.getByRole("button", { name: NEXT_MONTH_BUTTON })).toBeEnabled();

		// WHEN
		fireEvent.click(screen.getByRole("button", { name: NEXT_MONTH_BUTTON }));

		// THEN
		expect(screen.getByText(CURRENT_MONTH_TITLE)).toBeInTheDocument();
		expect(screen.getByRole("button", { name: NEXT_MONTH_BUTTON })).toBeDisabled();
	});

	it("should move focus with Enter and keep it on the last row", async () => {
		// GIVEN

		// WHEN
		renderSheet({ assets: [alphaAsset, betaAsset, gammaAsset] });
		const betaInput = await screen.findByLabelText(valueInputLabel(betaAsset));
		const gammaInput = screen.getByLabelText(valueInputLabel(gammaAsset));
		const alphaInput = screen.getByLabelText(valueInputLabel(alphaAsset));
		fireEvent.keyDown(betaInput, { key: "a" });
		fireEvent.keyDown(betaInput, { key: "Enter" });

		// THEN
		expect(document.activeElement).toBe(gammaInput);

		// WHEN
		fireEvent.keyDown(gammaInput, { key: "Enter" });

		// THEN
		expect(document.activeElement).toBe(alphaInput);

		// WHEN
		fireEvent.keyDown(alphaInput, { key: "Enter" });

		// THEN
		expect(document.activeElement).toBe(alphaInput);
	});
});
