package com.soohan530.freepoint.point.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.soohan530.freepoint.point.application.command.CancelEarnCommand;
import com.soohan530.freepoint.point.application.command.CancelUseCommand;
import com.soohan530.freepoint.point.application.command.EarnPointCommand;
import com.soohan530.freepoint.point.application.command.ManualEarnCommand;
import com.soohan530.freepoint.point.application.command.UsePointCommand;
import com.soohan530.freepoint.point.application.exception.PointApplicationException;
import com.soohan530.freepoint.point.application.exception.PointErrorCode;
import com.soohan530.freepoint.point.domain.model.PointLot;
import com.soohan530.freepoint.point.domain.model.PointLotEntry;
import com.soohan530.freepoint.point.domain.model.PointOperation;
import com.soohan530.freepoint.point.domain.model.PointPolicy;
import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.domain.type.EarnType;
import com.soohan530.freepoint.point.domain.type.PolicyKey;
import com.soohan530.freepoint.point.domain.type.TransactionType;
import com.soohan530.freepoint.point.infrastructure.repository.PointIdempotencyRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotEntryRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointOperationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointPolicyRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointUseCancelRestorationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointWalletRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@SpringBootTest
class PointCommandUseCaseCancelEarnUseTest {

	private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final LocalDateTime TRANSACTION_AT = LocalDateTime.of(2026, 6, 23, 10, 30);
	private static final LocalDate TODAY = LocalDate.of(2026, 6, 23);

	@Autowired
	private PointCommandUseCase pointCommandUseCase;

	@Autowired
	private PointQueryUseCase pointQueryUseCase;

	@Autowired
	private PointWalletRepository walletRepository;

	@Autowired
	private PointOperationRepository operationRepository;

	@Autowired
	private PointLotRepository lotRepository;

	@Autowired
	private PointLotEntryRepository lotEntryRepository;

	@Autowired
	private PointIdempotencyRepository idempotencyRepository;

	@Autowired
	private PointUseCancelRestorationRepository restorationRepository;

	@Autowired
	private PointPolicyRepository policyRepository;

	@BeforeEach
	void setUp() {
		restorationRepository.deleteAll();
		idempotencyRepository.deleteAll();
		lotEntryRepository.deleteAll();
		lotRepository.deleteAll();
		operationRepository.deleteAll();
		walletRepository.deleteAll();
		policyRepository.deleteAll();
		seedPolicies();
	}

