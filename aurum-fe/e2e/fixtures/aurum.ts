import { expect, test as base, type Page, type Route } from "@playwright/test";

const API = "http://api.test";
const CLIENT_ID = "ZHikUaUM2UOqcOHtTzdPephPVMWifRPj";
const AUDIENCE = "https://api.aurum.com";
const SCOPE = "openid profile email offline_access";

const b64 = (value: unknown) => Buffer.from(JSON.stringify(value)).toString("base64url");
const now = Math.floor(Date.now() / 1000);
const jwt = `${b64({ alg: "none", typ: "JWT" })}.${b64({
	sub: "auth0|e2e",
	name: "E2E User",
	email: "e2e@example.com",
	aud: CLIENT_ID,
	iss: "https://aurum-api.eu.auth0.com/",
	iat: now,
	exp: now + 86400
})}.sig`;

const profile = { id: "u1", currency: "EUR", locale: "en-US", picture: null };

interface AssetCategory {
	id: string;
	name: string;
	type: "ASSET" | "LIABILITY";
	icon: string;
	isDefault: boolean;
}

const categories: AssetCategory[] = [
	{ id: "c1", name: "Real Estate", type: "ASSET", icon: "pi-home", isDefault: true },
	{ id: "c2", name: "Investments", type: "ASSET", icon: "pi-chart-line", isDefault: true },
	{ id: "c3", name: "Cash", type: "ASSET", icon: "pi-wallet", isDefault: true },
	{ id: "c6", name: "Mortgage", type: "LIABILITY", icon: "pi-building", isDefault: true }
];

interface Asset {
	id: string;
	name: string;
	categoryId: string;
	categoryName: string;
	categoryIcon: string | null;
	type: "ASSET" | "LIABILITY";
	originalCurrency: string;
	isFavorite: boolean;
	snapshots: unknown[];
	latestValue: number;
	latestValueBase: number;
	previousValue: number;
	initialValue: number;
	referenceDate: string;
	liabilityType: "MANUAL" | "AUTOMATIC" | null;
	paymentFrequency: "WEEKLY" | "MONTHLY" | "YEARLY" | null;
	paymentAmount: number | null;
}

interface Snapshot {
	id: string;
	assetId: string;
	assetName: string | null;
	referenceDate: string;
	amountOriginalCurrency: number;
	currency: string;
	exchangeRateToBase: number;
	amountBaseCurrency: number;
	source: "USER" | "SCHEDULER";
}

export function buildAsset(overrides: Partial<Asset> & Pick<Asset, "id" | "name">): Asset {
	const { id, name, ...rest } = overrides;
	const category = categories.find(item => item.id === rest.categoryId) ?? categories[0];
	return {
		id,
		name,
		categoryId: rest.categoryId ?? category.id,
		categoryName: overrides.categoryName ?? category.name,
		categoryIcon: category.icon,
		type: overrides.type ?? "ASSET",
		originalCurrency: "EUR",
		isFavorite: false,
		snapshots: [],
		latestValue: 0,
		latestValueBase: 0,
		previousValue: 0,
		initialValue: 0,
		referenceDate: "2026-11-01",
		liabilityType: null,
		paymentFrequency: null,
		paymentAmount: null,
		...rest
	};
}

const entries = Array.from({ length: 12 }, (_, index) => ({
	id: `e${index}`,
	month: index + 1,
	earned: 5000 + index * 100,
	spent: 4000 + index * 50
}));

const previousEntries = Array.from({ length: 12 }, (_, index) => ({
	id: `p${index}`,
	month: index + 1,
	earned: 4500 + index * 100,
	spent: 3800 + index * 50
}));

const chartLabels = [
	"DEC 24",
	"JAN 25",
	"FEB 25",
	"MAR 25",
	"APR 25",
	"MAY 25",
	"JUN 25",
	"JUL 25",
	"AUG 25",
	"SEP 25",
	"OCT 25",
	"NOV 25",
	"DEC 25",
	"JAN 26",
	"FEB 26",
	"MAR 26",
	"APR 26",
	"MAY 26",
	"JUN 26",
	"JUL 26",
	"AUG 26",
	"SEP 26",
	"OCT 26",
	"NOV 26"
];
const netWorthSeries = chartLabels.map((_, index) => 520000 + index * 8000);

const variation = {
	oneMonth: { absolute: 4200, percentage: 0.61 },
	sixMonths: { absolute: 28400, percentage: 4.2 },
	oneYear: { absolute: 62100, percentage: 9.04 }
};

