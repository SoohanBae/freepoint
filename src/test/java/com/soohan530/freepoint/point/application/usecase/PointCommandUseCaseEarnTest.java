package com.soohan530.freepoint.point.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.soohan530.freepoint.point.application.command.EarnPointCommand;
import com.soohan530.freepoint.point.application.command.ManualEarnCommand;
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
import java.time.Instant;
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
class PointCommandUseCaseEarnTest {

	private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final LocalDateTime TRANSACTION_AT = LocalDateTime.of(2026, 6, 23, 10, 30);
	private static final LocalDate TODAY = LocalDate.of(2026, 6, 23);

	@Autowired
	private PointCommandUseCase pointCommandUseCase;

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
		seedPolicies(100_000, 200_000);
	}

	@Test
	@DisplayName("일반 적립은 거래 원장과 lot 원장과 지갑 스냅샷을 함께 갱신한다")
	void earnCreatesLedgerLotEntryAndWalletSnapshot() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900016L));
		var expireDate = LocalDate.of(2027, 1, 1);

		// when
		var result = pointCommandUseCase.earn(new EarnPointCommand(
			"earn-req-1",
			900016L,
			1_000,
			expireDate,
			EarnType.EVENT,
			"memo"
		)).result();

		// then
		assertThat(result.userId()).isEqualTo(900016L);
		assertThat(result.amount()).isEqualTo(1_000);
		assertThat(result.earnType()).isEqualTo(EarnType.EVENT);
		assertThat(result.availableBalance()).isEqualTo(1_000);
		assertThat(result.expireDate()).isEqualTo(expireDate);
		assertThat(result.transactionAt()).isEqualTo(TRANSACTION_AT);

		var wallet = walletRepository.findByUserId(900016L).orElseThrow();
		assertThat(wallet.getAvailableBalance()).isEqualTo(1_000);
		assertThat(wallet.getNextExpireDate()).isEqualTo(expireDate);
		assertThat(operationRepository.count()).isEqualTo(1);
		assertThat(lotRepository.count()).isEqualTo(1);
		assertThat(lotEntryRepository.count()).isEqualTo(1);
		assertThat(idempotencyRepository.count()).isEqualTo(1);

		var operation = operationRepository.findById(result.id()).orElseThrow();
		assertThat(operation.getTransactionType()).isEqualTo(TransactionType.EARN);
		assertThat(operation.getAmount()).isEqualTo(1_000);
		assertThat(operation.getBalanceAfter()).isEqualTo(1_000);

		var lot = lotRepository.findByPointOperationId(result.id()).orElseThrow();
		assertThat(lot.getOriginalAmount()).isEqualTo(1_000);
		assertThat(lot.getRemainingAmount()).isEqualTo(1_000);
		assertThat(lot.getExpireDate()).isEqualTo(expireDate);

		var entry = lotEntryRepository.findAll().getFirst();
		assertThat(entry.getPointOperationId()).isEqualTo(result.id());
		assertThat(entry.getPointLotId()).isEqualTo(lot.getId());
		assertThat(entry.getAmount()).isEqualTo(1_000);
		assertThat(entry.getLotBalanceAfter()).isEqualTo(1_000);
	}

	@Test
	@DisplayName("적립 만료일을 생략하면 거래일 기준 365일 뒤를 적용한다")
	void earnAppliesDefaultExpireDate() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900020L));

		// when
		var result = pointCommandUseCase.earn(new EarnPointCommand(
			"earn-req-default-expire",
			900020L,
			500,
			null,
			EarnType.PURCHASE_REWARD,
			null
		)).result();

		// then
		assertThat(result.expireDate()).isEqualTo(TRANSACTION_AT.toLocalDate().plusDays(365));
		assertThat(lotRepository.findByPointOperationId(result.id()))
			.hasValueSatisfying(lot -> assertThat(lot.getExpireDate()).isEqualTo(LocalDate.of(2027, 6, 23)));
	}

	@Test
	@DisplayName("만료일은 오늘보다 이후이고 5년 미만이어야 한다")
	void earnRejectsInvalidExpireDateBoundary() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900022L));

		// when & then
		assertPointException(
			() -> pointCommandUseCase.earn(new EarnPointCommand(
				"earn-req-expire-today",
				900022L,
				100,
				TODAY,
				EarnType.EVENT,
				null
			)).result(),
			PointErrorCode.INVALID_EXPIRE_DATE
		);
		assertPointException(
			() -> pointCommandUseCase.earn(new EarnPointCommand(
				"earn-req-expire-five-years",
				900022L,
				100,
				TODAY.plusYears(5),
				EarnType.EVENT,
				null
			)).result(),
			PointErrorCode.INVALID_EXPIRE_DATE
		);
		assertThat(operationRepository.count()).isZero();
	}

	@Test
	@DisplayName("1회 적립 한도를 넘으면 거래를 만들지 않는다")
	void earnRejectsAmountAbovePolicyLimit() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900017L));

		// when & then
		assertPointException(
			() -> pointCommandUseCase.earn(new EarnPointCommand(
				"earn-req-amount-limit",
				900017L,
				100_001,
				TODAY.plusDays(1),
				EarnType.EVENT,
				null
			)).result(),
			PointErrorCode.POINT_POLICY_VIOLATION
		);
		assertNoEarnRowsWereCreated();
	}

	@Test
	@DisplayName("적립 후 보유 한도를 넘으면 거래를 만들지 않는다")
	void earnRejectsBalanceAbovePolicyLimit() {
		// given
		policyRepository.deleteAll();
		seedPolicies(100_000, 1_200);
		var wallet = walletRepository.saveAndFlush(PointWallet.create(900018L));
		wallet.increase(1_000, TODAY.plusDays(10));
		walletRepository.saveAndFlush(wallet);

		// when & then
		assertPointException(
			() -> pointCommandUseCase.earn(new EarnPointCommand(
				"earn-req-balance-limit",
				900018L,
				300,
				TODAY.plusDays(20),
				EarnType.EVENT,
				null
			)).result(),
			PointErrorCode.POINT_POLICY_VIOLATION
		);
		assertThat(operationRepository.count()).isZero();
		assertThat(idempotencyRepository.count()).isZero();
	}

	@Test
	@DisplayName("같은 적립 요청을 다시 보내면 새 거래 없이 기존 적립 결과를 반환한다")
	void earnReplaysSameRequestIdWithSameFields() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900021L));
		var command = new EarnPointCommand(
			"earn-req-idempotent",
			900021L,
			700,
			TODAY.plusDays(30),
			EarnType.REVIEW_REWARD,
			null
		);

		// when
		var first = pointCommandUseCase.earn(command).result();
		var second = pointCommandUseCase.earn(command).result();

		// then
		assertThat(second.id()).isEqualTo(first.id());
		assertThat(second.availableBalance()).isEqualTo(700);
		assertThat(operationRepository.count()).isEqualTo(1);
		assertThat(lotRepository.count()).isEqualTo(1);
		assertThat(lotEntryRepository.count()).isEqualTo(1);
		assertThat(idempotencyRepository.count()).isEqualTo(1);
	}

	@Test
	@DisplayName("같은 requestId에 다른 적립 필드가 오면 충돌한다")
	void earnRejectsSameRequestIdWithDifferentFields() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900019L));
		pointCommandUseCase.earn(new EarnPointCommand(
			"earn-req-conflict",
			900019L,
			700,
			TODAY.plusDays(30),
			EarnType.EVENT,
			null
		)).result();

		// when & then
		assertPointException(
			() -> pointCommandUseCase.earn(new EarnPointCommand(
				"earn-req-conflict",
				900019L,
				701,
				TODAY.plusDays(30),
				EarnType.EVENT,
				null
			)).result(),
			PointErrorCode.REQUEST_ID_ALREADY_USED
		);
		assertThat(operationRepository.count()).isEqualTo(1);
	}

	@Test
	@DisplayName("관리자 수기 지급은 MANUAL 적립 lot으로 저장한다")
	void manualEarnStoresManualEarnType() {
		// given
		walletRepository.saveAndFlush(PointWallet.create(900026L));

		// when
		var result = pointCommandUseCase.manualEarn(new ManualEarnCommand(
			"manual-earn-req-1",
			900026L,
			1_500,
			TODAY.plusDays(90),
			"admin memo"
		)).result();

		// then
		assertThat(result.earnType()).isEqualTo(EarnType.MANUAL);
		assertThat(lotRepository.findByPointOperationId(result.id()))
			.hasValueSatisfying(lot -> assertThat(lot.getEarnType()).isEqualTo(EarnType.MANUAL));
		assertThat(idempotencyRepository.findByTransactionTypeAndRequestId(TransactionType.EARN, "manual-earn-req-1"))
			.isPresent();
	}

	@Test
	@DisplayName("적립 전 만료 대상 잔액을 먼저 정산한다")
	void earnSettlesDueExpirationBeforeBalanceValidation() {
		// given
		var wallet = walletRepository.saveAndFlush(PointWallet.create(900023L));
		var expiredOperation = operationRepository.saveAndFlush(PointOperation.earn(
			wallet.getId(),
			1_000,
			1_000,
			"포인트 적립",
			null,
			null,
			TRANSACTION_AT.minusDays(10)
		));
		var expiredLot = lotRepository.saveAndFlush(PointLot.create(
			expiredOperation.getId(),
			wallet.getId(),
			1_000,
			EarnType.EVENT,
			TODAY,
			TRANSACTION_AT.minusDays(10)
		));
		lotEntryRepository.saveAndFlush(PointLotEntry.earn(
			expiredLot.getId(),
			expiredOperation.getId(),
			1_000,
			1_000,
			TRANSACTION_AT.minusDays(10)
		));
		wallet.increase(1_000, TODAY);
		walletRepository.saveAndFlush(wallet);

		// when
		var result = pointCommandUseCase.earn(new EarnPointCommand(
			"earn-req-after-expire",
			900023L,
			500,
			TODAY.plusDays(60),
			EarnType.EVENT,
			null
		)).result();

		// then
		assertThat(result.availableBalance()).isEqualTo(500);
		assertThat(walletRepository.findByUserId(900023L))
			.hasValueSatisfying(found -> {
				assertThat(found.getAvailableBalance()).isEqualTo(500);
				assertThat(found.getNextExpireDate()).isEqualTo(TODAY.plusDays(60));
			});
		assertThat(operationRepository.findAll())
			.extracting(PointOperation::getTransactionType)
			.containsExactlyInAnyOrder(TransactionType.EARN, TransactionType.EXPIRE, TransactionType.EARN);
		assertThat(lotRepository.findById(expiredLot.getId()))
			.hasValueSatisfying(lot -> assertThat(lot.getRemainingAmount()).isZero());
	}

	private void seedPolicies(long maxEarnAmount, long maxBalance) {
		policyRepository.saveAndFlush(PointPolicy.create(
			PolicyKey.MAX_EARN_AMOUNT_PER_REQUEST,
			maxEarnAmount,
			TRANSACTION_AT.minusDays(1),
			null,
			"1회 적립 한도"
		));
		policyRepository.saveAndFlush(PointPolicy.create(
			PolicyKey.MAX_BALANCE_PER_USER,
			maxBalance,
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

	private void assertNoEarnRowsWereCreated() {
		assertThat(operationRepository.count()).isZero();
		assertThat(lotRepository.count()).isZero();
		assertThat(lotEntryRepository.count()).isZero();
		assertThat(idempotencyRepository.count()).isZero();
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