	@Test
	@DisplayName("적립 취소는 원 적립 lot과 지갑 잔액을 함께 차감한다")
	void cancelEarnDecreasesOriginalLotAndWallet() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900005L));
		var earn = earnPoint("earn-cancel-source", 900005L, 1_000, TODAY.plusDays(30), EarnType.EVENT);

		// when
		var result = pointCommandUseCase.cancelEarn(new CancelEarnCommand(
			"cancel-earn-req-1",
			900005L,
			earn.id(),
			300,
			"cancel memo"
		)).result();

		// then
		assertThat(result.originalEarnOperationId()).isEqualTo(earn.id());
		assertThat(result.cancelAmount()).isEqualTo(300);
		assertThat(result.cumulativeCancelledAmount()).isEqualTo(300);
		assertThat(result.remainingCancelableAmount()).isEqualTo(700);
		assertThat(result.availableBalance()).isEqualTo(700);
		assertThat(result.transactionAt()).isEqualTo(TRANSACTION_AT);

		var cancelOperation = operationRepository.findById(result.cancelOperationId()).orElseThrow();
		assertThat(cancelOperation.getTransactionType()).isEqualTo(TransactionType.EARN_CANCEL);
		assertThat(cancelOperation.getAmount()).isEqualTo(-300);
		assertThat(cancelOperation.getBalanceAfter()).isEqualTo(700);

		var lot = lotRepository.findByPointOperationId(earn.id()).orElseThrow();
		assertThat(lot.getRemainingAmount()).isEqualTo(700);
		assertThat(walletRepository.findByUserId(900005L))
			.hasValueSatisfying(wallet -> assertThat(wallet.getAvailableBalance()).isEqualTo(700));

		var cancelEntry = lotEntryRepository.findByPointOperationIdAndTransactionTypeOrderByIdAsc(
			result.cancelOperationId(),
			TransactionType.EARN_CANCEL
		).getFirst();
		assertThat(cancelEntry.getPointLotId()).isEqualTo(lot.getId());
		assertThat(cancelEntry.getAmount()).isEqualTo(-300);
		assertThat(cancelEntry.getLotBalanceAfter()).isEqualTo(700);
	}

	@Test
	@DisplayName("한 번이라도 사용된 적립은 남은 금액이 있어도 적립 취소할 수 없다")
	void cancelEarnRejectsLotWithUseHistory() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900011L));
		var earn = earnPoint("earn-cancel-used-source", 900011L, 1_000, TODAY.plusDays(30), EarnType.EVENT);
		pointCommandUseCase.use(new UsePointCommand("use-before-cancel", 900011L, "order-used", 200, null)).result();

		// when & then
		assertPointException(
			() -> pointCommandUseCase.cancelEarn(new CancelEarnCommand(
				"cancel-used-earn",
				900011L,
				earn.id(),
				100,
				null
			)).result(),
			PointErrorCode.POINT_EARN_ALREADY_USED
		);
	}

	@Test
	@DisplayName("만료일 당일 적립은 적립 취소할 수 없다")
	void cancelEarnRejectsExpiredLot() {
		// given
		var wallet = walletRepository.saveAndFlush(PointWallet.create(900012L));
		var lot = createEarnLot(wallet, 1_000, TODAY, TRANSACTION_AT.minusDays(10));

		// when & then
		assertPointException(
			() -> pointCommandUseCase.cancelEarn(new CancelEarnCommand(
				"cancel-expired-earn",
				900012L,
				lot.getPointOperationId(),
				100,
				null
			)).result(),
			PointErrorCode.POINT_EARN_EXPIRED
		);
	}

	@Test
	@DisplayName("적립 취소 누적 금액은 원 적립 금액을 초과할 수 없다")
	void cancelEarnRejectsAmountOverRemainingCancelableAmount() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900013L));
		var earn = earnPoint("earn-cancel-cumulative", 900013L, 1_000, TODAY.plusDays(30), EarnType.EVENT);

		// when
		var first = pointCommandUseCase.cancelEarn(new CancelEarnCommand(
			"cancel-earn-cumulative-1",
			900013L,
			earn.id(),
			300,
			null
		)).result();
		var second = pointCommandUseCase.cancelEarn(new CancelEarnCommand(
			"cancel-earn-cumulative-2",
			900013L,
			earn.id(),
			200,
			null
		)).result();

		// then
		assertThat(first.cumulativeCancelledAmount()).isEqualTo(300);
		assertThat(first.remainingCancelableAmount()).isEqualTo(700);
		assertThat(second.cumulativeCancelledAmount()).isEqualTo(500);
		assertThat(second.remainingCancelableAmount()).isEqualTo(500);
		assertPointException(
			() -> pointCommandUseCase.cancelEarn(new CancelEarnCommand(
				"cancel-earn-over",
				900013L,
				earn.id(),
				501,
				null
			)).result(),
			PointErrorCode.POINT_CANCEL_AMOUNT_EXCEEDED
		);
	}

	@Test
	@DisplayName("같은 적립 취소 요청을 다시 보내면 새 거래 없이 기존 결과를 반환한다")
	void cancelEarnReplaysSameRequestIdWithSameFields() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900014L));
		var earn = earnPoint("earn-cancel-idempotent", 900014L, 1_000, TODAY.plusDays(30), EarnType.EVENT);
		var command = new CancelEarnCommand(
			"cancel-earn-idempotent",
			900014L,
			earn.id(),
			300,
			"memo"
		);

		// when
		var first = pointCommandUseCase.cancelEarn(command).result();
		var second = pointCommandUseCase.cancelEarn(command).result();

		// then
		assertThat(second.cancelOperationId()).isEqualTo(first.cancelOperationId());
		assertThat(second.cancelAmount()).isEqualTo(first.cancelAmount());
		assertThat(second.cumulativeCancelledAmount()).isEqualTo(first.cumulativeCancelledAmount());
		assertThat(second.availableBalance()).isEqualTo(first.availableBalance());
		assertThat(operationRepository.count()).isEqualTo(2);
		assertThat(idempotencyRepository.count()).isEqualTo(2);
	}

	@Test
	@DisplayName("주문 사용은 관리자 수기 지급을 만료일보다 먼저 차감한다")
	void useAllocatesManualPointBeforeEarlierExpiringGeneralPoint() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900040L));
		var generalEarly = earnPoint("earn-use-general-early", 900040L, 1_000, TODAY.plusDays(1),
			EarnType.EVENT);
		var manual = manualEarn("manual-use-priority", 900040L, 500, TODAY.plusDays(180));
		var generalLate = earnPoint("earn-use-general-late", 900040L, 1_000, TODAY.plusDays(7),
			EarnType.REVIEW_REWARD);

		// when
		var result = pointCommandUseCase.use(new UsePointCommand(
			"use-priority",
			900040L,
			"order-priority",
			1_200,
			null
		)).result();

		// then
		assertThat(result.availableBalance()).isEqualTo(1_300);
		assertThat(result.allocations())
			.extracting("earnOperationId", "usedAmount")
			.containsExactly(
				org.assertj.core.groups.Tuple.tuple(manual.id(), 500L),
				org.assertj.core.groups.Tuple.tuple(generalEarly.id(), 700L)
			);
		assertThat(lotRepository.findByPointOperationId(manual.id()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isZero());
		assertThat(lotRepository.findByPointOperationId(generalEarly.id()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isEqualTo(300));
		assertThat(lotRepository.findByPointOperationId(generalLate.id()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isEqualTo(1_000));
	}

	@Test
	@DisplayName("만료일 전날에는 사용할 수 있다")
	void useSucceedsOnDayBeforeExpireDate() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900036L));
		earnPoint("earn-use-before-expire", 900036L, 1_000, TODAY.plusDays(1), EarnType.EVENT);

		// when
		var result = pointCommandUseCase.use(new UsePointCommand(
			"use-before-expire",
			900036L,
			"order-before-expire",
			400,
			null
		)).result();

		// then
		assertThat(result.usedAmount()).isEqualTo(400);
		assertThat(result.availableBalance()).isEqualTo(600);
	}

	@Test
	@DisplayName("만료일 당일에는 배치 실행 여부와 관계없이 사용할 수 없다")
	void useRejectsOnExpireDateEvenWithoutBatch() {
		// given
		var wallet = walletRepository.saveAndFlush(PointWallet.create(900038L));
		createEarnLot(wallet, 1_000, TODAY, TRANSACTION_AT.minusDays(10));

		// when & then
		assertPointException(
			() -> pointCommandUseCase.use(new UsePointCommand(
				"use-on-expire",
				900038L,
				"order-on-expire",
				100,
				null
			)).result(),
			PointErrorCode.POINT_BALANCE_NOT_ENOUGH
		);
		assertThat(operationRepository.findByOrderId("order-on-expire")).isEmpty();
		var balance = pointQueryUseCase.getBalance(900038L);
		assertThat(balance.availableBalance()).isZero();
		assertThat(operationRepository.findAll())
			.filteredOn(operation -> operation.getTransactionType() == TransactionType.EXPIRE)
			.hasSize(1);
	}

	@Test
	@DisplayName("잔액이 부족하면 사용 거래와 lot 차감을 만들지 않는다")
	void useRejectsWhenBalanceIsNotEnough() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900041L));
		earnPoint("earn-use-short", 900041L, 500, TODAY.plusDays(30), EarnType.EVENT);

		// when & then
		assertPointException(
			() -> pointCommandUseCase.use(new UsePointCommand(
				"use-short",
				900041L,
				"order-short",
				600,
				null
			)).result(),
			PointErrorCode.POINT_BALANCE_NOT_ENOUGH
		);
		assertThat(operationRepository.findByOrderId("order-short")).isEmpty();
		assertThat(lotEntryRepository.findAll())
			.extracting(PointLotEntry::getTransactionType)
			.containsOnly(TransactionType.EARN);
	}

	@Test
	@DisplayName("같은 주문은 서로 다른 requestId로 다시 사용할 수 없다")
	void useRejectsSameOrderIdWithDifferentRequestId() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900039L));
		earnPoint("earn-use-order", 900039L, 1_000, TODAY.plusDays(30), EarnType.EVENT);
		pointCommandUseCase.use(new UsePointCommand("use-order-first", 900039L, "order-unique", 300, null)).result();

		// when & then
		assertPointException(
			() -> pointCommandUseCase.use(new UsePointCommand(
				"use-order-second",
				900039L,
				"order-unique",
				100,
				null
			)).result(),
			PointErrorCode.POINT_ORDER_ALREADY_USED
		);
	}

	@Test
	@DisplayName("같은 사용 요청을 다시 보내면 새 거래 없이 기존 배분 결과를 반환한다")
	void useReplaysSameRequestIdWithSameFields() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900037L));
		earnPoint("earn-use-idempotent", 900037L, 1_000, TODAY.plusDays(30), EarnType.EVENT);
		var command = new UsePointCommand("use-idempotent", 900037L, "order-idempotent", 300, null);

		// when
		var first = pointCommandUseCase.use(command).result();
		var second = pointCommandUseCase.use(command).result();

		// then
		assertThat(second.id()).isEqualTo(first.id());
		assertThat(second.allocations()).isEqualTo(first.allocations());
		assertThat(operationRepository.count()).isEqualTo(2);
		assertThat(lotEntryRepository.count()).isEqualTo(2);
		assertThat(idempotencyRepository.count()).isEqualTo(2);
	}

	@Test
	@DisplayName("사용 취소는 만료일 짧은 순, 동일 만료일이면 MANUAL을 마지막에 복원한다")
	void cancelUseRestoresLotsByExpireDateThenManual() {
		// given: 사용은 MANUAL(180일) → EVENT(30일) 순, 취소는 EVENT → MANUAL 역순
		walletRepository.saveAndFlush(PointWallet.create(900009L));
		var manual = manualEarn("manual-cancel-use", 900009L, 500, TODAY.plusDays(180));
		var general = earnPoint("earn-cancel-use", 900009L, 1_000, TODAY.plusDays(30), EarnType.EVENT);
		var use = pointCommandUseCase.use(new UsePointCommand(
			"use-before-cancel-use",
			900009L,
			"order-cancel-use",
			800,
			null
		)).result();

		// when
		var result = pointCommandUseCase.cancelUse(new CancelUseCommand(
			"cancel-use-req-1",
			900009L,
			"order-cancel-use",
			600,
			"cancel memo"
		)).result();

		// then
		assertThat(result.originalUseOperationId()).isEqualTo(use.id());
		assertThat(result.cancelAmount()).isEqualTo(600);
		assertThat(result.restoredAmount()).isEqualTo(600);
		assertThat(result.cumulativeCancelledAmount()).isEqualTo(600);
		assertThat(result.remainingCancelableAmount()).isEqualTo(200);
		assertThat(result.availableBalance()).isEqualTo(1_300);
		assertThat(result.restorations())
			.extracting("restoredAmount", "restoreType")
			.containsExactly(
				org.assertj.core.groups.Tuple.tuple(300L, "ORIGINAL_EARN"),
				org.assertj.core.groups.Tuple.tuple(300L, "ORIGINAL_EARN")
			);
		assertThat(lotRepository.findByPointOperationId(manual.id()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isEqualTo(300));
		assertThat(lotRepository.findByPointOperationId(general.id()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isEqualTo(1_000));
		assertThat(restorationRepository.findByUseCancelOperationIdOrderByIdAsc(result.cancelOperationId())).hasSize(2);
	}

	@Test
	@DisplayName("만료 lot이 먼저 복원되는 혼합 사용 취소도 operation 잔액을 재생할 수 있다")
	void cancelUseMixedLotsKeepsReplayableOperationBalances() {
		// given
		var wallet = walletRepository.saveAndFlush(PointWallet.create(900042L));
		var expiredLot = createEarnLot(wallet, 400, TODAY.minusDays(1), TRANSACTION_AT.minusDays(10));
		var validLot = createEarnLot(wallet, 600, TODAY.plusDays(30), TRANSACTION_AT.minusDays(9));
		var useOperation = operationRepository.saveAndFlush(PointOperation.use(
			wallet.getId(),
			700,
			300,
			"주문 order-mixed-cancel 포인트 사용",
			null,
			null,
			"order-mixed-cancel",
			TRANSACTION_AT.minusDays(5)
		));

		validLot.use(300);
		lotRepository.saveAndFlush(validLot);
		lotEntryRepository.saveAndFlush(PointLotEntry.use(
			validLot.getId(),
			useOperation.getId(),
			300,
			validLot.getRemainingAmount(),
			TRANSACTION_AT.minusDays(5)
		));
		expiredLot.use(400);
		lotRepository.saveAndFlush(expiredLot);
		lotEntryRepository.saveAndFlush(PointLotEntry.use(
			expiredLot.getId(),
			useOperation.getId(),
			400,
			expiredLot.getRemainingAmount(),
			TRANSACTION_AT.minusDays(5)
		));
		wallet.decrease(700);
		wallet.refreshNextExpireDate(TODAY.minusDays(1));
		walletRepository.saveAndFlush(wallet);

		// when
		var result = pointCommandUseCase.cancelUse(new CancelUseCommand(
			"cancel-use-mixed",
			900042L,
			"order-mixed-cancel",
			700,
			null
		)).result();

		// then
		assertThat(result.availableBalance()).isEqualTo(1_000);
		assertThat(result.restorations())
			.extracting("restoredAmount", "restoreType")
			.containsExactly(
				org.assertj.core.groups.Tuple.tuple(400L, "NEW_EARN_EXPIRED_RESTORE"),
				org.assertj.core.groups.Tuple.tuple(300L, "ORIGINAL_EARN")
			);

		var cancelOperations = operationRepository.findAll().stream()
			.filter(operation -> operation.getWalletId().equals(wallet.getId()))
			.filter(operation -> operation.getId() >= result.cancelOperationId())
			.sorted((left, right) -> Long.compare(left.getId(), right.getId()))
			.toList();
		assertThat(cancelOperations)
			.extracting(PointOperation::getTransactionType, PointOperation::getAmount,
				PointOperation::getBalanceAfter)
			.containsExactly(
				org.assertj.core.groups.Tuple.tuple(TransactionType.USE_CANCEL, 700L, 1_000L),
				org.assertj.core.groups.Tuple.tuple(TransactionType.EXPIRE, -400L, 600L),
				org.assertj.core.groups.Tuple.tuple(TransactionType.EARN, 400L, 1_000L)
			);

		var replayedBalance = 300L;
		for (var operation : cancelOperations) {
			replayedBalance += operation.getAmount();
			assertThat(operation.getBalanceAfter()).isEqualTo(replayedBalance);
		}

		assertThat(lotRepository.findById(expiredLot.getId()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isZero());
		assertThat(lotRepository.findById(validLot.getId()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isEqualTo(600));
		assertThat(restorationRepository.findByUseCancelOperationIdOrderByIdAsc(result.cancelOperationId()))
			.hasSize(2);
	}

	@Test
	@DisplayName("사용 취소 대상 원 적립이 만료되었으면 즉시 만료와 7일 보상 적립을 별도 거래로 남긴다")
	void cancelUseCreatesNewEarnWhenOriginalLotAlreadyExpired() {
		// given
		var useOperation = usedExpiredPoint(900006L, 1_000);

		// when
		var result = pointCommandUseCase.cancelUse(new CancelUseCommand(
			"cancel-use-expired",
			900006L,
			"order-expired-900006",
			1_000,
			null
		)).result();

		// then
		assertThat(result.availableBalance()).isEqualTo(1_000);
		assertThat(result.restorations())
			.singleElement()
			.satisfies(restore -> {
				assertThat(restore.restoredAmount()).isEqualTo(1_000);
				assertThat(restore.restoreType()).isEqualTo("NEW_EARN_EXPIRED_RESTORE");
				assertThat(restore.originalEarnOperationId()).isNotNull();
				assertThat(restore.expireOperationId()).isNotNull();
				assertThat(restore.newEarnOperationId()).isNotNull();
				assertThat(restore.newExpireDate()).isEqualTo(TODAY.plusDays(7));
			});

		var operations = operationRepository.findAll();
		assertThat(operations)
			.extracting(PointOperation::getTransactionType)
			.contains(TransactionType.USE_CANCEL, TransactionType.EXPIRE, TransactionType.EARN);
		assertThat(lotRepository.findAll())
			.filteredOn(lot -> lot.getEarnType() == EarnType.USE_CANCEL_EXPIRED_RESTORE)
			.singleElement()
			.satisfies(lot -> {
				assertThat(lot.getRemainingAmount()).isEqualTo(1_000);
				assertThat(lot.getExpireDate()).isEqualTo(TODAY.plusDays(7));
			});
		assertThat(restorationRepository.findByUseCancelOperationIdOrderByIdAsc(result.cancelOperationId()))
			.singleElement()
			.satisfies(restoration -> {
				assertThat(restoration.getExpireLotEntryId()).isNotNull();
				assertThat(restoration.getNewLotId()).isNotNull();
			});
	}

	@Test
	@DisplayName("다수 lot에 걸친 주문 사용의 부분 취소가 배치 조회로 정확히 복원된다")
	void cancelUseManyLotsNoExcessiveQueries() {
		// given
		var userId = 900050L;
		walletRepository.saveAndFlush(PointWallet.create(userId));
		for (var index = 0; index < 25; index++) {
			earnPoint(
				"earn-many-lots-" + index,
				userId,
				100,
				TODAY.plusDays(index + 1L),
				EarnType.EVENT
			);
		}
		var use = pointCommandUseCase.use(new UsePointCommand(
			"use-many-lots",
			userId,
			"order-many-lots",
			2_100,
			null
		)).result();
		var cancelCommand = new CancelUseCommand(
			"cancel-use-many-lots",
			userId,
			"order-many-lots",
			1_050,
			null
		);

		// when
		var result = pointCommandUseCase.cancelUse(cancelCommand).result();
		var replayed = pointCommandUseCase.cancelUse(cancelCommand).result();

		// then
		assertThat(result.originalUseOperationId()).isEqualTo(use.id());
		assertThat(result.cancelAmount()).isEqualTo(1_050);
		assertThat(result.restoredAmount()).isEqualTo(1_050);
		assertThat(result.cumulativeCancelledAmount()).isEqualTo(1_050);
		assertThat(result.remainingCancelableAmount()).isEqualTo(1_050);
		assertThat(result.availableBalance()).isEqualTo(1_450);
		assertThat(result.restorations())
			.hasSize(11)
			.allSatisfy(restore -> assertThat(restore.restoreType()).isEqualTo("ORIGINAL_EARN"))
			.extracting("restoredAmount")
			.containsExactly(
				100L, 100L, 100L, 100L, 100L, 100L, 100L, 100L, 100L, 100L, 50L
			);
		assertThat(replayed).isEqualTo(result);
		assertThat(restorationRepository.findByUseCancelOperationIdOrderByIdAsc(result.cancelOperationId())).hasSize(11);
	}

	@Test
	@DisplayName("사용 취소 누적 금액은 원 사용 금액을 초과할 수 없다")
	void cancelUseRejectsAmountOverRemainingCancelableAmount() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900008L));
		earnPoint("earn-cancel-over", 900008L, 1_000, TODAY.plusDays(30), EarnType.EVENT);
		var use = pointCommandUseCase.use(new UsePointCommand(
			"use-cancel-over",
			900008L,
			"order-cancel-over",
			500,
			null
		)).result();
		pointCommandUseCase.cancelUse(new CancelUseCommand(
			"cancel-use-over-first",
			900008L,
			"order-cancel-over",
			300,
			null
		)).result();

		// when & then
		assertPointException(
			() -> pointCommandUseCase.cancelUse(new CancelUseCommand(
				"cancel-use-over-second",
				900008L,
				"order-cancel-over",
				201,
				null
			)).result(),
			PointErrorCode.POINT_CANCEL_AMOUNT_EXCEEDED
		);
	}

	private PointLot createEarnLot(PointWallet wallet, long amount, LocalDate expireDate, LocalDateTime earnAt) {
		var balanceAfter = wallet.getAvailableBalance() + amount;
		var operation = operationRepository.saveAndFlush(PointOperation.earn(
			wallet.getId(),
			amount,
			balanceAfter,
			"포인트 적립",
			null,
			null,
			earnAt
		));
		var lot = lotRepository.saveAndFlush(PointLot.create(
			operation.getId(),
			wallet.getId(),
			amount,
			EarnType.EVENT,
			expireDate,
			earnAt
		));
		lotEntryRepository.saveAndFlush(PointLotEntry.earn(lot.getId(), operation.getId(), amount, amount, earnAt));
		wallet.increase(amount, expireDate);
		walletRepository.saveAndFlush(wallet);
		return lot;
	}

	private com.soohan530.freepoint.point.application.result.EarnPointResult earnPoint(
		String requestId,
		long userId,
		long amount,
		LocalDate expireDate,
		EarnType earnType
	) {
		return pointCommandUseCase.earn(new EarnPointCommand(requestId, userId, amount, expireDate, earnType, null)).result();
	}

	private com.soohan530.freepoint.point.application.result.EarnPointResult manualEarn(
		String requestId,
		long userId,
		long amount,
		LocalDate expireDate
	) {
		return pointCommandUseCase.manualEarn(new ManualEarnCommand(requestId, userId, amount, expireDate, null)).result();
	}

	private PointOperation usedExpiredPoint(long userId, long amount) {
		var wallet = walletRepository.saveAndFlush(PointWallet.create(userId));
		var earnOperation = operationRepository.saveAndFlush(PointOperation.earn(
			wallet.getId(),
			amount,
			amount,
			"포인트 적립",
			null,
			null,
			TRANSACTION_AT.minusDays(10)
		));
		var lot = lotRepository.saveAndFlush(PointLot.create(
			earnOperation.getId(),
			wallet.getId(),
			amount,
			EarnType.EVENT,
			TODAY.minusDays(1),
			TRANSACTION_AT.minusDays(10)
		));
		lotEntryRepository.saveAndFlush(PointLotEntry.earn(
			lot.getId(),
			earnOperation.getId(),
			amount,
			amount,
			TRANSACTION_AT.minusDays(10)
		));
		wallet.increase(amount, TODAY.minusDays(1));
		var useOperation = operationRepository.saveAndFlush(PointOperation.use(
			wallet.getId(),
			amount,
			0,
			"주문 order-expired 포인트 사용",
			null,
			null,
			"order-expired-" + userId,
			TRANSACTION_AT.minusDays(5)
		));
		lot.use(amount);
		lotRepository.saveAndFlush(lot);
		lotEntryRepository.saveAndFlush(PointLotEntry.use(
			lot.getId(),
			useOperation.getId(),
			amount,
			lot.getRemainingAmount(),
			TRANSACTION_AT.minusDays(5)
		));
		wallet.decrease(amount);
		wallet.refreshNextExpireDate(TODAY.minusDays(1));
		walletRepository.saveAndFlush(wallet);
		return useOperation;
	}

	private void seedPolicies() {
		policyRepository.saveAndFlush(PointPolicy.create(
			PolicyKey.MAX_EARN_AMOUNT_PER_REQUEST,
			100_000,
			TRANSACTION_AT.minusDays(1),
			null,
			"1회 적립 한도"
		));
		policyRepository.saveAndFlush(PointPolicy.create(
			PolicyKey.MAX_BALANCE_PER_USER,
			200_000,
			TRANSACTION_AT.minusDays(1),
			null,
			"회원 보유 한도"
		));
		policyRepository.saveAndFlush(PointPolicy.create(
			PolicyKey.USE_CANCEL_EXPIRED_RESTORE_DAYS,
			7,
			TRANSACTION_AT.minusDays(1),
			null,
			"만료 포인트 사용 취소 보상 적립 유효일"
		));
	}

	private void assertPointException(Runnable runnable, PointErrorCode errorCode) {
		assertThatThrownBy(runnable::run)
			.isInstanceOf(PointApplicationException.class)
			.extracting("errorCode")
			.isEqualTo(errorCode);
	}

	@TestConfiguration
	static class FixedClockConfiguration {

		@Bean
		@Primary
		Clock fixedPointClock() {
			return Clock.fixed(TRANSACTION_AT.atZone(ZONE).toInstant(), ZONE);
		}
	}
}
