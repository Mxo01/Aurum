package com.backend.aurum.domain.asset.facade;

import com.backend.aurum.domain.asset.dto.AssetCategoryDTO;
import com.backend.aurum.domain.asset.dto.CreateAssetCategoryDTO;
import com.backend.aurum.domain.asset.dto.UpdateAssetCategoryDTO;
import com.backend.aurum.domain.asset.mapper.AssetCategoryMapper;
import com.backend.aurum.domain.asset.model.AssetCategory;
import com.backend.aurum.domain.asset.service.AssetCategoryService;
import com.backend.aurum.domain.asset.validation.AssetCategoryValidationService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AssetCategoryFacade {

	private final AssetCategoryService categoryService;
	private final AssetCategoryMapper mapper;
	private final AssetCategoryValidationService validationService;

	public List<AssetCategoryDTO> getAllCategories(UUID userId) {
		return categoryService.findAll(userId).stream().map(mapper::toDto).toList();
	}

	public AssetCategoryDTO createCategory(CreateAssetCategoryDTO dto, UUID userId) {
		validationService.validate(dto);
		return persistNewCategory(dto, userId);
	}

	/**
	 * One transaction for the whole batch: every item is validated before the first write, so a
	 * later rejection leaves nothing committed and the caller sees the one curated failure.
	 */
	@Transactional
	public List<AssetCategoryDTO> bulkCreateCategories(
		List<CreateAssetCategoryDTO> dtos,
		UUID userId
	) {
		dtos.forEach(dto -> validationService.validate(dto));
		return dtos
			.stream()
			.map(dto -> persistNewCategory(dto, userId))
			.toList();
	}

	public AssetCategoryDTO updateCategory(UUID id, UpdateAssetCategoryDTO dto, UUID userId) {
		validationService.validate(dto);
		return persistUpdatedCategory(id, dto, userId);
	}

	@Transactional
	public List<AssetCategoryDTO> bulkUpdateCategories(
		List<UpdateAssetCategoryDTO> dtos,
		UUID userId
	) {
		dtos.forEach(dto -> validationService.validate(dto));
		return dtos
			.stream()
			.map(dto -> persistUpdatedCategory(dto.getId(), dto, userId))
			.toList();
	}

	public void deleteCategory(UUID id, UUID userId) {
		categoryService.delete(id, userId);
	}

	private AssetCategoryDTO persistNewCategory(CreateAssetCategoryDTO dto, UUID userId) {
		AssetCategory category = mapper.toEntity(dto, userId);
		return mapper.toDto(categoryService.save(category));
	}

	private AssetCategoryDTO persistUpdatedCategory(
		UUID id,
		UpdateAssetCategoryDTO dto,
		UUID userId
	) {
		AssetCategory categoryDetails = mapper.toEntity(dto, userId);
		AssetCategory updated = categoryService.update(id, categoryDetails, userId);
		return mapper.toDto(updated);
	}
}
