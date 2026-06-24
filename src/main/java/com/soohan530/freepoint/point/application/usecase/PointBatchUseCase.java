package com.soohan530.freepoint.point.application.usecase;

import com.soohan530.freepoint.point.application.result.BatchExecutionResult;
import com.soohan530.freepoint.point.application.service.ExpirationService;
import com.soohan530.freepoint.point.application.service.PointBatchService;
import com.soohan530.freepoint.point.application.service.PointWalletTransaction;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PointBatchUseCase {

	private static final Logger log = LoggerFactory.getLogger(PointBatchUseCase.class);

	private final PointBatchService pointBatchService;
	private final PointWalletTransaction pointWalletTransaction;
	private final ExpirationService expirationService;
	private final Clock clock;

	public PointBatchUseCase(
		PointBatchService pointBatchService,
		PointWalletTransaction pointWalletTransaction,
		ExpirationService expirationService,
		Clock clock
	) {
		this.pointBatchService = pointBatchService;
		this.pointWalletTransaction = pointWalletTransaction;
		this.expirationService = expirationService;
		this.clock = clock;
	}

	public BatchExecutionResult runScheduledExpire() {
		var time = currentBatchTime();
		var dueWalletIds = pointBatchService.findDueWalletIds(time.executionDate());
		pointBatchService.recordExpireScope(time.executionDate(), dueWalletIds);
		var result = expireDueWallets(dueWalletIds, time);
		log.info(
			"Point scheduled expiration batch finished. executionDate={}, targetWalletCount={}, "
				+ "processedCount={}, failedCount={}",
			time.executionDate(),
			dueWalletIds.size(),
			result.processedCount(),
			result.failedCount()
		);
		return result;
	}

	private BatchExecutionResult expireDueWallets(List<Long> walletIds, BatchTime time) {
		var processedCount = 0L;
		var failedCount = 0L;
		for (var walletId : walletIds) {
			try {
				if (expireWallet(walletId, time)) {
					processedCount++;
				}
			} catch (RuntimeException exception) {
				failedCount++;
				log.warn("Point expiration batch failed. walletId={}", walletId, exception);
			}
		}
		return new BatchExecutionResult(processedCount, failedCount);
	}

	private boolean expireWallet(Long walletId, BatchTime time) {
		var result = pointWalletTransaction.executeByWalletId(
			walletId,
			wallet -> expirationService.expireWalletIfDue(
				wallet,
				time.executionDate(),
				time.transactionAt()
			)
		);
		return result.expiredLotCount() > 0;
	}

	public BatchExecutionResult reconcileWallets(LocalDate currentDate, List<Long> walletIds) {
		return pointBatchService.reconcileWallets(currentDate, walletIds);
	}

	public void runScheduledReconcile() {
		var today = currentBatchTime().executionDate();
		var walletIds = pointBatchService.findRecordedExpireScope(today).orElse(List.of());
		if (walletIds.isEmpty()) {
			log.info(
				"Point scheduled reconciliation batch skipped. executionDate={}, reason=no expire scope",
				today
			);
			return;
		}
		var reconcileResult = reconcileWallets(today, walletIds);
		log.info(
			"Point scheduled reconciliation batch finished. executionDate={}, checkedCount={}, mismatchCount={}",
			today,
			reconcileResult.processedCount(),
			reconcileResult.failedCount()
		);
	}

	public void runScheduledBatch() {
		runScheduledExpire();
		runScheduledReconcile();
	}

	private BatchTime currentBatchTime() {
		Instant instant = clock.instant();
		var transactionAt = LocalDateTime.ofInstant(instant, clock.getZone());
		return new BatchTime(transactionAt.toLocalDate(), transactionAt);
	}

	private record BatchTime(LocalDate executionDate, LocalDateTime transactionAt) {
	}
}