export class ApiMock {
	assets: Asset[] = [
		buildAsset({
			id: "a1",
			name: "Apartment Berlin",
			categoryId: "c1",
			latestValue: 430000,
			latestValueBase: 430000,
			previousValue: 412000
		}),
		buildAsset({
			id: "a2",
			name: "Global Equity ETF",
			categoryId: "c2",
			latestValue: 128450,
			latestValueBase: 128450,
			previousValue: 119300,
			isFavorite: true
		}),
		buildAsset({
			id: "a3",
			name: "Mortgage",
			categoryId: "c6",
			type: "LIABILITY",
			latestValue: 268000,
			latestValueBase: 268000,
			previousValue: 273500,
			liabilityType: "MANUAL"
		})
	];

	cashflow = {
		year: 2026,
		entries,
		previousYearEntries: previousEntries,
		availableYears: [2025, 2026]
	};

	lastCashflowYear: number | null = null;

	snapshots: Snapshot[] = [];

	async handle(route: Route) {
		const request = route.request();
		const url = new URL(request.url());
		const path = url.pathname;
		const method = request.method();

		if (method === "OPTIONS") {
			return route.fulfill({
				status: 204,
				headers: {
					"access-control-allow-origin": "*",
					"access-control-allow-headers": "authorization, content-type",
					"access-control-allow-methods": "GET, POST, PUT, DELETE, OPTIONS"
				}
			});
		}

		if (path === "/users" && method === "GET") return this.json(route, profile);
		if (path === "/users/currency" || path === "/users/locale") {
			return route.fulfill({ status: 200, headers: { "access-control-allow-origin": "*" } });
		}
		if (path === "/users/export") return this.json(route, { assets: this.assets });

		if (path === "/analytics/summary") {
			const assetTotal = this.assets
				.filter(asset => asset.type === "ASSET")
				.reduce((sum, asset) => sum + asset.latestValueBase, 0);
			const liabilityTotal = this.assets
				.filter(asset => asset.type === "LIABILITY")
				.reduce((sum, asset) => sum + asset.latestValueBase, 0);

			return this.json(route, {
				totalNetWorth: assetTotal - liabilityTotal,
				totalGrossAssets: assetTotal,
				variations: variation,
				assetVariations: variation,
				assetAllocation: { "Real Estate": 60.1, Investments: 17.9, Mortgage: 22.0 },
				currencyImpact: 1830,
				totalLiabilities: liabilityTotal,
				debtToAssetRatio: 37.4,
				topAssets: this.assets.slice(0, 5),
				oldestSnapshotYear: 2024
			});
		}

		if (path === "/analytics/chart") {
			return this.json(route, {
				labels: chartLabels,
				totalNetWorth: netWorthSeries,
				totalAssetsOnly: netWorthSeries.map(value => value + 268000),
				favoriteAssetsValues: { "Apartment Berlin": netWorthSeries },
				favoriteAssetsTypes: { "Apartment Berlin": "ASSET" }
			});
		}

		if (path === "/analytics/projections") return this.json(route, { 1: 620500 });

		if (path === "/targets") {
			return this.json(route, [
				{
					id: "t1",
					name: "Financial independence",
					targetAmount: 1000000,
					currentAmount: 570000,
					completionPercentage: 57,
					deadline: "2035-12-31",
					isCompleted: false,
					type: "NET_WORTH",
					status: "IN_PROGRESS"
				}
			]);
		}

		if (path === "/assets" && method === "GET") return this.json(route, this.assets);
		if (path === "/assets" && method === "POST") {
			const body = await request.postDataJSON();
			const category = categories.find(item => item.id === body.categoryId) ?? categories[0];
			const initialValue = body.initialValue ?? 0;
			const asset = buildAsset({
				id: `a${this.assets.length + 1}`,
				name: body.name,
				categoryId: category.id,
				type: category.type,
				originalCurrency: body.originalCurrency ?? "EUR",
				latestValue: initialValue,
				latestValueBase: initialValue,
				isFavorite: Boolean(body.isFavorite),
				liabilityType: body.liabilityType ?? null,
				paymentFrequency: body.paymentFrequency ?? null,
				paymentAmount: body.paymentAmount ?? null
			});
			this.assets.push(asset);
			return this.json(route, asset, 200);
		}
		if (path.startsWith("/assets/") && method === "PUT") {
			const body = await request.postDataJSON();
			const id = path.split("/").pop();
			this.assets = this.assets.map(asset => (asset.id === id ? { ...asset, ...body } : asset));
			return this.json(
				route,
				this.assets.find(asset => asset.id === id)
			);
		}
		if (path.startsWith("/assets/") && method === "DELETE") {
			const id = path.split("/").pop();
			this.assets = this.assets.filter(asset => asset.id !== id);
			return route.fulfill({ status: 200, headers: { "access-control-allow-origin": "*" } });
		}
		if (path === "/categories") return this.json(route, categories);
		if (path === "/snapshots" && method === "GET") {
			const assetId = url.searchParams.get("assetId");
			const scoped = assetId
				? this.snapshots.filter(item => item.assetId === assetId)
				: this.snapshots;
			return this.json(route, scoped);
		}
		if (path === "/snapshots" && method === "POST") {
			const body = await request.postDataJSON();
			const asset = this.assets.find(item => item.id === body.assetId);
			const exchangeRateToBase = body.exchangeRateToBase ?? 1;
			const snapshot: Snapshot = {
				id: `s${this.snapshots.length + 1}`,
				assetId: body.assetId,
				assetName: asset?.name ?? null,
				referenceDate: body.referenceDate,
				amountOriginalCurrency: body.amountOriginalCurrency,
				currency: asset?.originalCurrency ?? profile.currency,
				exchangeRateToBase,
				amountBaseCurrency: body.amountOriginalCurrency * exchangeRateToBase,
				source: "USER"
			};
			this.snapshots.push(snapshot);
			this.assets = this.assets.map(item =>
				item.id === body.assetId
					? {
							...item,
							latestValue: body.amountOriginalCurrency,
							latestValueBase: snapshot.amountBaseCurrency
						}
					: item
			);
			return this.json(route, snapshot);
		}

		if (path.startsWith("/cashflows/")) {
			const year = Number(path.split("/")[2]);
			this.lastCashflowYear = year;
			if (method === "PUT") {
				const body = await request.postDataJSON();
				const month = Number(path.split("/")[3]);
				this.cashflow = {
					...this.cashflow,
					entries: this.cashflow.entries.map(entry =>
						entry.month === month ? { ...entry, ...body } : entry
					)
				};
				return this.json(route, { id: `e${month}`, month, ...body });
			}
			return this.json(route, { ...this.cashflow, year });
		}

		return this.json(route, {});
	}

