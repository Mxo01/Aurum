package com.backend.aurum.domain.asset.facade;

import com.backend.aurum.domain.asset.dto.AssetDTO;
import com.backend.aurum.domain.asset.dto.CreateAssetDTO;
import com.backend.aurum.domain.asset.dto.UpdateAssetDTO;
import com.backend.aurum.domain.asset.mapper.AssetMapper;
import com.backend.aurum.domain.asset.model.Asset;
import com.backend.aurum.domain.asset.model.AssetUpdate;
import com.backend.aurum.domain.asset.model.Snapshot;
import com.backend.aurum.domain.asset.repository.SnapshotRepository;
import com.backend.aurum.domain.asset.service.AssetService;
import com.backend.aurum.domain.asset.validation.AssetValidationService;
import com.backend.aurum.domain.shared.currency.CurrencyConversionService;
import com.backend.aurum.domain.shared.currency.RateBook;
import com.backend.aurum.domain.shared.exception.NotFoundException;
import com.backend.aurum.domain.user.enums.Currency;
import com.backend.aurum.domain.user.model.User;
import com.backend.aurum.domain.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AssetFacade {

	private final AssetService assetService;
	private final AssetMapper mapper;
	private final AssetValidationService validationService;
	private final SnapshotRepository snapshotRepository;
	private final UserRepository userRepository;
	private final CurrencyConversionService conversionService;
	private final Clock clock;

	public List<AssetDTO> getAllAssets(UUID userId) {
		List<Asset> assets = assetService.findAll(userId);
		if (assets.isEmpty()) return List.of();

		Map<UUID, List<Snapshot>> latestTwoByAsset = latestSnapshotsByAsset(userId);
		LocalDate today = LocalDate.now(clock);
		RateBook book = conversionService.book(
			currencyOf(userId),
			currenciesOf(latestTwoByAsset.values().stream().flatMap(List::stream).toList()),
			List.of(today)
		);

		return assets
			.stream()
			.map(a ->
				mapper.toDtoLight(a, latestTwoByAsset.getOrDefault(a.getId(), List.of()), book, today)
			)
			.toList();
	}

	public AssetDTO getAsset(UUID assetId, UUID userId) {
		Asset asset = assetService.findById(assetId, userId);
		return mapper.toDto(asset, bookFor(userId, List.of(asset)));
	}

	public AssetDTO createAsset(CreateAssetDTO dto, UUID userId) {
		validationService.validate(dto);
		return persistNewAsset(dto, userId);
	}

	/**
	 * One transaction for the whole batch: every item is validated before the first write, so a
	 * later rejection leaves nothing committed and the caller sees the one curated failure.
	 */
	@Transactional
	public List<AssetDTO> bulkCreateAssets(List<CreateAssetDTO> dtos, UUID userId) {
		dtos.forEach(dto -> validationService.validate(dto));
		return dtos
			.stream()
			.map(dto -> persistNewAsset(dto, userId))
			.toList();
	}

	public AssetDTO updateAsset(UUID id, UpdateAssetDTO dto, UUID userId) {
		validationService.validate(dto);
		return persistUpdatedAsset(id, dto, userId);
	}

	@Transactional
	public List<AssetDTO> bulkUpdateAssets(List<UpdateAssetDTO> dtos, UUID userId) {
		dtos.forEach(dto -> validationService.validate(dto));
		return dtos
			.stream()
			.map(dto -> persistUpdatedAsset(dto.getId(), dto, userId))
			.toList();
	}

	public AssetDTO updateAssetLight(UUID id, UpdateAssetDTO dto, UUID userId) {
		validationService.validate(dto);
		AssetUpdate update = mapper.toUpdate(dto, userId);
		Asset updated = assetService.update(id, update, userId);
		List<Snapshot> latestTwo = snapshotRepository.findTop2ByAssetIdOrderByReferenceDateDescIdAsc(
			id
		);
		LocalDate today = LocalDate.now(clock);
		RateBook book = conversionService.book(
			currencyOf(userId),
			currenciesOf(latestTwo),
			List.of(today)
		);
		return mapper.toDtoLight(updated, latestTwo, book, today);
	}

	public void deleteAsset(UUID id, UUID userId) {
		assetService.delete(id, userId);
	}

	private AssetDTO persistNewAsset(CreateAssetDTO dto, UUID userId) {
		Asset asset = mapper.toEntity(dto, userId);
		Asset saved = assetService.save(asset, dto.getInitialValue(), dto.getReferenceDate());
		return mapper.toDto(saved, bookFor(userId, List.of(saved)));
	}

	private AssetDTO persistUpdatedAsset(UUID id, UpdateAssetDTO dto, UUID userId) {
		AssetUpdate update = mapper.toUpdate(dto, userId);
		Asset updated = assetService.update(id, update, userId);
		return mapper.toDto(updated, bookFor(userId, List.of(updated)));
	}

	private Map<UUID, List<Snapshot>> latestSnapshotsByAsset(UUID userId) {
		return snapshotRepository
			.findByAssetUserIdOrderByReferenceDateDesc(userId)
			.stream()
			.collect(Collectors.groupingBy(s -> s.getAsset().getId()))
			.entrySet()
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().stream().limit(2).toList()));
	}

	private RateBook bookFor(UUID userId, List<Asset> assets) {
		List<Snapshot> snapshots = assets
			.stream()
			.flatMap(a -> a.getSnapshots() == null ? Stream.empty() : a.getSnapshots().stream())
			.toList();
		return conversionService.book(
			currencyOf(userId),
			currenciesOf(snapshots),
			snapshots.stream().map(Snapshot::getReferenceDate).toList()
		);
	}

	/**
	 * The book must hold a rate for every currency the response converts from, and that is the
	 * currency each snapshot was written in: an asset whose currency changed since does not
	 * describe its own history.
	 */
	private List<Currency> currenciesOf(List<Snapshot> snapshots) {
		return snapshots
			.stream()
			.map(Snapshot::resolveCurrency)
			.filter(Objects::nonNull)
			.distinct()
			.toList();
	}

	private Currency currencyOf(UUID userId) {
		User user = userRepository
			.findById(Objects.requireNonNull(userId))
			.orElseThrow(() -> new NotFoundException("User not found"));
		return user.getCurrency();
	}
}
