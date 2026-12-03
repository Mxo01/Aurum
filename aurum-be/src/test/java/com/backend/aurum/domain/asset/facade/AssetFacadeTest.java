package com.backend.aurum.domain.asset.facade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.backend.aurum.domain.asset.dto.AssetDTO;
import com.backend.aurum.domain.asset.dto.CreateAssetDTO;
import com.backend.aurum.domain.asset.dto.UpdateAssetDTO;
import com.backend.aurum.domain.asset.mapper.AssetMapper;
import com.backend.aurum.domain.asset.mapper.SnapshotMapper;
import com.backend.aurum.domain.asset.model.Asset;
import com.backend.aurum.domain.asset.model.AssetCategory;
import com.backend.aurum.domain.asset.model.AssetType;
import com.backend.aurum.domain.asset.model.AssetUpdate;
import com.backend.aurum.domain.asset.model.LiabilityType;
import com.backend.aurum.domain.asset.model.PaymentFrequency;
import com.backend.aurum.domain.asset.model.Snapshot;
import com.backend.aurum.domain.asset.repository.AssetCategoryRepository;
import com.backend.aurum.domain.asset.repository.AssetRepository;
import com.backend.aurum.domain.asset.repository.SnapshotRepository;
import com.backend.aurum.domain.asset.service.AssetService;
import com.backend.aurum.domain.asset.validation.AssetValidationService;
import com.backend.aurum.domain.shared.currency.CurrencyConversionService;
import com.backend.aurum.domain.shared.currency.RateBook;
import com.backend.aurum.domain.shared.exception.NotFoundException;
import com.backend.aurum.domain.shared.exception.ValidationException;
import com.backend.aurum.domain.shared.port.ExchangeRateProvider;
import com.backend.aurum.domain.user.enums.Currency;
import com.backend.aurum.domain.user.model.User;
import com.backend.aurum.domain.user.repository.UserRepository;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
class AssetFacadeTest {

