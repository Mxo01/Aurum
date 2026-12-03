import { ChevronLeft, ChevronRight, TriangleAlert, Wallet } from "lucide-react";
import { useEffect, useMemo, useRef, useState } from "react";
import { toast } from "sonner";
import { EmptyState } from "@/components/app/empty-state";
import { CategoryIcon } from "@/components/app/category-icon";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
	Sheet,
	SheetContent,
	SheetDescription,
	SheetHeader,
	SheetTitle
} from "@/components/ui/sheet";
import { Skeleton } from "@/components/ui/skeleton";
import type { AssetDTO, SnapshotDTO } from "@/lib/api/types";
import { formatCurrency } from "@/lib/format/money";
import { usePreferences } from "@/lib/format/use-preferences";
import { MESSAGE, decimalError } from "@/lib/validation";
import { useAllSnapshots, useSaveMonthlySnapshots } from "./api";
import {
	changedEntries,
	currentMonth,
	monthLabel,
	monthStart,
	pendingRows,
	recordedSnapshot,
	shiftMonth,
	type MonthKey
} from "./monthly";

const EMPTY_PLACEHOLDER = "0";

interface MonthlyUpdateSheetProps {
	open: boolean;
	onOpenChange: (open: boolean) => void;
	assets: AssetDTO[];
}

interface AssetGroup {
	name: string;
	icon: string | null;
	assets: AssetDTO[];
}

function groupAssets(assets: AssetDTO[]): AssetGroup[] {
	const groups = new Map<string, AssetGroup>();

	for (const asset of [...assets].sort((a, b) => a.name.localeCompare(b.name))) {
		const group = groups.get(asset.categoryName) ?? {
			name: asset.categoryName,
			icon: asset.categoryIcon,
			assets: []
		};
		group.assets.push(asset);
		groups.set(asset.categoryName, group);
	}

	return [...groups.values()].sort((a, b) => a.name.localeCompare(b.name));
}

function recordedValue(snapshots: SnapshotDTO[], assetId: string, month: MonthKey): string {
	const recorded = recordedSnapshot(snapshots, assetId, month);
	return recorded ? String(recorded.amountOriginalCurrency) : "";
}

export function MonthlyUpdateSheet({ open, onOpenChange, assets }: MonthlyUpdateSheetProps) {
	return (
		<Sheet
			open={open}
			onOpenChange={onOpenChange}
		>
			<SheetContent className="sm:max-w-2xl">
				{open ? (
					<MonthlyUpdateBody
						assets={assets}
						onOpenChange={onOpenChange}
					/>
				) : null}
			</SheetContent>
		</Sheet>
	);
}

