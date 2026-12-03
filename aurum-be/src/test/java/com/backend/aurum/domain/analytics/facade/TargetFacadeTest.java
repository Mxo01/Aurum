package com.backend.aurum.domain.analytics.facade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.backend.aurum.domain.analytics.dto.AnalyticsSummaryDTO;
import com.backend.aurum.domain.analytics.dto.CreateTargetDTO;
import com.backend.aurum.domain.analytics.dto.TargetDTO;
import com.backend.aurum.domain.analytics.dto.UpdateTargetDTO;
import com.backend.aurum.domain.analytics.mapper.TargetMapper;
import com.backend.aurum.domain.analytics.model.Target;
import com.backend.aurum.domain.analytics.service.AnalyticsService;
import com.backend.aurum.domain.analytics.service.TargetService;
import com.backend.aurum.domain.analytics.validation.TargetValidationService;
import com.backend.aurum.domain.shared.exception.ValidationException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.instancio.Instancio;
import org.instancio.Select;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

@ExtendWith(MockitoExtension.class)
class TargetFacadeTest {

	private static final String INVALID_ITEM_MESSAGE = "The item is invalid";

	@Mock
	private TargetService targetService;

	@Mock
	private TargetMapper mapper;

	@Mock
	private TargetValidationService validationService;

	@Mock
	private AnalyticsService analyticsService;

	@InjectMocks
	private TargetFacade testSubject;

	@Test
	void getAllTargets_mapsEachTargetWithSummaryNetWorth() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		BigDecimal mockNetWorth = BigDecimal.TEN;
		AnalyticsSummaryDTO stubbedSummary = Instancio.of(AnalyticsSummaryDTO.class)
			.set(Select.field(AnalyticsSummaryDTO::getTotalNetWorth), mockNetWorth)
			.create();
		Target mockTarget1 = Instancio.create(Target.class);
		Target mockTarget2 = Instancio.create(Target.class);
		TargetDTO stubbedDto1 = Instancio.create(TargetDTO.class);
		TargetDTO stubbedDto2 = Instancio.create(TargetDTO.class);
		when(analyticsService.getSummary(mockUserId)).thenReturn(stubbedSummary);
		when(targetService.findAll(mockUserId)).thenReturn(List.of(mockTarget1, mockTarget2));
		when(mapper.toDto(mockTarget1, mockNetWorth)).thenReturn(stubbedDto1);
		when(mapper.toDto(mockTarget2, mockNetWorth)).thenReturn(stubbedDto2);

		// WHEN
		List<TargetDTO> expectedDtos = testSubject.getAllTargets(mockUserId);

