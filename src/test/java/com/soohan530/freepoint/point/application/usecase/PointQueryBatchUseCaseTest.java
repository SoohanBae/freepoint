package com.soohan530.freepoint.point.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import com.soohan530.freepoint.point.application.result.ExpireWalletResult;
import com.soohan530.freepoint.point.application.service.ExpirationService;
import com.soohan530.freepoint.point.application.service.PointWalletTransaction;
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
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@SpringBootTest
class PointQueryBatchUseCaseTest {

	private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final LocalDateTime TRANSACTION_AT = LocalDateTime.of(2026, 6, 23, 10, 30);
	private static final LocalDate TODAY = LocalDate.of(2026, 6, 23);

	@Autowired
	private PointQueryUseCase pointQueryUseCase;

	@Autowired
	private PointBatchUseCase pointBatchUseCase;

	@Autowired
	private PointWalletTransaction pointWalletTransaction;

	@Autowired
	private ExpirationService expirationService;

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
	@DisplayName("잔액 조회는 가장 빠른 만료일이 오늘이면 먼저 만료 정산한 뒤 30일 내 만료 예정액을 계산한다")
	void balanceQuerySettlesDueExpirationAndCalculatesExpiringAmount() {
		// given
		var wallet = walletRepository.saveAndFlush(PointWallet.create(900029L));
		var expiredLot = createEarnLot(wallet, 1_000, TODAY, TRANSACTION_AT.minusDays(10));
		createEarnLot(wallet, 500, TODAY.plusDays(10), TRANSACTION_AT.minusDays(5));
		createEarnLot(wallet, 700, TODAY.plusDays(31), TRANSACTION_AT.minusDays(3));

		// when
		var result = pointQueryUseCase.getBalance(900029L);

		// then
		assertThat(result.availableBalance()).isEqualTo(1_200);
		assertThat(result.nextExpireDate()).isEqualTo(TODAY.plusDays(10));
		assertThat(result.expiringAmountIn30Days()).isEqualTo(500);
		assertThat(lotRepository.findById(expiredLot.getId()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isZero());
		assertThat(operationRepository.findAll())
			.extracting(PointOperation::getTransactionType)
			.contains(TransactionType.EXPIRE);
	}

	@Test
	@DisplayName("정기 배치 대사는 만료 대상 지갑 범위만 검사한다")
	void scheduledBatchReconcilesDueWalletScopeOnly() {
		// given
		var dueWallet = walletRepository.saveAndFlush(PointWallet.create(900003L));
		createEarnLot(dueWallet, 400, TODAY, TRANSACTION_AT.minusDays(10));
		var mismatchWallet = walletRepository.saveAndFlush(PointWallet.create(900004L));
		createEarnLot(mismatchWallet, 500, TODAY.plusDays(10), TRANSACTION_AT.minusDays(3));
		mismatchWallet.increase(10, TODAY.plusDays(10));
		walletRepository.saveAndFlush(mismatchWallet);

		// when
		pointBatchUseCase.runScheduledBatch();

		// then
		assertThat(walletRepository.findByUserId(900003L))
			.hasValueSatisfying(wallet -> assertThat(wallet.getAvailableBalance()).isZero());
		var scopedResult = pointBatchUseCase.reconcileWallets(TODAY, List.of(dueWallet.getId()));
		assertThat(scopedResult.processedCount()).isEqualTo(1);
		assertThat(scopedResult.failedCount()).isZero();
		var fullResult = pointBatchUseCase.reconcileWallets(TODAY, null);
		assertThat(fullResult.processedCount()).isEqualTo(2);
		assertThat(fullResult.failedCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("정기 만료 UseCase는 대상 지갑을 회원 단위 트랜잭션으로 만료 정산한다")
	void batchExpireSettlesDueWallets() {
		// given
		var dueWallet = walletRepository.saveAndFlush(PointWallet.create(900001L));
		var expiredLot = createEarnLot(dueWallet, 400, TODAY, TRANSACTION_AT.minusDays(10));
		var futureWallet = walletRepository.saveAndFlush(PointWallet.create(900002L));
		createEarnLot(futureWallet, 300, TODAY.plusDays(5), TRANSACTION_AT.minusDays(5));

		// when
		var result = pointBatchUseCase.runScheduledExpire();

		// then
		assertThat(result.processedCount()).isEqualTo(1);
		assertThat(result.failedCount()).isZero();
		assertThat(walletRepository.findByUserId(900001L))
			.hasValueSatisfying(wallet -> {
				assertThat(wallet.getAvailableBalance()).isZero();
				assertThat(wallet.getNextExpireDate()).isNull();
			});
		assertThat(walletRepository.findByUserId(900002L))
			.hasValueSatisfying(wallet -> assertThat(wallet.getAvailableBalance()).isEqualTo(300));
		assertThat(lotRepository.findById(expiredLot.getId()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isZero());
	}

	@Test
	@DisplayName("회원 단위 만료는 대상 lot마다 만료 거래를 만들고 지갑 스냅샷을 갱신한다")
	void expireWalletCreatesExpirationOperationForEachDueLot() {
		// given
		var wallet = walletRepository.saveAndFlush(PointWallet.create(900024L));
		var firstExpiredLot = createEarnLot(wallet, 100, TODAY.minusDays(1), TRANSACTION_AT.minusDays(10));
		var secondExpiredLot = createEarnLot(wallet, 200, TODAY, TRANSACTION_AT.minusDays(8));
		var futureLot = createEarnLot(wallet, 500, TODAY.plusDays(5), TRANSACTION_AT.minusDays(5));

		// when
		var result = expireWallet(wallet.getId(), TODAY);

		// then
		assertThat(result.walletId()).isEqualTo(wallet.getId());
		assertThat(result.userId()).isEqualTo(900024L);
		assertThat(result.expiredLotCount()).isEqualTo(2);
		assertThat(result.expiredAmount()).isEqualTo(300);
		assertThat(result.availableBalance()).isEqualTo(500);
		assertThat(result.nextExpireDate()).isEqualTo(TODAY.plusDays(5));
		assertThat(result.transactionAt()).isEqualTo(TRANSACTION_AT);

		assertThat(lotRepository.findById(firstExpiredLot.getId()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isZero());
		assertThat(lotRepository.findById(secondExpiredLot.getId()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isZero());
		assertThat(lotRepository.findById(futureLot.getId()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isEqualTo(500));
		assertThat(walletRepository.findById(wallet.getId()))
			.hasValueSatisfying(found -> {
				assertThat(found.getAvailableBalance()).isEqualTo(500);
				assertThat(found.getNextExpireDate()).isEqualTo(TODAY.plusDays(5));
			});

		var expireOperations = operationRepository.findAll()
			.stream()
			.filter(operation -> operation.getTransactionType() == TransactionType.EXPIRE)
			.sorted(java.util.Comparator.comparing(PointOperation::getId))
			.toList();
		assertThat(expireOperations)
			.extracting(PointOperation::getAmount, PointOperation::getBalanceAfter)
			.containsExactly(
				org.assertj.core.groups.Tuple.tuple(-100L, 700L),
				org.assertj.core.groups.Tuple.tuple(-200L, 500L)
			);
		var expireEntries = lotEntryRepository.findAll()
			.stream()
			.filter(entry -> entry.getTransactionType() == TransactionType.EXPIRE)
			.sorted(java.util.Comparator.comparing(PointLotEntry::getId))
			.toList();
		assertThat(expireEntries)
			.extracting(PointLotEntry::getPointLotId, PointLotEntry::getAmount, PointLotEntry::getLotBalanceAfter)
			.containsExactly(
				org.assertj.core.groups.Tuple.tuple(firstExpiredLot.getId(), -100L, 0L),
				org.assertj.core.groups.Tuple.tuple(secondExpiredLot.getId(), -200L, 0L)
			);
		assertThat(idempotencyRepository.count()).isZero();
	}

	@Test
	@DisplayName("회원 단위 만료는 대상 lot이 없으면 새 원장 없이 현재 스냅샷을 반환한다")
	void expireWalletReturnsCurrentSnapshotWhenNoDueLotExists() {
		// given
		var wallet = walletRepository.saveAndFlush(PointWallet.create(900025L));
		createEarnLot(wallet, 300, TODAY.plusDays(5), TRANSACTION_AT.minusDays(5));

		// when
		var result = expireWallet(wallet.getId(), TODAY);

		// then
		assertThat(result.expiredLotCount()).isZero();
		assertThat(result.expiredAmount()).isZero();
		assertThat(result.availableBalance()).isEqualTo(300);
		assertThat(result.nextExpireDate()).isEqualTo(TODAY.plusDays(5));
		assertThat(operationRepository.findAll())
			.extracting(PointOperation::getTransactionType)
			.containsOnly(TransactionType.EARN);
		assertThat(lotEntryRepository.findAll())
			.extracting(PointLotEntry::getTransactionType)
			.containsOnly(TransactionType.EARN);
	}

	@Test
	@DisplayName("정합성 확인은 스냅샷 불일치를 보고만 하고 데이터를 보정하지 않는다")
	void reconcileReportsSnapshotMismatchWithoutCorrection() {
		// given
		var wallet = walletRepository.saveAndFlush(PointWallet.create(900030L));
		createEarnLot(wallet, 500, TODAY.plusDays(10), TRANSACTION_AT.minusDays(3));
		wallet.increase(10, TODAY.plusDays(10));
		walletRepository.saveAndFlush(wallet);

		// when
		var result = pointBatchUseCase.reconcileWallets(TODAY, null);

		// then
		assertThat(result.processedCount()).isEqualTo(1);
		assertThat(result.failedCount()).isEqualTo(1);
		assertThat(walletRepository.findByUserId(900030L))
			.hasValueSatisfying(found -> assertThat(found.getAvailableBalance()).isEqualTo(510));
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

	private ExpireWalletResult expireWallet(long walletId, LocalDate currentDate) {
		var transactionAt = TRANSACTION_AT;
		return pointWalletTransaction.executeByWalletId(walletId, wallet -> {
			var result = expirationService.expireWalletIfDue(wallet, currentDate, transactionAt);
			return new ExpireWalletResult(
				wallet.getId(),
				wallet.getUserId(),
				result.expiredLotCount(),
				result.expiredAmount(),
				result.availableBalance(),
				wallet.getNextExpireDate(),
				transactionAt
			);
		});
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

	@TestConfiguration
	static class FixedClockConfiguration {

		@Bean
		@Primary
		Clock fixedPointClock() {
			return Clock.fixed(TRANSACTION_AT.atZone(ZONE).toInstant(), ZONE);
		}
	}
}
