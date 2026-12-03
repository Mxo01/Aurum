package com.backend.aurum.domain.cashflow.facade;

import com.backend.aurum.domain.cashflow.dto.CashFlowEntryDTO;
import com.backend.aurum.domain.cashflow.dto.CashFlowYearDTO;
import com.backend.aurum.domain.cashflow.dto.UpdateCashFlowEntryDTO;
import com.backend.aurum.domain.cashflow.mapper.CashFlowMapper;
import com.backend.aurum.domain.cashflow.model.CashFlow;
import com.backend.aurum.domain.cashflow.service.CashFlowService;
import com.backend.aurum.domain.cashflow.validation.CashFlowValidationService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CashFlowFacade {

	private final CashFlowService cashFlowService;
	private final CashFlowMapper mapper;
	private final CashFlowValidationService validationService;

	public CashFlowYearDTO getYear(UUID userId, Integer year) {
		List<CashFlow> entries = cashFlowService.getEntriesForYear(userId, year);
		List<CashFlow> prevEntries = cashFlowService.getEntriesForYear(userId, year - 1);
		List<Integer> availableYears = cashFlowService.getAvailableYears(userId);

		List<CashFlowEntryDTO> previousYearEntries = prevEntries.isEmpty()
			? null
			: mapper.toFullYearGrid(prevEntries);

		return CashFlowYearDTO.builder()
			.year(year)
			.entries(mapper.toFullYearGrid(entries))
			.previousYearEntries(previousYearEntries)
			.availableYears(availableYears)
			.build();
	}

	public CashFlowEntryDTO updateEntry(
		UUID userId,
		Integer year,
		Integer month,
		UpdateCashFlowEntryDTO dto
	) {
		validationService.validate(year, month, dto);
		return upsert(userId, year, month, dto);
	}

	/**
	 * One transaction for the whole batch: every row is validated before the first write, so a
	 * later rejection leaves nothing committed and the caller sees the one curated failure.
	 */
	@Transactional
	public List<CashFlowEntryDTO> bulkUpdateEntries(
		UUID userId,
		Integer year,
		List<CashFlowEntryDTO> entries
	) {
		List<MonthEntry> rows = entries
			.stream()
			.map(entry -> new MonthEntry(entry.getMonth(), updateOf(entry)))
			.toList();
		rows.forEach(row -> validationService.validate(year, row.month(), row.dto()));
		return rows
			.stream()
			.map(row -> upsert(userId, year, row.month(), row.dto()))
			.toList();
	}

	private CashFlowEntryDTO upsert(
		UUID userId,
		Integer year,
		Integer month,
		UpdateCashFlowEntryDTO dto
	) {
		CashFlow updated = cashFlowService.upsertEntry(
			userId,
			year,
			month,
			dto.getEarned(),
			dto.getSpent()
		);
		return mapper.toEntryDTO(updated);
	}

	private UpdateCashFlowEntryDTO updateOf(CashFlowEntryDTO entry) {
		UpdateCashFlowEntryDTO dto = new UpdateCashFlowEntryDTO();
		dto.setEarned(entry.getEarned());
		dto.setSpent(entry.getSpent());
		return dto;
	}

	private record MonthEntry(Integer month, UpdateCashFlowEntryDTO dto) {}
}
