package com.soohan530.freepoint.point.infrastructure.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.soohan530.freepoint.point.domain.model.PointIdempotency;
import com.soohan530.freepoint.point.domain.model.PointOperation;
import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.domain.type.TransactionType;
import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@DataJpaTest
class PointJpaMappingTest {

	private static final LocalDateTime TRANSACTION_AT = LocalDateTime.of(2026, 6, 23, 10, 0);

	@Autowired
	private PointWalletRepository walletRepository;

	@Autowired
	private PointOperationRepository operationRepository;

	@Autowired
	private PointIdempotencyRepository idempotencyRepository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	@DisplayName("USE operation의 order_id는 유일하다")
	void useOperationOrderIdMustBeUnique() {
		// given
		var wallet = walletRepository.saveAndFlush(PointWallet.create(1L));
		operationRepository.saveAndFlush(
			PointOperation.use(wallet.getId(), 100, 900, "사용", null, null, "order-1", TRANSACTION_AT)
		);

		// when & then
		assertThatThrownBy(() -> operationRepository.saveAndFlush(
			PointOperation.use(wallet.getId(), 200, 700, "사용", null, null, "order-1", TRANSACTION_AT.plusSeconds(1))
		)).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	@DisplayName("멱등키는 transaction_type과 request_id 범위에서 유일하다")
	void idempotencyScopeRequestMustBeUnique() {
		// given
		var wallet = walletRepository.saveAndFlush(PointWallet.create(1L));
		var firstOperation = operationRepository.saveAndFlush(
			PointOperation.earn(wallet.getId(), 1_000, 1_000, "적립", null, null, TRANSACTION_AT)
		);
		var secondOperation = operationRepository.saveAndFlush(
			PointOperation.earn(wallet.getId(), 500, 1_500, "적립", null, null, TRANSACTION_AT.plusSeconds(1))
		);
		idempotencyRepository.saveAndFlush(PointIdempotency.create(TransactionType.EARN, "req-1", firstOperation.getId()));

		// when & then
		assertThatThrownBy(() -> idempotencyRepository.saveAndFlush(
			PointIdempotency.create(TransactionType.EARN, "req-1", secondOperation.getId())
		)).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	@DisplayName("같은 회원 지갑의 비관 락은 병렬 금액 변경을 직렬화한다")
	void walletPessimisticLockSerializesConcurrentBalanceChanges() throws Exception {
		// given
		walletRepository.saveAndFlush(PointWallet.create(999002L));
		var firstLocked = new CountDownLatch(1);
		var releaseFirst = new CountDownLatch(1);
		var secondCompleted = new CountDownLatch(1);
		var secondReadBeforeRelease = new AtomicBoolean(false);
		var failure = new AtomicReference<Throwable>();
		var executor = Executors.newFixedThreadPool(2);
		var transactionTemplate = new TransactionTemplate(transactionManager);

		// when
		var first = executor.submit(() -> {
			try {
				transactionTemplate.executeWithoutResult(status -> {
					var wallet = walletRepository.findByUserIdForUpdate(999002L).orElseThrow();
					firstLocked.countDown();
					await(releaseFirst);
					wallet.increase(100, null);
				});
			} catch (Throwable throwable) {
				failure.compareAndSet(null, throwable);
			}
		});
		var second = executor.submit(() -> {
			try {
				await(firstLocked);
				transactionTemplate.executeWithoutResult(status -> {
					var wallet = walletRepository.findByUserIdForUpdate(999002L).orElseThrow();
					secondReadBeforeRelease.set(releaseFirst.getCount() > 0);
					wallet.increase(50, null);
				});
				secondCompleted.countDown();
			} catch (Throwable throwable) {
				failure.compareAndSet(null, throwable);
			}
		});
		assertThat(firstLocked.await(2, TimeUnit.SECONDS)).isTrue();
		assertThat(secondCompleted.await(200, TimeUnit.MILLISECONDS)).isFalse();
		releaseFirst.countDown();
		first.get(2, TimeUnit.SECONDS);
		second.get(2, TimeUnit.SECONDS);
		executor.shutdownNow();

		// then
		assertThat(failure.get()).isNull();
		assertThat(secondReadBeforeRelease).isFalse();
		assertThat(walletRepository.findByUserId(999002L))
			.hasValueSatisfying(wallet -> assertThat(wallet.getAvailableBalance()).isEqualTo(150));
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
}
