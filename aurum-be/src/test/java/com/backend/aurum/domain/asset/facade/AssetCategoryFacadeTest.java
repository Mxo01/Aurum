package com.backend.aurum.domain.asset.facade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.backend.aurum.domain.asset.dto.AssetCategoryDTO;
import com.backend.aurum.domain.asset.dto.CreateAssetCategoryDTO;
import com.backend.aurum.domain.asset.dto.UpdateAssetCategoryDTO;
import com.backend.aurum.domain.asset.mapper.AssetCategoryMapper;
import com.backend.aurum.domain.asset.model.AssetCategory;
import com.backend.aurum.domain.asset.service.AssetCategoryService;
import com.backend.aurum.domain.asset.validation.AssetCategoryValidationService;
import com.backend.aurum.domain.shared.exception.ValidationException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import org.instancio.Instancio;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class AssetCategoryFacadeTest {

	private static final String INVALID_ITEM_MESSAGE = "The item is invalid";

	@Mock
	private AssetCategoryService categoryService;

	@Mock
	private AssetCategoryMapper mapper;

	@Mock
	private AssetCategoryValidationService validationService;

	@InjectMocks
	private AssetCategoryFacade testSubject;

	@Test
	void getAllCategories_returnsMappedDtos() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		List<AssetCategory> stubbedCategories = Instancio.ofList(AssetCategory.class).size(2).create();
		List<AssetCategoryDTO> stubbedDtos = Instancio.ofList(AssetCategoryDTO.class).size(2).create();
		when(categoryService.findAll(mockUserId)).thenReturn(stubbedCategories);
		when(mapper.toDto(stubbedCategories.get(0))).thenReturn(stubbedDtos.get(0));
		when(mapper.toDto(stubbedCategories.get(1))).thenReturn(stubbedDtos.get(1));

		// WHEN
		List<AssetCategoryDTO> expectedDtos = testSubject.getAllCategories(mockUserId);

		// THEN
		assertThat(expectedDtos).isEqualTo(stubbedDtos);
	}

	@Test
	void createCategory_validatesAndReturnsDto() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		CreateAssetCategoryDTO mockDto = Instancio.create(CreateAssetCategoryDTO.class);
		AssetCategory mockCategory = Instancio.create(AssetCategory.class);
		AssetCategory mockSaved = Instancio.create(AssetCategory.class);
		AssetCategoryDTO stubbedDto = Instancio.create(AssetCategoryDTO.class);
		when(mapper.toEntity(mockDto, mockUserId)).thenReturn(mockCategory);
		when(categoryService.save(mockCategory)).thenReturn(mockSaved);
		when(mapper.toDto(mockSaved)).thenReturn(stubbedDto);

		// WHEN
		AssetCategoryDTO expectedDto = testSubject.createCategory(mockDto, mockUserId);

		// THEN
		assertThat(expectedDto).isEqualTo(stubbedDto);
		verify(validationService).validate(mockDto);
	}

	@Test
	void updateCategory_validatesAndReturnsDto() {
		// GIVEN
		UUID mockId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();
		UpdateAssetCategoryDTO mockDto = Instancio.create(UpdateAssetCategoryDTO.class);
		AssetCategory mockDetails = Instancio.create(AssetCategory.class);
		AssetCategory mockUpdated = Instancio.create(AssetCategory.class);
		AssetCategoryDTO stubbedDto = Instancio.create(AssetCategoryDTO.class);
		when(mapper.toEntity(mockDto, mockUserId)).thenReturn(mockDetails);
		when(categoryService.update(mockId, mockDetails, mockUserId)).thenReturn(mockUpdated);
		when(mapper.toDto(mockUpdated)).thenReturn(stubbedDto);

		// WHEN
		AssetCategoryDTO expectedDto = testSubject.updateCategory(mockId, mockDto, mockUserId);

		// THEN
		assertThat(expectedDto).isEqualTo(stubbedDto);
		verify(validationService).validate(mockDto);
	}

	@Test
	void deleteCategory_delegatesToService() {
		// GIVEN
		UUID mockId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();

		// WHEN
		testSubject.deleteCategory(mockId, mockUserId);

		// THEN
		verify(categoryService).delete(mockId, mockUserId);
	}

	@Test
	void bulkCreateCategories_rejectsTheWholeBatchBeforeTheFirstWrite_whenALaterItemIsInvalid() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		CreateAssetCategoryDTO mockDto1 = Instancio.create(CreateAssetCategoryDTO.class);
		CreateAssetCategoryDTO mockDto2 = Instancio.create(CreateAssetCategoryDTO.class);
		doNothing().when(validationService).validate(mockDto1);
		doThrow(new ValidationException(INVALID_ITEM_MESSAGE))
			.when(validationService)
			.validate(mockDto2);

		// WHEN / THEN
		assertThatThrownBy(() ->
			testSubject.bulkCreateCategories(List.of(mockDto1, mockDto2), mockUserId)
		)
			.isInstanceOf(ValidationException.class)
			.hasMessage(INVALID_ITEM_MESSAGE);
		verifyNoInteractions(categoryService, mapper);
	}

	@Test
	void bulkCreateCategories_validatesEveryItemBeforeTheFirstWrite() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		CreateAssetCategoryDTO mockDto1 = Instancio.create(CreateAssetCategoryDTO.class);
		CreateAssetCategoryDTO mockDto2 = Instancio.create(CreateAssetCategoryDTO.class);
		AssetCategory mockCategory1 = Instancio.create(AssetCategory.class);
		AssetCategory mockCategory2 = Instancio.create(AssetCategory.class);
		AssetCategory mockSaved1 = Instancio.create(AssetCategory.class);
		AssetCategory mockSaved2 = Instancio.create(AssetCategory.class);
		AssetCategoryDTO stubbedDto1 = Instancio.create(AssetCategoryDTO.class);
		AssetCategoryDTO stubbedDto2 = Instancio.create(AssetCategoryDTO.class);
		when(mapper.toEntity(mockDto1, mockUserId)).thenReturn(mockCategory1);
		when(mapper.toEntity(mockDto2, mockUserId)).thenReturn(mockCategory2);
		when(categoryService.save(mockCategory1)).thenReturn(mockSaved1);
		when(categoryService.save(mockCategory2)).thenReturn(mockSaved2);
		when(mapper.toDto(mockSaved1)).thenReturn(stubbedDto1);
		when(mapper.toDto(mockSaved2)).thenReturn(stubbedDto2);

		// WHEN
		List<AssetCategoryDTO> expectedDtos = testSubject.bulkCreateCategories(
			List.of(mockDto1, mockDto2),
			mockUserId
		);

		// THEN
		assertThat(expectedDtos).containsExactly(stubbedDto1, stubbedDto2);
		InOrder inOrder = inOrder(validationService, categoryService);
		inOrder.verify(validationService).validate(mockDto1);
		inOrder.verify(validationService).validate(mockDto2);
		inOrder.verify(categoryService).save(mockCategory1);
		inOrder.verify(categoryService).save(mockCategory2);
	}

	@Test
	void bulkUpdateCategories_rejectsTheWholeBatchBeforeTheFirstWrite_whenALaterItemIsInvalid() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		UpdateAssetCategoryDTO mockDto1 = Instancio.create(UpdateAssetCategoryDTO.class);
		UpdateAssetCategoryDTO mockDto2 = Instancio.create(UpdateAssetCategoryDTO.class);
		doNothing().when(validationService).validate(mockDto1);
		doThrow(new ValidationException(INVALID_ITEM_MESSAGE))
			.when(validationService)
			.validate(mockDto2);

		// WHEN / THEN
		assertThatThrownBy(() ->
			testSubject.bulkUpdateCategories(List.of(mockDto1, mockDto2), mockUserId)
		)
			.isInstanceOf(ValidationException.class)
			.hasMessage(INVALID_ITEM_MESSAGE);
		verifyNoInteractions(categoryService, mapper);
	}

	@Test
	void bulkUpdateCategories_validatesEveryItemBeforeTheFirstWrite() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		UpdateAssetCategoryDTO mockDto1 = Instancio.create(UpdateAssetCategoryDTO.class);
		UpdateAssetCategoryDTO mockDto2 = Instancio.create(UpdateAssetCategoryDTO.class);
		AssetCategory mockDetails1 = Instancio.create(AssetCategory.class);
		AssetCategory mockDetails2 = Instancio.create(AssetCategory.class);
		AssetCategory mockUpdated1 = Instancio.create(AssetCategory.class);
		AssetCategory mockUpdated2 = Instancio.create(AssetCategory.class);
		AssetCategoryDTO stubbedDto1 = Instancio.create(AssetCategoryDTO.class);
		AssetCategoryDTO stubbedDto2 = Instancio.create(AssetCategoryDTO.class);
		when(mapper.toEntity(mockDto1, mockUserId)).thenReturn(mockDetails1);
		when(mapper.toEntity(mockDto2, mockUserId)).thenReturn(mockDetails2);
		when(categoryService.update(mockDto1.getId(), mockDetails1, mockUserId)).thenReturn(
			mockUpdated1
		);
		when(categoryService.update(mockDto2.getId(), mockDetails2, mockUserId)).thenReturn(
			mockUpdated2
		);
		when(mapper.toDto(mockUpdated1)).thenReturn(stubbedDto1);
		when(mapper.toDto(mockUpdated2)).thenReturn(stubbedDto2);

		// WHEN
		List<AssetCategoryDTO> expectedDtos = testSubject.bulkUpdateCategories(
			List.of(mockDto1, mockDto2),
			mockUserId
		);

		// THEN
		assertThat(expectedDtos).containsExactly(stubbedDto1, stubbedDto2);
		InOrder inOrder = inOrder(validationService, categoryService);
		inOrder.verify(validationService).validate(mockDto1);
		inOrder.verify(validationService).validate(mockDto2);
		inOrder.verify(categoryService).update(mockDto1.getId(), mockDetails1, mockUserId);
		inOrder.verify(categoryService).update(mockDto2.getId(), mockDetails2, mockUserId);
	}

	@Test
	void bulkCreateCategoriesAndBulkUpdateCategories_runInOneTransaction()
		throws NoSuchMethodException {
		// WHEN
		Method expectedCreate = AssetCategoryFacade.class.getMethod(
			"bulkCreateCategories",
			List.class,
			UUID.class
		);
		Method expectedUpdate = AssetCategoryFacade.class.getMethod(
			"bulkUpdateCategories",
			List.class,
			UUID.class
		);

		// THEN
		assertThat(expectedCreate.isAnnotationPresent(Transactional.class)).isTrue();
		assertThat(expectedUpdate.isAnnotationPresent(Transactional.class)).isTrue();
	}
}