	private static final Currency USER_CURRENCY = Currency.USD;
	private static final Currency ASSET_CURRENCY = Currency.EUR;
	private static final Currency CHANGED_ASSET_CURRENCY = Currency.CHF;
	private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);
	private static final LocalDate SNAPSHOT_DATE = LocalDate.of(2026, 5, 31);
	private static final LocalDate PREVIOUS_SNAPSHOT_DATE = LocalDate.of(2026, 4, 30);
	private static final BigDecimal RATE_TO_USER_CURRENCY = new BigDecimal("1.5");
	private static final BigDecimal AMOUNT = new BigDecimal("100");
	private static final String STORED_NAME = "Persisted asset";
	private static final String UPDATED_NAME = "Renamed asset";
	private static final String INVALID_ITEM_MESSAGE = "The item is invalid";
	private static final PaymentFrequency STORED_PAYMENT_FREQUENCY = PaymentFrequency.MONTHLY;
	private static final BigDecimal STORED_PAYMENT_AMOUNT = new BigDecimal("200.00");

	@Mock
	private AssetService assetService;

	@Mock
	private AssetMapper mapper;

	@Mock
	private AssetRepository assetRepository;

	@Mock
	private AssetCategoryRepository categoryRepository;

	@Mock
	private SnapshotMapper snapshotMapper;

	@Mock
	private AssetValidationService validationService;

	@Mock
	private SnapshotRepository snapshotRepository;

	@Mock
	private UserRepository userRepository;

	@Mock
	private CurrencyConversionService conversionService;

	private final ExchangeRateProvider bookRateProvider = mock(ExchangeRateProvider.class);

	@Mock
	private Clock clock;

	@InjectMocks
	private AssetFacade testSubject;

	@Test
	void getAsset_returnsDtoConvertedIntoTheUserCurrency() {
		// GIVEN
		UUID mockAssetId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();
		Asset mockAsset = buildAsset(List.of(buildSnapshot(SNAPSHOT_DATE, ASSET_CURRENCY)));
		AssetDTO stubbedDto = Instancio.create(AssetDTO.class);
		RateBook book = stubBook(ASSET_CURRENCY, USER_CURRENCY, List.of(SNAPSHOT_DATE));
		stubUserCurrency(mockUserId, USER_CURRENCY);
		when(assetService.findById(mockAssetId, mockUserId)).thenReturn(mockAsset);
		when(mapper.toDto(mockAsset, book)).thenReturn(stubbedDto);

		// WHEN
		AssetDTO expectedDto = testSubject.getAsset(mockAssetId, mockUserId);

		// THEN
		assertThat(expectedDto).isEqualTo(stubbedDto);
		assertThat(book.convert(AMOUNT, ASSET_CURRENCY, SNAPSHOT_DATE)).isEqualByComparingTo(
			AMOUNT.multiply(RATE_TO_USER_CURRENCY)
		);
	}

	@Test
	void getAsset_isIdentity_whenTheAssetUsesTheUserCurrency() {
		// GIVEN
		UUID mockAssetId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();
		Asset mockAsset = buildAsset(
			List.of(buildSnapshot(SNAPSHOT_DATE, USER_CURRENCY)),
			USER_CURRENCY
		);
		AssetDTO stubbedDto = Instancio.create(AssetDTO.class);
		RateBook book = stubBook(USER_CURRENCY, USER_CURRENCY, List.of(SNAPSHOT_DATE));
		stubUserCurrency(mockUserId, USER_CURRENCY);
		when(assetService.findById(mockAssetId, mockUserId)).thenReturn(mockAsset);
		when(mapper.toDto(mockAsset, book)).thenReturn(stubbedDto);

		// WHEN
		AssetDTO expectedDto = testSubject.getAsset(mockAssetId, mockUserId);

		// THEN
		assertThat(expectedDto).isEqualTo(stubbedDto);
		assertThat(book.convert(AMOUNT, USER_CURRENCY, SNAPSHOT_DATE)).isEqualByComparingTo(AMOUNT);
	}

	@Test
	void getAsset_buildsTheBookWithoutDates_whenTheAssetHasNoSnapshotCollection() {
		// GIVEN
		UUID mockAssetId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();
		Asset mockAsset = Instancio.of(Asset.class)
			.set(Select.field(Asset::getOriginalCurrency), ASSET_CURRENCY)
			.set(Select.field(Asset::getSnapshots), null)
			.create();
		AssetDTO stubbedDto = Instancio.create(AssetDTO.class);
		RateBook book = emptyBook(USER_CURRENCY, List.of());
		stubUserCurrency(mockUserId, USER_CURRENCY);
		when(assetService.findById(mockAssetId, mockUserId)).thenReturn(mockAsset);
		when(mapper.toDto(mockAsset, book)).thenReturn(stubbedDto);

		// WHEN
		AssetDTO expectedDto = testSubject.getAsset(mockAssetId, mockUserId);

		// THEN
		assertThat(expectedDto).isEqualTo(stubbedDto);
	}

	@Test
	void getAsset_booksTheRowCurrency_whenTheAssetCurrencyChangedSince() {
		// GIVEN
		UUID mockAssetId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();
		Snapshot mockSnapshot = buildSnapshot(SNAPSHOT_DATE, ASSET_CURRENCY);
		Asset mockAsset = buildAsset(List.of(mockSnapshot), CHANGED_ASSET_CURRENCY);
		AssetDTO stubbedDto = Instancio.create(AssetDTO.class);
		RateBook book = stubBook(ASSET_CURRENCY, USER_CURRENCY, List.of(SNAPSHOT_DATE));
		stubUserCurrency(mockUserId, USER_CURRENCY);
		when(assetService.findById(mockAssetId, mockUserId)).thenReturn(mockAsset);
		when(mapper.toDto(mockAsset, book)).thenReturn(stubbedDto);

		// WHEN
		AssetDTO expectedDto = testSubject.getAsset(mockAssetId, mockUserId);

		// THEN
		assertThat(expectedDto).isEqualTo(stubbedDto);
		assertThat(mockAsset.getOriginalCurrency()).isEqualTo(CHANGED_ASSET_CURRENCY);
		assertThat(mockSnapshot.getCurrency()).isEqualTo(ASSET_CURRENCY);
		assertThat(book.convert(AMOUNT, ASSET_CURRENCY, SNAPSHOT_DATE)).isEqualByComparingTo(
			AMOUNT.multiply(RATE_TO_USER_CURRENCY)
		);
	}

	@Test
	void getAsset_skipsRowsThatResolveNoCurrency_whenTheBookIsBuilt() {
		// GIVEN
		UUID mockAssetId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();
		Asset mockAsset = Instancio.of(Asset.class)
			.set(Select.field(Asset::getOriginalCurrency), ASSET_CURRENCY)
			.set(
				Select.field(Asset::getSnapshots),
				new ArrayList<>(List.of(buildSnapshotWithoutCurrency(SNAPSHOT_DATE)))
			)
			.create();
		AssetDTO stubbedDto = Instancio.create(AssetDTO.class);
		RateBook book = emptyBook(USER_CURRENCY, List.of(SNAPSHOT_DATE));
		stubUserCurrency(mockUserId, USER_CURRENCY);
		when(assetService.findById(mockAssetId, mockUserId)).thenReturn(mockAsset);
		when(mapper.toDto(mockAsset, book)).thenReturn(stubbedDto);

		// WHEN
		AssetDTO expectedDto = testSubject.getAsset(mockAssetId, mockUserId);

		// THEN
		assertThat(expectedDto).isEqualTo(stubbedDto);
	}

	@Test
	void getAsset_throwsNotFoundException_whenUserIsMissing() {
		// GIVEN
		UUID mockAssetId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();
		Asset mockAsset = buildAsset(List.of());
		when(assetService.findById(mockAssetId, mockUserId)).thenReturn(mockAsset);
		when(userRepository.findById(mockUserId)).thenReturn(Optional.empty());

		// WHEN / THEN
		assertThatThrownBy(() -> testSubject.getAsset(mockAssetId, mockUserId)).isInstanceOf(
			NotFoundException.class
		);
	}

	@Test
	void createAsset_returnsDtoConvertedIntoTheUserCurrency() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		CreateAssetDTO mockDto = Instancio.create(CreateAssetDTO.class);
		Asset mockAsset = buildAsset(List.of());
		Asset mockSaved = buildAsset(List.of(buildSnapshot(SNAPSHOT_DATE, ASSET_CURRENCY)));
		AssetDTO stubbedDto = Instancio.create(AssetDTO.class);
		RateBook book = stubBook(ASSET_CURRENCY, USER_CURRENCY, List.of(SNAPSHOT_DATE));
		stubUserCurrency(mockUserId, USER_CURRENCY);
		when(mapper.toEntity(mockDto, mockUserId)).thenReturn(mockAsset);
		when(
			assetService.save(mockAsset, mockDto.getInitialValue(), mockDto.getReferenceDate())
		).thenReturn(mockSaved);
		when(mapper.toDto(mockSaved, book)).thenReturn(stubbedDto);

		// WHEN
		AssetDTO expectedDto = testSubject.createAsset(mockDto, mockUserId);

		// THEN
		assertThat(expectedDto).isEqualTo(stubbedDto);
		verify(validationService).validate(mockDto);
	}

	@Test
	void updateAsset_returnsDtoConvertedIntoTheUserCurrency() {
		// GIVEN
		UUID mockId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();
		UpdateAssetDTO mockDto = Instancio.create(UpdateAssetDTO.class);
		AssetUpdate mockUpdate = buildUpdate();
		Asset mockUpdated = buildAsset(List.of(buildSnapshot(SNAPSHOT_DATE, ASSET_CURRENCY)));
		AssetDTO stubbedDto = Instancio.create(AssetDTO.class);
		RateBook book = stubBook(ASSET_CURRENCY, USER_CURRENCY, List.of(SNAPSHOT_DATE));
		stubUserCurrency(mockUserId, USER_CURRENCY);
		when(mapper.toUpdate(mockDto, mockUserId)).thenReturn(mockUpdate);
		when(assetService.update(mockId, mockUpdate, mockUserId)).thenReturn(mockUpdated);
		when(mapper.toDto(mockUpdated, book)).thenReturn(stubbedDto);

		// WHEN
		AssetDTO expectedDto = testSubject.updateAsset(mockId, mockDto, mockUserId);

		// THEN
		assertThat(expectedDto).isEqualTo(stubbedDto);
		verify(validationService).validate(mockDto);
	}

	@Test
	void updateAssetLight_returnsDtoConvertedAtToday() {
		// GIVEN
		UUID mockId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();
		UpdateAssetDTO mockDto = Instancio.create(UpdateAssetDTO.class);
		AssetUpdate mockUpdate = buildUpdate();
		Asset mockUpdated = buildAsset(List.of());
		List<Snapshot> stubbedSnapshots = List.of(
			buildSnapshot(SNAPSHOT_DATE, ASSET_CURRENCY),
			buildSnapshot(PREVIOUS_SNAPSHOT_DATE, ASSET_CURRENCY)
		);
		AssetDTO stubbedDto = Instancio.create(AssetDTO.class);
		RateBook book = stubBook(ASSET_CURRENCY, USER_CURRENCY, List.of(TODAY));
		stubToday();
		stubUserCurrency(mockUserId, USER_CURRENCY);
		when(mapper.toUpdate(mockDto, mockUserId)).thenReturn(mockUpdate);
		when(assetService.update(mockId, mockUpdate, mockUserId)).thenReturn(mockUpdated);
		when(snapshotRepository.findTop2ByAssetIdOrderByReferenceDateDescIdAsc(mockId)).thenReturn(
			stubbedSnapshots
		);
		when(mapper.toDtoLight(mockUpdated, stubbedSnapshots, book, TODAY)).thenReturn(stubbedDto);

		// WHEN
		AssetDTO expectedDto = testSubject.updateAssetLight(mockId, mockDto, mockUserId);

		// THEN
		assertThat(expectedDto).isEqualTo(stubbedDto);
		verify(validationService).validate(mockDto);
	}

	@Test
	void updateAsset_keepsTheWholeLiabilityBlock_whenTheBodyCarriesOnlyAName() {
		// GIVEN
		UUID mockAssetId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();
		User mockUser = Instancio.of(User.class)
			.set(Select.field(User::getId), mockUserId)
			.set(Select.field(User::getCurrency), USER_CURRENCY)
			.create();
		AssetCategory mockStoredCategory = Instancio.of(AssetCategory.class)
			.set(Select.field(AssetCategory::getUser), mockUser)
			.set(Select.field(AssetCategory::getType), AssetType.LIABILITY)
			.create();
		Asset mockStoredAsset = Instancio.of(Asset.class)
			.set(Select.field(Asset::getId), mockAssetId)
			.set(Select.field(Asset::getUser), mockUser)
			.set(Select.field(Asset::getCategory), mockStoredCategory)
			.set(Select.field(Asset::getName), STORED_NAME)
			.set(Select.field(Asset::getOriginalCurrency), ASSET_CURRENCY)
			.set(Select.field(Asset::getIsFavorite), true)
			.set(Select.field(Asset::getLiabilityType), LiabilityType.AUTOMATIC)
			.set(Select.field(Asset::getPaymentFrequency), STORED_PAYMENT_FREQUENCY)
			.set(Select.field(Asset::getPaymentAmount), STORED_PAYMENT_AMOUNT)
			.set(Select.field(Asset::getSettledAt), null)
			.set(Select.field(Asset::getSnapshots), new ArrayList<>())
			.create();
		UpdateAssetDTO mockDto = new UpdateAssetDTO();
		mockDto.setName(UPDATED_NAME);
		RateBook book = emptyBook(USER_CURRENCY, List.of());
		when(userRepository.findById(mockUserId)).thenReturn(Optional.of(mockUser));
		when(assetRepository.findById(mockAssetId)).thenReturn(Optional.of(mockStoredAsset));
		when(snapshotRepository.existsByAssetId(mockAssetId)).thenReturn(true);
		when(assetRepository.save(mockStoredAsset)).thenReturn(mockStoredAsset);
		testSubject = buildFacadeWithRealMapperAndService();

		// WHEN
		testSubject.updateAsset(mockAssetId, mockDto, mockUserId);

		// THEN
		assertThat(mockStoredAsset.getName()).isEqualTo(UPDATED_NAME);
		assertThat(mockStoredAsset.getCategory()).isSameAs(mockStoredCategory);
		assertThat(mockStoredAsset.getOriginalCurrency()).isEqualTo(ASSET_CURRENCY);
		assertThat(mockStoredAsset.getIsFavorite()).isTrue();
		assertThat(mockStoredAsset.getLiabilityType()).isEqualTo(LiabilityType.AUTOMATIC);
		assertThat(mockStoredAsset.getPaymentFrequency()).isEqualTo(STORED_PAYMENT_FREQUENCY);
		assertThat(mockStoredAsset.getPaymentAmount()).isEqualByComparingTo(STORED_PAYMENT_AMOUNT);
	}

	@Test
	void getAllAssets_returnsLightDtosFromASingleBookPerRequest() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		Asset mockFirstAsset = buildAsset(List.of());
		Asset mockSecondAsset = buildAsset(List.of());
		Snapshot mockFirstSnapshot = buildSnapshot(SNAPSHOT_DATE, mockFirstAsset, ASSET_CURRENCY);
		AssetDTO stubbedFirstDto = Instancio.create(AssetDTO.class);
		AssetDTO stubbedSecondDto = Instancio.create(AssetDTO.class);
		RateBook book = stubBook(ASSET_CURRENCY, USER_CURRENCY, List.of(TODAY));
		stubToday();
		stubUserCurrency(mockUserId, USER_CURRENCY);
		when(assetService.findAll(mockUserId)).thenReturn(List.of(mockFirstAsset, mockSecondAsset));
		when(snapshotRepository.findByAssetUserIdOrderByReferenceDateDesc(mockUserId)).thenReturn(
			List.of(mockFirstSnapshot)
		);
		when(mapper.toDtoLight(mockFirstAsset, List.of(mockFirstSnapshot), book, TODAY)).thenReturn(
			stubbedFirstDto
		);
		when(mapper.toDtoLight(mockSecondAsset, List.of(), book, TODAY)).thenReturn(stubbedSecondDto);

		// WHEN
		List<AssetDTO> expectedDtos = testSubject.getAllAssets(mockUserId);

		// THEN
		assertThat(expectedDtos).containsExactly(stubbedFirstDto, stubbedSecondDto);
		verify(conversionService, times(1)).book(
			USER_CURRENCY,
			List.of(ASSET_CURRENCY),
			List.of(TODAY)
		);
	}

	@Test
	void getAllAssets_booksTheRowCurrencies_whenTheAssetCurrencyChangedSince() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		Asset mockAsset = buildAsset(List.of(), CHANGED_ASSET_CURRENCY);
		Snapshot mockLatestSnapshot = buildSnapshot(SNAPSHOT_DATE, mockAsset, ASSET_CURRENCY);
		AssetDTO stubbedDto = Instancio.create(AssetDTO.class);
		RateBook book = stubBook(ASSET_CURRENCY, USER_CURRENCY, List.of(TODAY));
		stubToday();
		stubUserCurrency(mockUserId, USER_CURRENCY);
		when(assetService.findAll(mockUserId)).thenReturn(List.of(mockAsset));
		when(snapshotRepository.findByAssetUserIdOrderByReferenceDateDesc(mockUserId)).thenReturn(
			List.of(mockLatestSnapshot)
		);
		when(mapper.toDtoLight(mockAsset, List.of(mockLatestSnapshot), book, TODAY)).thenReturn(
			stubbedDto
		);

		// WHEN
		List<AssetDTO> expectedDtos = testSubject.getAllAssets(mockUserId);

		// THEN
		assertThat(expectedDtos).containsExactly(stubbedDto);
		assertThat(mockAsset.getOriginalCurrency()).isEqualTo(CHANGED_ASSET_CURRENCY);
		assertThat(mockLatestSnapshot.getCurrency()).isEqualTo(ASSET_CURRENCY);
		assertThat(book.convert(AMOUNT, ASSET_CURRENCY, TODAY)).isEqualByComparingTo(
			AMOUNT.multiply(RATE_TO_USER_CURRENCY)
		);
	}

	@Test
	void getAllAssets_returnsEmptyList_whenTheUserHasNoAssets() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		when(assetService.findAll(mockUserId)).thenReturn(List.of());

		// WHEN
		List<AssetDTO> expectedDtos = testSubject.getAllAssets(mockUserId);

		// THEN
		assertThat(expectedDtos).isEmpty();
	}

	@Test
	void deleteAsset_delegatesToService() {
		// GIVEN
		UUID mockId = UUID.randomUUID();
		UUID mockUserId = UUID.randomUUID();

		// WHEN
		testSubject.deleteAsset(mockId, mockUserId);

		// THEN
		verify(assetService).delete(mockId, mockUserId);
	}

	@Test
	void bulkCreateAssets_rejectsTheWholeBatchBeforeTheFirstWrite_whenALaterItemIsInvalid() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		CreateAssetDTO mockDto1 = Instancio.create(CreateAssetDTO.class);
		CreateAssetDTO mockDto2 = Instancio.create(CreateAssetDTO.class);
		doNothing().when(validationService).validate(mockDto1);
		doThrow(new ValidationException(INVALID_ITEM_MESSAGE))
			.when(validationService)
			.validate(mockDto2);

		// WHEN / THEN
		assertThatThrownBy(() -> testSubject.bulkCreateAssets(List.of(mockDto1, mockDto2), mockUserId))
			.isInstanceOf(ValidationException.class)
			.hasMessage(INVALID_ITEM_MESSAGE);
		verifyNoInteractions(assetService, mapper);
	}

	@Test
	void bulkCreateAssets_validatesEveryItemBeforeTheFirstWrite() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		CreateAssetDTO mockDto1 = Instancio.create(CreateAssetDTO.class);
		CreateAssetDTO mockDto2 = Instancio.create(CreateAssetDTO.class);
		Asset mockAsset1 = buildAsset(List.of());
		Asset mockAsset2 = buildAsset(List.of());
		Asset mockSaved1 = buildAsset(List.of());
		Asset mockSaved2 = buildAsset(List.of());
		AssetDTO stubbedDto1 = Instancio.create(AssetDTO.class);
		AssetDTO stubbedDto2 = Instancio.create(AssetDTO.class);
		RateBook book = emptyBook(USER_CURRENCY, List.of());
		stubUserCurrency(mockUserId, USER_CURRENCY);
		when(mapper.toEntity(mockDto1, mockUserId)).thenReturn(mockAsset1);
		when(mapper.toEntity(mockDto2, mockUserId)).thenReturn(mockAsset2);
		when(
			assetService.save(mockAsset1, mockDto1.getInitialValue(), mockDto1.getReferenceDate())
		).thenReturn(mockSaved1);
		when(
			assetService.save(mockAsset2, mockDto2.getInitialValue(), mockDto2.getReferenceDate())
		).thenReturn(mockSaved2);
		when(mapper.toDto(mockSaved1, book)).thenReturn(stubbedDto1);
		when(mapper.toDto(mockSaved2, book)).thenReturn(stubbedDto2);

		// WHEN
		List<AssetDTO> expectedDtos = testSubject.bulkCreateAssets(
			List.of(mockDto1, mockDto2),
			mockUserId
		);

		// THEN
		assertThat(expectedDtos).containsExactly(stubbedDto1, stubbedDto2);
		InOrder inOrder = inOrder(validationService, assetService);
		inOrder.verify(validationService).validate(mockDto1);
		inOrder.verify(validationService).validate(mockDto2);
		inOrder
			.verify(assetService)
			.save(mockAsset1, mockDto1.getInitialValue(), mockDto1.getReferenceDate());
		inOrder
			.verify(assetService)
			.save(mockAsset2, mockDto2.getInitialValue(), mockDto2.getReferenceDate());
	}

	@Test
	void bulkUpdateAssets_rejectsTheWholeBatchBeforeTheFirstWrite_whenALaterItemIsInvalid() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		UpdateAssetDTO mockDto1 = Instancio.create(UpdateAssetDTO.class);
		UpdateAssetDTO mockDto2 = Instancio.create(UpdateAssetDTO.class);
		doNothing().when(validationService).validate(mockDto1);
		doThrow(new ValidationException(INVALID_ITEM_MESSAGE))
			.when(validationService)
			.validate(mockDto2);

		// WHEN / THEN
		assertThatThrownBy(() -> testSubject.bulkUpdateAssets(List.of(mockDto1, mockDto2), mockUserId))
			.isInstanceOf(ValidationException.class)
			.hasMessage(INVALID_ITEM_MESSAGE);
		verifyNoInteractions(assetService, mapper);
	}

	@Test
	void bulkUpdateAssets_validatesEveryItemBeforeTheFirstWrite() {
		// GIVEN
		UUID mockUserId = UUID.randomUUID();
		UpdateAssetDTO mockDto1 = Instancio.create(UpdateAssetDTO.class);
		UpdateAssetDTO mockDto2 = Instancio.create(UpdateAssetDTO.class);
		AssetUpdate mockUpdate1 = buildUpdate();
		AssetUpdate mockUpdate2 = buildUpdate();
		Asset mockUpdated1 = buildAsset(List.of());
		Asset mockUpdated2 = buildAsset(List.of());
		AssetDTO stubbedDto1 = Instancio.create(AssetDTO.class);
		AssetDTO stubbedDto2 = Instancio.create(AssetDTO.class);
		RateBook book = emptyBook(USER_CURRENCY, List.of());
		stubUserCurrency(mockUserId, USER_CURRENCY);
		when(mapper.toUpdate(mockDto1, mockUserId)).thenReturn(mockUpdate1);
		when(mapper.toUpdate(mockDto2, mockUserId)).thenReturn(mockUpdate2);
		when(assetService.update(mockDto1.getId(), mockUpdate1, mockUserId)).thenReturn(mockUpdated1);
		when(assetService.update(mockDto2.getId(), mockUpdate2, mockUserId)).thenReturn(mockUpdated2);
		when(mapper.toDto(mockUpdated1, book)).thenReturn(stubbedDto1);
		when(mapper.toDto(mockUpdated2, book)).thenReturn(stubbedDto2);

		// WHEN
		List<AssetDTO> expectedDtos = testSubject.bulkUpdateAssets(
			List.of(mockDto1, mockDto2),
			mockUserId
		);

		// THEN
		assertThat(expectedDtos).containsExactly(stubbedDto1, stubbedDto2);
		InOrder inOrder = inOrder(validationService, assetService);
		inOrder.verify(validationService).validate(mockDto1);
		inOrder.verify(validationService).validate(mockDto2);
		inOrder.verify(assetService).update(mockDto1.getId(), mockUpdate1, mockUserId);
		inOrder.verify(assetService).update(mockDto2.getId(), mockUpdate2, mockUserId);
	}

	@Test
	void bulkCreateAssetsAndBulkUpdateAssets_runInOneTransaction() throws NoSuchMethodException {
		// WHEN
		Method expectedCreate = AssetFacade.class.getMethod("bulkCreateAssets", List.class, UUID.class);
		Method expectedUpdate = AssetFacade.class.getMethod("bulkUpdateAssets", List.class, UUID.class);

		// THEN
		assertThat(expectedCreate.isAnnotationPresent(Transactional.class)).isTrue();
		assertThat(expectedUpdate.isAnnotationPresent(Transactional.class)).isTrue();
	}

	private AssetUpdate buildUpdate() {
		return new AssetUpdate(UPDATED_NAME, Optional.empty(), ASSET_CURRENCY, true, Optional.empty());
	}

	/**
	 * The update invariant lives across the mapper and the service, so this one case wires both for
	 * real: a mocked pair cannot show that a rename reaches the repository with the block intact.
	 */
	private AssetFacade buildFacadeWithRealMapperAndService() {
		return new AssetFacade(
			new AssetService(assetRepository, snapshotRepository, conversionService),
			new AssetMapper(categoryRepository, userRepository, snapshotMapper),
			validationService,
			snapshotRepository,
			userRepository,
			conversionService,
			clock
		);
	}

	private RateBook stubBook(Currency source, Currency target, List<LocalDate> dates) {
		return stubBook(List.of(source), target, dates);
	}

	private RateBook stubBook(List<Currency> sources, Currency target, List<LocalDate> dates) {
		sources
			.stream()
			.filter(source -> source != target)
			.forEach(source ->
				when(bookRateProvider.getRates(source.getValue(), target.getValue(), dates)).thenReturn(
					Map.of(dates.get(0), RATE_TO_USER_CURRENCY)
				)
			);
		RateBook book = new CurrencyConversionService(bookRateProvider).book(target, sources, dates);
		when(conversionService.book(target, sources, dates)).thenReturn(book);
		return book;
	}

	private RateBook emptyBook(Currency target, List<LocalDate> dates) {
		RateBook book = new CurrencyConversionService(bookRateProvider).book(target, List.of(), dates);
		when(conversionService.book(target, List.of(), dates)).thenReturn(book);
		return book;
	}

	private void stubToday() {
		when(clock.getZone()).thenReturn(ZoneOffset.UTC);
		when(clock.instant()).thenReturn(TODAY.atStartOfDay(ZoneOffset.UTC).toInstant());
	}

	private void stubUserCurrency(UUID userId, Currency currency) {
		User mockUser = Instancio.of(User.class)
			.set(Select.field(User::getId), userId)
			.set(Select.field(User::getCurrency), currency)
			.create();
		when(userRepository.findById(userId)).thenReturn(Optional.of(mockUser));
	}

	private Asset buildAsset(List<Snapshot> snapshots) {
		return buildAsset(snapshots, ASSET_CURRENCY);
	}

	private Asset buildAsset(List<Snapshot> snapshots, Currency currency) {
		return Instancio.of(Asset.class)
			.set(Select.field(Asset::getOriginalCurrency), currency)
			.set(Select.field(Asset::getSnapshots), new ArrayList<>(snapshots))
			.create();
	}

	private Snapshot buildSnapshot(LocalDate referenceDate, Currency rowCurrency) {
		return buildSnapshot(referenceDate, null, rowCurrency);
	}

	private Snapshot buildSnapshot(LocalDate referenceDate, Asset asset, Currency rowCurrency) {
		return Instancio.of(Snapshot.class)
			.set(Select.field(Snapshot::getAsset), asset)
			.set(Select.field(Snapshot::getReferenceDate), referenceDate)
			.set(Select.field(Snapshot::getCurrency), rowCurrency)
			.create();
	}

	private Snapshot buildSnapshotWithoutCurrency(LocalDate referenceDate) {
		return buildSnapshot(referenceDate, null, null);
	}
}
