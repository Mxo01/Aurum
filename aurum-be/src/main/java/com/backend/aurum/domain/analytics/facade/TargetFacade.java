package com.backend.aurum.domain.analytics.facade;

import com.backend.aurum.domain.analytics.dto.CreateTargetDTO;
import com.backend.aurum.domain.analytics.dto.TargetDTO;
import com.backend.aurum.domain.analytics.dto.UpdateTargetDTO;
import com.backend.aurum.domain.analytics.mapper.TargetMapper;
import com.backend.aurum.domain.analytics.model.Target;
import com.backend.aurum.domain.analytics.service.AnalyticsService;
import com.backend.aurum.domain.analytics.service.TargetService;
import com.backend.aurum.domain.analytics.validation.TargetValidationService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TargetFacade {

	private final TargetService targetService;
	private final TargetMapper mapper;
	private final TargetValidationService validationService;
	private final AnalyticsService analyticsService;

	public List<TargetDTO> getAllTargets(UUID userId) {
		BigDecimal netWorth = analyticsService.getSummary(userId).getTotalNetWorth();
		return targetService
			.findAll(userId)
			.stream()
			.map(t -> mapper.toDto(t, netWorth))
			.toList();
	}

	public TargetDTO createTarget(CreateTargetDTO dto, UUID userId) {
		validationService.validate(dto);
		return persistNewTarget(dto, userId, analyticsService.getNetWorth(userId));
	}

	public TargetDTO updateTarget(UUID id, UpdateTargetDTO dto, UUID userId) {
		validationService.validate(dto);
		return persistUpdatedTarget(id, dto, userId, analyticsService.getNetWorth(userId));
	}

	/**
	 * One transaction for the whole batch: every item is validated before the first write, so a
	 * later rejection leaves nothing committed and the caller sees the one curated failure.
	 */
	@Transactional
	public List<TargetDTO> bulkCreateTargets(List<CreateTargetDTO> dtos, UUID userId) {
		dtos.forEach(dto -> validationService.validate(dto));
		BigDecimal netWorth = analyticsService.getNetWorth(userId);
		return dtos
			.stream()
			.map(dto -> persistNewTarget(dto, userId, netWorth))
			.toList();
	}

	@Transactional
	public List<TargetDTO> bulkUpdateTargets(List<UpdateTargetDTO> dtos, UUID userId) {
		dtos.forEach(dto -> validationService.validate(dto));
		BigDecimal netWorth = analyticsService.getNetWorth(userId);
		return dtos
			.stream()
			.map(dto -> persistUpdatedTarget(dto.getId(), dto, userId, netWorth))
			.toList();
	}

	public void deleteTarget(UUID id, UUID userId) {
		targetService.delete(id, userId);
	}

	private TargetDTO persistNewTarget(CreateTargetDTO dto, UUID userId, BigDecimal netWorth) {
		Target target = mapper.toEntity(dto, userId);
		Target saved = targetService.save(target, netWorth);
		return mapper.toDto(saved, netWorth);
	}

	private TargetDTO persistUpdatedTarget(
		UUID id,
		UpdateTargetDTO dto,
		UUID userId,
		BigDecimal netWorth
	) {
		Target targetDetails = mapper.toEntity(dto, userId);
		Target updated = targetService.update(id, targetDetails, userId, netWorth);
		return mapper.toDto(updated, netWorth);
	}
}
