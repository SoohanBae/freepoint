package com.soohan530.freepoint.point.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import com.soohan530.freepoint.point.application.command.UsePointCommand;
import com.soohan530.freepoint.point.application.exception.PointApplicationException;
import com.soohan530.freepoint.point.application.exception.PointErrorCode;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
class PointCommandUseCaseConcurrencyTest {

	private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final LocalDateTime TRANSACTION_AT = LocalDateTime.of(2026, 6, 23, 10, 30);
	private static final LocalDate TODAY = LocalDate.of(2026, 6, 23);
	private static final long USER_ID = 900013L;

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
		seedPolicies();
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	@DisplayName("잔액보다 큰 두 사용 요청을 동시에 내면 하나만 성공하고 잔액은 음수가 되지 않는다")
	void concurrentUseRequestsAllowAtMostOneSuccess() throws Exception {
		// given
		walletRepository.saveAndFlush(PointWallet.create(USER_ID));
		pointCommandUseCase.earn(new com.soohan530.freepoint.point.application.command.EarnPointCommand(
			"earn-concurrent-use",
			USER_ID,
			1_000,
			TODAY.plusDays(30),
			EarnType.EVENT,
			null
		)).result();

		var threadsReady = new CountDownLatch(2);
		var start = new CountDownLatch(1);
		var done = new CountDownLatch(2);
		var successCount = new AtomicInteger(0);
		var balanceNotEnoughCount = new AtomicInteger(0);
		var unexpectedFailure = new AtomicReference<Throwable>();
		var executor = Executors.newFixedThreadPool(2);

		// when
		executor.submit(() -> runUseSafely(
			threadsReady,
			start,
			done,
			successCount,
			balanceNotEnoughCount,
			unexpectedFailure,
			new UsePointCommand("use-concurrent-1", USER_ID, "order-concurrent-1", 800, null)
		));
		executor.submit(() -> runUseSafely(
			threadsReady,
			start,
			done,
			successCount,
			balanceNotEnoughCount,
			unexpectedFailure,
			new UsePointCommand("use-concurrent-2", USER_ID, "order-concurrent-2", 800, null)
		));
		assertThat(threadsReady.await(2, TimeUnit.SECONDS)).isTrue();
		start.countDown();
		assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
		executor.shutdownNow();

		// then
		assertThat(unexpectedFailure.get()).isNull();
		assertThat(successCount.get()).isEqualTo(1);
		assertThat(balanceNotEnoughCount.get()).isEqualTo(1);
		assertThat(walletRepository.findByUserId(USER_ID))
			.hasValueSatisfying(wallet -> assertThat(wallet.getAvailableBalance()).isEqualTo(200));
		assertThat(operationRepository.findAll())
			.filteredOn(operation -> operation.getTransactionType() == TransactionType.USE)
			.hasSize(1);
	}

	private void runUseSafely(
		CountDownLatch threadsReady,
		CountDownLatch start,
		CountDownLatch done,
		AtomicInteger successCount,
		AtomicInteger balanceNotEnoughCount,
		AtomicReference<Throwable> unexpectedFailure,
		UsePointCommand command
	) {
		try {
			threadsReady.countDown();
			await(start);
			pointCommandUseCase.use(command).result();
			successCount.incrementAndGet();
		} catch (PointApplicationException exception) {
			if (exception.getErrorCode() == PointErrorCode.POINT_BALANCE_NOT_ENOUGH) {
				balanceNotEnoughCount.incrementAndGet();
			} else {
				unexpectedFailure.compareAndSet(null, exception);
			}
		} catch (Throwable throwable) {
			unexpectedFailure.compareAndSet(null, throwable);
		} finally {
			done.countDown();
		}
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

	private void await(CountDownLatch latch) {
		try {
			if (!latch.await(2, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Timed out waiting for latch.");
			}
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(exception);
		}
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