	private json(route: Route, body: unknown, status = 200) {
		return route.fulfill({
			status,
			contentType: "application/json",
			headers: { "access-control-allow-origin": "*" },
			body: JSON.stringify(body)
		});
	}
}

const CONSENT_KEY = "gdpr_consent_accepted";
// The seed runs as an init script, so it would replay on every navigation and
// resurrect the session that `logout()` just cleared. Once per tab, like a real one.
const SESSION_SEEDED_KEY = "@e2e/session-seeded";

interface SetupOptions {
	signedIn: boolean;
}

export async function setupPage(page: Page, api: ApiMock, { signedIn }: SetupOptions) {
	await page.addInitScript(
		({ consentKey, seededKey, clientId, audience, scope, token, signedIn: authenticated }) => {
			localStorage.setItem(consentKey, "true");

			if (!authenticated || sessionStorage.getItem(seededKey)) return;
			sessionStorage.setItem(seededKey, "true");

			const decoded = {
				user: { name: "E2E User", email: "e2e@example.com", picture: "" },
				claims: { sub: "auth0|e2e" }
			};
			localStorage.setItem(
				`@@auth0spajs@@::${clientId}::@@user@@`,
				JSON.stringify({ id_token: token, decodedToken: decoded })
			);
			localStorage.setItem(
				`@@auth0spajs@@::${clientId}::${audience}::${scope}`,
				JSON.stringify({
					body: {
						client_id: clientId,
						access_token: "e2e-token",
						id_token: token,
						scope,
						expires_in: 86400,
						audience,
						token_type: "Bearer",
						decodedToken: decoded
					},
					expiresAt: Math.floor(Date.now() / 1000) + 86400
				})
			);
		},
		{
			consentKey: CONSENT_KEY,
			seededKey: SESSION_SEEDED_KEY,
			clientId: CLIENT_ID,
			audience: AUDIENCE,
			scope: SCOPE,
			token: jwt,
			signedIn
		}
	);

	await page.route("**/oauth/token", route =>
		route.fulfill({
			status: 200,
			contentType: "application/json",
			headers: { "access-control-allow-origin": "*" },
			body: JSON.stringify({
				access_token: "e2e-token",
				id_token: jwt,
				expires_in: 86400,
				token_type: "Bearer",
				scope: SCOPE
			})
		})
	);

	await page.route(`${API}/**`, route => api.handle(route));
}

type Fixtures = { api: ApiMock; signedIn: boolean };

export const test = base.extend<Fixtures>({
	// Opt a file or a describe block out of the seeded session with
	// `test.use({ signedIn: false })`; the API and Auth0 stubs stay in place.
	signedIn: [true, { option: true }],
	api: [
		async ({ page, signedIn }, use) => {
			const api = new ApiMock();
			await setupPage(page, api, { signedIn });
			await use(api);
		},
		{ auto: true }
	]
});

export { expect };
