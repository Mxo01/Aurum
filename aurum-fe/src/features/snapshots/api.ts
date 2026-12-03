import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useApi } from "@/lib/api/api-context";
import { unwrap } from "@/lib/api/client";
import { getApiErrorMessage } from "@/lib/api/errors";
import { queryKeys } from "@/lib/api/keys";
import type { CreateSnapshotDTO } from "@/lib/api/types";

export interface MonthlySaveResult {
	savedAssetIds: string[];
	failedAssetIds: string[];
}

export function useAllSnapshots() {
	const api = useApi();

	return useQuery({
		queryKey: queryKeys.snapshotsAll,
		queryFn: async () => unwrap(await api.GET("/snapshots"))
	});
}

export function useSaveMonthlySnapshots() {
	const api = useApi();
	const queryClient = useQueryClient();

	return useMutation<MonthlySaveResult, Error, CreateSnapshotDTO[]>({
		mutationFn: async bodies => {
			const results = await Promise.allSettled(
				bodies.map(async body => unwrap(await api.POST("/snapshots", { body })))
			);

			const savedAssetIds: string[] = [];
			const failedAssetIds: string[] = [];

			results.forEach((result, index) => {
				const assetId = bodies[index]?.assetId;
				if (!assetId) return;
				if (result.status === "fulfilled") savedAssetIds.push(assetId);
				else failedAssetIds.push(assetId);
			});

			return { savedAssetIds, failedAssetIds };
		},
		onSettled: () => {
			void queryClient.invalidateQueries({ queryKey: queryKeys.assets });
			void queryClient.invalidateQueries({ queryKey: queryKeys.snapshotsAll });
			void queryClient.invalidateQueries({ queryKey: ["snapshots"] });
			void queryClient.invalidateQueries({ queryKey: ["analytics"] });
		}
	});
}

export function useSnapshots(assetId: string | null) {
	const api = useApi();

	return useQuery({
		queryKey: queryKeys.snapshots(assetId ?? ""),
		queryFn: async () =>
			unwrap(await api.GET("/snapshots", { params: { query: { assetId: assetId! } } })),
		enabled: Boolean(assetId)
	});
}

export function useCreateSnapshot() {
	const api = useApi();
	const queryClient = useQueryClient();

	return useMutation({
		mutationFn: async (body: CreateSnapshotDTO) => unwrap(await api.POST("/snapshots", { body })),
		onSuccess: (_data, variables) => {
			if (variables.assetId) {
				void queryClient.invalidateQueries({ queryKey: queryKeys.snapshots(variables.assetId) });
			}
			void queryClient.invalidateQueries({ queryKey: queryKeys.assets });
			void queryClient.invalidateQueries({ queryKey: ["analytics"] });
			toast.success("Snapshot saved");
		},
		onError: error => toast.error(getApiErrorMessage(error, "Could not save the snapshot"))
	});
}

export function useDeleteSnapshots() {
	const api = useApi();
	const queryClient = useQueryClient();

	return useMutation({
		mutationFn: async ({ assetId, ids }: { assetId: string; ids: string[] }) =>
			unwrap(
				await api.DELETE("/snapshots/bulk", {
					params: { query: { assetId } },
					body: ids
				})
			),
		onSuccess: (_data, variables) => {
			void queryClient.invalidateQueries({ queryKey: queryKeys.snapshots(variables.assetId) });
			void queryClient.invalidateQueries({ queryKey: queryKeys.assets });
			void queryClient.invalidateQueries({ queryKey: ["analytics"] });
			toast.success("Snapshots deleted");
		},
		onError: error => toast.error(getApiErrorMessage(error, "Could not delete the snapshots"))
	});
}