		// THEN
		assertThat(expectedDtos).containsExactly(stubbedDto1, stubbedDto2);
	}

	@Test
	void createTarget_validatesAndReturnsDto() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		BigDecimal mockNetWorth = BigDecimal.TEN;
		CreateTargetDTO mockDto = Instancio.create(CreateTargetDTO.class);
		Target mockTarget = Instancio.create(Target.class);
		Target mockSaved = Instancio.create(Target.class);
		TargetDTO stubbedDto = Instancio.create(TargetDTO.class);
		when(analyticsService.getNetWorth(mockUserId)).thenReturn(mockNetWorth);
		when(mapper.toEntity(mockDto, mockUserId)).thenReturn(mockTarget);
		when(targetService.save(mockTarget, mockNetWorth)).thenReturn(mockSaved);
		when(mapper.toDto(mockSaved, mockNetWorth)).thenReturn(stubbedDto);

		// WHEN
		TargetDTO expectedDto = testSubject.createTarget(mockDto, mockUserId);

		// THEN
		assertThat(expectedDto).isEqualTo(stubbedDto);
		verify(validationService).validate(mockDto);
	}

	@Test
	void updateTarget_validatesAndReturnsDto() {
		// GIVEN
		UUID mockId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();
		BigDecimal mockNetWorth = BigDecimal.TEN;
		UpdateTargetDTO mockDto = Instancio.create(UpdateTargetDTO.class);
		Target mockDetails = Instancio.create(Target.class);
		Target mockUpdated = Instancio.create(Target.class);
		TargetDTO stubbedDto = Instancio.create(TargetDTO.class);
		when(analyticsService.getNetWorth(mockUserId)).thenReturn(mockNetWorth);
		when(mapper.toEntity(mockDto, mockUserId)).thenReturn(mockDetails);
		when(targetService.update(mockId, mockDetails, mockUserId, mockNetWorth)).thenReturn(
			mockUpdated
		);
		when(mapper.toDto(mockUpdated, mockNetWorth)).thenReturn(stubbedDto);

		// WHEN
		TargetDTO expectedDto = testSubject.updateTarget(mockId, mockDto, mockUserId);

		// THEN
		assertThat(expectedDto).isEqualTo(stubbedDto);
		verify(validationService).validate(mockDto);
	}

	@Test
	void deleteTarget_delegatesToService() {
		// GIVEN
		UUID mockId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();

		// WHEN
		testSubject.deleteTarget(mockId, mockUserId);

		// THEN
		verify(targetService).delete(mockId, mockUserId);
	}

	@Test
	void bulkCreateTargets_rejectsTheWholeBatchBeforeTheFirstWrite_whenALaterItemIsInvalid() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		CreateTargetDTO mockDto1 = Instancio.create(CreateTargetDTO.class);
		CreateTargetDTO mockDto2 = Instancio.create(CreateTargetDTO.class);
		doNothing().when(validationService).validate(mockDto1);
		doThrow(new ValidationException(INVALID_ITEM_MESSAGE))
			.when(validationService)
			.validate(mockDto2);

		// WHEN / THEN
		assertThatThrownBy(() -> testSubject.bulkCreateTargets(List.of(mockDto1, mockDto2), mockUserId))
			.isInstanceOf(ValidationException.class)
			.hasMessage(INVALID_ITEM_MESSAGE);
		verifyNoInteractions(targetService, mapper);
	}

	@Test
	void bulkCreateTargets_validatesEachAndReturnsAllDtos() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		BigDecimal mockNetWorth = BigDecimal.TEN;
		CreateTargetDTO mockDto1 = Instancio.create(CreateTargetDTO.class);
		CreateTargetDTO mockDto2 = Instancio.create(CreateTargetDTO.class);
		Target mockTarget1 = Instancio.create(Target.class);
		Target mockTarget2 = Instancio.create(Target.class);
		Target mockSaved1 = Instancio.create(Target.class);
		Target mockSaved2 = Instancio.create(Target.class);
		TargetDTO stubbedDto1 = Instancio.create(TargetDTO.class);
		TargetDTO stubbedDto2 = Instancio.create(TargetDTO.class);
		when(analyticsService.getNetWorth(mockUserId)).thenReturn(mockNetWorth);
		when(mapper.toEntity(mockDto1, mockUserId)).thenReturn(mockTarget1);
		when(mapper.toEntity(mockDto2, mockUserId)).thenReturn(mockTarget2);
		when(targetService.save(mockTarget1, mockNetWorth)).thenReturn(mockSaved1);
		when(targetService.save(mockTarget2, mockNetWorth)).thenReturn(mockSaved2);
		when(mapper.toDto(mockSaved1, mockNetWorth)).thenReturn(stubbedDto1);
		when(mapper.toDto(mockSaved2, mockNetWorth)).thenReturn(stubbedDto2);

		// WHEN
		List<TargetDTO> expectedDtos = testSubject.bulkCreateTargets(
			List.of(mockDto1, mockDto2),
			mockUserId
		);

		// THEN
		assertThat(expectedDtos).containsExactly(stubbedDto1, stubbedDto2);
		InOrder inOrder = inOrder(validationService, targetService);
		inOrder.verify(validationService).validate(mockDto1);
		inOrder.verify(validationService).validate(mockDto2);
		inOrder.verify(targetService).save(mockTarget1, mockNetWorth);
		inOrder.verify(targetService).save(mockTarget2, mockNetWorth);
	}

	@Test
	void bulkUpdateTargets_rejectsTheWholeBatchBeforeTheFirstWrite_whenALaterItemIsInvalid() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		UpdateTargetDTO mockDto1 = Instancio.create(UpdateTargetDTO.class);
		UpdateTargetDTO mockDto2 = Instancio.create(UpdateTargetDTO.class);
		doNothing().when(validationService).validate(mockDto1);
		doThrow(new ValidationException(INVALID_ITEM_MESSAGE))
			.when(validationService)
			.validate(mockDto2);

		// WHEN / THEN
		assertThatThrownBy(() -> testSubject.bulkUpdateTargets(List.of(mockDto1, mockDto2), mockUserId))
			.isInstanceOf(ValidationException.class)
			.hasMessage(INVALID_ITEM_MESSAGE);
		verifyNoInteractions(targetService, mapper);
	}

	@Test
	void bulkUpdateTargets_validatesEachAndReturnsAllDtos() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		BigDecimal mockNetWorth = BigDecimal.TEN;
		UpdateTargetDTO mockDto1 = Instancio.create(UpdateTargetDTO.class);
		UpdateTargetDTO mockDto2 = Instancio.create(UpdateTargetDTO.class);
		Target mockDetails1 = Instancio.create(Target.class);
		Target mockDetails2 = Instancio.create(Target.class);
		Target mockUpdated1 = Instancio.create(Target.class);
		Target mockUpdated2 = Instancio.create(Target.class);
		TargetDTO stubbedDto1 = Instancio.create(TargetDTO.class);
		TargetDTO stubbedDto2 = Instancio.create(TargetDTO.class);
		when(analyticsService.getNetWorth(mockUserId)).thenReturn(mockNetWorth);
		when(mapper.toEntity(mockDto1, mockUserId)).thenReturn(mockDetails1);
		when(mapper.toEntity(mockDto2, mockUserId)).thenReturn(mockDetails2);
		when(targetService.update(mockDto1.getId(), mockDetails1, mockUserId, mockNetWorth)).thenReturn(
			mockUpdated1
		);
		when(targetService.update(mockDto2.getId(), mockDetails2, mockUserId, mockNetWorth)).thenReturn(
			mockUpdated2
		);
		when(mapper.toDto(mockUpdated1, mockNetWorth)).thenReturn(stubbedDto1);
		when(mapper.toDto(mockUpdated2, mockNetWorth)).thenReturn(stubbedDto2);

		// WHEN
		List<TargetDTO> expectedDtos = testSubject.bulkUpdateTargets(
			List.of(mockDto1, mockDto2),
			mockUserId
		);

		// THEN
		assertThat(expectedDtos).containsExactly(stubbedDto1, stubbedDto2);
		InOrder inOrder = inOrder(validationService, targetService);
		inOrder.verify(validationService).validate(mockDto1);
		inOrder.verify(validationService).validate(mockDto2);
		inOrder.verify(targetService).update(mockDto1.getId(), mockDetails1, mockUserId, mockNetWorth);
		inOrder.verify(targetService).update(mockDto2.getId(), mockDetails2, mockUserId, mockNetWorth);
	}

	@Test
	void bulkCreateTargetsAndBulkUpdateTargets_runInOneTransaction() throws NoSuchMethodException {
		// WHEN
		Method expectedCreate = TargetFacade.class.getMethod(
			"bulkCreateTargets",
			List.class,
			UUID.class
		);
		Method expectedUpdate = TargetFacade.class.getMethod(
			"bulkUpdateTargets",
			List.class,
			UUID.class
		);

		// THEN
		assertThat(expectedCreate.isAnnotationPresent(Transactional.class)).isTrue();
		assertThat(expectedUpdate.isAnnotationPresent(Transactional.class)).isTrue();
	}
}