function MonthlyUpdateBody({
	assets,
	onOpenChange
}: {
	assets: AssetDTO[];
	onOpenChange: (open: boolean) => void;
}) {
	const { locale, isPrivacy } = usePreferences();
	const snapshots = useAllSnapshots();
	const saveMonthly = useSaveMonthlySnapshots();

	const [month, setMonth] = useState<MonthKey>(() => currentMonth(new Date()));
	const [values, setValues] = useState<Record<string, string>>({});
	const [errors, setErrors] = useState<Record<string, string>>({});
	const listRef = useRef<HTMLDivElement>(null);

	const editableAssets = useMemo(
		() => assets.filter(asset => asset.liabilityType !== "AUTOMATIC"),
		[assets]
	);
	const groups = useMemo(() => groupAssets(editableAssets), [editableAssets]);
	const editableRows = useMemo(() => groups.flatMap(group => group.assets), [groups]);

	const loadedSnapshots = snapshots.data;
	const snapshotData = loadedSnapshots ?? [];
	const monthName = monthLabel(month);
	const today = new Date();
	const canGoNext = monthStart(month) < monthStart(currentMonth(today));

	// An untouched row shows its recorded value for the month; only real edits live in `values`.
	const valueFor = (assetId: string) =>
		values[assetId] ?? recordedValue(snapshotData, assetId, month);

	const focusAsset = (assetId: string) => {
		listRef.current?.querySelector<HTMLInputElement>(`#monthly-value-${assetId}`)?.focus();
	};

	const save = () => {
		if (saveMonthly.isPending || !loadedSnapshots) return;

		const nextErrors: Record<string, string> = {};
		let firstInvalid: string | null = null;
		const submitted: Record<string, string> = {};

		for (const row of editableRows) {
			const raw = valueFor(row.id);
			submitted[row.id] = raw;
			if (raw.trim() === "") continue;

			const message = decimalError(raw, { min: 0, minMessage: MESSAGE.amountNotNegative });
			if (!message) continue;

			nextErrors[row.id] = message;
			if (!firstInvalid) firstInvalid = row.id;
		}

		setErrors(nextErrors);
		if (firstInvalid) {
			focusAsset(firstInvalid);
			return;
		}

		const entries = changedEntries(editableRows, submitted, loadedSnapshots, month, today);
		if (entries.length === 0) return;

		saveMonthly.mutate(entries, {
			onSuccess: result => {
				if (result.failedAssetIds.length === 0) {
					toast.success(`${monthName} updated`);
					onOpenChange(false);
					return;
				}

				const keptValues = Object.fromEntries(
					Object.entries(submitted).filter(([assetId]) => result.failedAssetIds.includes(assetId))
				);

				setValues(keptValues);
				setErrors({});
				toast.error(
					`Saved ${result.savedAssetIds.length} of ${entries.length}; ${result.failedAssetIds.length} failed`
				);
			}
		});
	};

	const saveHandler = useRef(save);

	useEffect(() => {
		saveHandler.current = save;
	});

	// The sheet body owns the shortcut while mounted, so Cmd/Ctrl+Enter saves from any
	// control in it; plain Enter stays with the focused value input.
	useEffect(() => {
		const onKeyDown = (event: KeyboardEvent) => {
			if (event.key !== "Enter" || !(event.metaKey || event.ctrlKey)) return;
			event.preventDefault();
			saveHandler.current();
		};

		window.addEventListener("keydown", onKeyDown);
		return () => window.removeEventListener("keydown", onKeyDown);
	}, []);

	const header = (
		<SheetHeader>
			<SheetTitle>{`Update ${monthName}`}</SheetTitle>
			<SheetDescription>
				Values are recorded for the selected month. Enter only what changed; unchanged assets keep
				their last value.
			</SheetDescription>
		</SheetHeader>
	);

	if (editableAssets.length === 0) {
		return (
			<>
				{header}
				<EmptyState
					icon={<Wallet className="size-7" />}
					title="No assets to update"
					description="Only manual assets can be updated here."
				/>
			</>
		);
	}

	if (snapshots.isError) {
		return (
			<>
				{header}
				<EmptyState
					icon={<TriangleAlert className="size-7" />}
					title="Could not load snapshots"
					description="The monthly values need the existing snapshots to compare against."
					action={
						<Button
							variant="outline"
							size="sm"
							onClick={() => void snapshots.refetch()}
						>
							Try again
						</Button>
					}
				/>
			</>
		);
	}

	if (!loadedSnapshots) {
		return (
			<>
				{header}
				<div className="flex flex-col gap-3">
					<Skeleton className="h-8 w-full" />
					<Skeleton className="h-8 w-full" />
					<Skeleton className="h-32 w-full" />
				</div>
			</>
		);
	}

	const pendingCount = pendingRows(editableRows, values, loadedSnapshots, month).length;

	const goToMonth = (next: MonthKey) => {
		setMonth(next);
		setValues({});
		setErrors({});
	};

	const focusNext = (assetId: string) => {
		const index = editableRows.findIndex(row => row.id === assetId);
		const nextId = editableRows[index + 1]?.id;
		if (nextId) focusAsset(nextId);
	};

	return (
		<>
			{header}

			<div className="flex items-center justify-between gap-2">
				<Button
					variant="ghost"
					size="icon-sm"
					aria-label="Previous month"
					onClick={() => goToMonth(shiftMonth(month, -1))}
				>
					<ChevronLeft />
				</Button>
				<span className="truncate text-sm font-medium">{monthName}</span>
				<Button
					variant="ghost"
					size="icon-sm"
					aria-label="Next month"
					disabled={!canGoNext}
					onClick={() => goToMonth(shiftMonth(month, 1))}
				>
					<ChevronRight />
				</Button>
			</div>

			<div
				ref={listRef}
				className="min-h-0 flex-1 overflow-y-auto overscroll-contain px-2 py-1"
			>
				<div className="flex flex-col gap-6">
					{groups.map(group => (
						<section
							key={group.name}
							className="flex flex-col gap-1.5"
						>
							<div className="bg-muted/30 flex items-center justify-between gap-2 rounded-lg px-2 py-1.5">
								<div className="flex min-w-0 items-center gap-2">
									<CategoryIcon name={group.icon} />
									<h3 className="truncate text-sm font-semibold">{group.name}</h3>
								</div>
								<Badge variant="outline">{group.assets.length}</Badge>
							</div>

							<div className="divide-border/60 flex flex-col divide-y">
								{group.assets.map(asset => {
									const recorded = recordedSnapshot(loadedSnapshots, asset.id, month);
									const error = errors[asset.id];

									return (
										<div
											key={asset.id}
											className="flex flex-col gap-2 py-2 sm:flex-row sm:items-start sm:justify-between sm:gap-3"
										>
											<div className="min-w-0 flex-1">
												<div className="flex flex-wrap items-center gap-1.5">
													<span className="truncate text-sm font-medium">{asset.name}</span>
													<Badge variant="outline">{asset.originalCurrency}</Badge>
													{recorded ? <Badge variant="success">Recorded</Badge> : null}
												</div>
												<p className="text-muted-foreground mt-0.5 text-xs">
													{asset.latestValue === null
														? "No value yet"
														: `Last value: ${formatCurrency(asset.latestValue, {
																currency: asset.latestValueCurrency ?? asset.originalCurrency,
																locale,
																privacy: isPrivacy,
																digits: 2
															})}`}
												</p>
											</div>

											<div className="flex flex-col gap-1 sm:w-40">
												<Input
													id={`monthly-value-${asset.id}`}
													type="text"
													inputMode="decimal"
													value={valueFor(asset.id)}
													placeholder={
														asset.latestValue === null
															? EMPTY_PLACEHOLDER
															: String(asset.latestValue)
													}
													aria-label={`${asset.name} value for ${monthName}`}
													aria-invalid={error ? true : undefined}
													onChange={event => {
														const raw = event.target.value;
														setValues(currentValues => ({
															...currentValues,
															[asset.id]: raw
														}));
														setErrors(currentErrors => {
															if (!currentErrors[asset.id]) return currentErrors;
															const next = { ...currentErrors };
															delete next[asset.id];
															return next;
														});
													}}
													onKeyDown={event => {
														if (event.key !== "Enter") return;
														if (event.metaKey || event.ctrlKey) return;
														event.preventDefault();
														focusNext(asset.id);
													}}
												/>
												{error ? (
													<p
														role="alert"
														className="text-danger text-xs"
													>
														{error}
													</p>
												) : null}
											</div>
										</div>
									);
								})}
							</div>
						</section>
					))}
				</div>
			</div>

			<div className="border-border flex flex-col gap-2 border-t pt-3 sm:flex-row sm:items-center sm:justify-between">
				<p className="text-muted-foreground text-xs">
					{pendingCount === 1 ? "1 value to save" : `${pendingCount} values to save`}
				</p>
				<Button
					onClick={save}
					disabled={pendingCount === 0 || saveMonthly.isPending}
				>
					{pendingCount === 1 ? "Save 1 value" : `Save ${pendingCount} values`}
				</Button>
			</div>
		</>
	);
}
