package com.soohan530.freepoint.point.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import com.soohan530.freepoint.point.domain.model.PointLot;
import com.soohan530.freepoint.point.domain.model.PointLotEntry;
import com.soohan530.freepoint.point.domain.model.PointOperation;
import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.domain.type.EarnType;
import com.soohan530.freepoint.point.domain.type.TransactionType;
import com.soohan530.freepoint.point.infrastructure.repository.PointIdempotencyRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotEntryRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointOperationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointUseCancelRestorationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointWalletRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
class PointBatchConcurrencyTest {

	private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
	private static final LocalDateTime TRANSACTION_AT = LocalDateTime.of(2026, 6, 23, 10, 30);
	private static final LocalDate TODAY = LocalDate.of(2026, 6, 23);

	@Autowired
	private PointQueryUseCase pointQueryUseCase;

	@Autowired
	private PointBatchUseCase pointBatchUseCase;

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

	@BeforeEach
	void setUp() {
		restorationRepository.deleteAll();
		idempotencyRepository.deleteAll();
		lotEntryRepository.deleteAll();
		lotRepository.deleteAll();
		operationRepository.deleteAll();
		walletRepository.deleteAll();
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	@DisplayName("같은 회원의 잔액 조회 지연 정산과 만료 배치가 동시에 실행되면 만료 거래가 중복되지 않는다")
	void concurrentBalanceQueryAndBatchExpireDoNotDuplicateExpiration() throws Exception {
		// given
		var wallet = walletRepository.saveAndFlush(PointWallet.create(900012L));
		createEarnLot(wallet, 500, TODAY, TRANSACTION_AT.minusDays(5));

		var threadsReady = new CountDownLatch(2);
		var start = new CountDownLatch(1);
		var done = new CountDownLatch(2);
		var failure = new AtomicReference<Throwable>();
		var executor = Executors.newFixedThreadPool(2);

		// when
		executor.submit(() -> runSafely(threadsReady, start, done, failure,
			() -> pointQueryUseCase.getBalance(900012L)));
		executor.submit(() -> runSafely(threadsReady, start, done, failure,
			pointBatchUseCase::runScheduledExpire));
		assertThat(threadsReady.await(2, TimeUnit.SECONDS)).isTrue();
		start.countDown();
		assertThat(done.await(5, TimeUnit.SECONDS)).isTrue();
		executor.shutdownNow();

		// then
		assertThat(failure.get()).isNull();
		assertThat(walletRepository.findByUserId(900012L))
			.hasValueSatisfying(found -> assertThat(found.getAvailableBalance()).isZero());
		assertThat(operationRepository.findAll())
			.filteredOn(operation -> operation.getTransactionType() == TransactionType.EXPIRE)
			.hasSize(1);
	}

	private void runSafely(
		CountDownLatch threadsReady,
		CountDownLatch start,
		CountDownLatch done,
		AtomicReference<Throwable> failure,
		Runnable task
	) {
		try {
			threadsReady.countDown();
			await(start);
			task.run();
		} catch (Throwable throwable) {
			failure.compareAndSet(null, throwable);
		} finally {
			done.countDown();
		}
	}

	private void createEarnLot(PointWallet wallet, long amount, LocalDate expireDate, LocalDateTime earnAt) {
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
