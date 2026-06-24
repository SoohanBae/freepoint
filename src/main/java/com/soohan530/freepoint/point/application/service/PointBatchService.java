package com.soohan530.freepoint.point.application.service;

import com.soohan530.freepoint.point.application.result.BatchExecutionResult;
import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointOperationRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointWalletRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PointBatchService {

	private static final Logger log = LoggerFactory.getLogger(PointBatchService.class);

	private final PointWalletRepository pointWalletRepository;
	private final PointLotRepository pointLotRepository;
	private final PointOperationRepository pointOperationRepository;
	private final Clock clock;
	private final AtomicReference<ExpireScope> lastExpireScope = new AtomicReference<>();

	public PointBatchService(
		PointWalletRepository pointWalletRepository,
		PointLotRepository pointLotRepository,
		PointOperationRepository pointOperationRepository,
		Clock clock
	) {
		this.pointWalletRepository = pointWalletRepository;
		this.pointLotRepository = pointLotRepository;
		this.pointOperationRepository = pointOperationRepository;
		this.clock = clock;
	}

	public List<Long> findDueWalletIds(LocalDate currentDate) {
		var today = currentDate != null ? currentDate : LocalDate.now(clock);
		return pointWalletRepository.findDueWalletIds(today);
	}

	public void recordExpireScope(LocalDate executionDate, List<Long> walletIds) {
		lastExpireScope.set(new ExpireScope(executionDate, List.copyOf(walletIds)));
	}

	public Optional<List<Long>> findRecordedExpireScope(LocalDate executionDate) {
		var scope = lastExpireScope.get();
		if (scope == null || !scope.executionDate().equals(executionDate)) {
			return Optional.empty();
		}
		return Optional.of(scope.walletIds());
	}

	public BatchExecutionResult reconcile(LocalDate currentDate) {
		return reconcileWallets(currentDate, null);
	}

	public BatchExecutionResult reconcileWallets(LocalDate currentDate, List<Long> walletIds) {
		var asOfDate = currentDate != null ? currentDate : LocalDate.now(clock);
		var checkedCount = 0L;
		var mismatchCount = 0L;
		var wallets = walletIds == null || walletIds.isEmpty()
			? pointWalletRepository.findAll()
			: pointWalletRepository.findAllById(walletIds);
		for (var wallet : wallets) {
			if (!isWalletConsistent(wallet, asOfDate)) {
				mismatchCount++;
			}
			checkedCount++;
		}
		log.info("Point reconciliation finished. checkedCount={}, mismatchCount={}", checkedCount, mismatchCount);
		return new BatchExecutionResult(checkedCount, mismatchCount);
	}

	private boolean isWalletConsistent(PointWallet wallet, LocalDate asOfDate) {
		var usableRemainingAmount = pointLotRepository.sumUsableRemainingAmount(wallet.getId(), asOfDate);
		var expectedNextExpireDate = pointLotRepository.findNextUsableExpireDate(wallet.getId(), asOfDate).orElse(null);
		var lotMismatchCount = pointLotRepository.countLotEntryAmountMismatches(wallet.getId());
		var useMismatchCount = pointOperationRepository.countUseOperationAmountMismatches(wallet.getId());
		var useCancelMismatchCount = pointOperationRepository.countUseCancelOperationAmountMismatches(wallet.getId());
		var consistent = wallet.getAvailableBalance() == usableRemainingAmount
			&& java.util.Objects.equals(wallet.getNextExpireDate(), expectedNextExpireDate)
			&& lotMismatchCount == 0
			&& useMismatchCount == 0
			&& useCancelMismatchCount == 0;
		if (!consistent) {
			log.warn(
				"Point reconciliation mismatch. walletId={}, actualBalance={}, expectedBalance={}, "
					+ "actualNextExpireDate={}, expectedNextExpireDate={}, lotMismatchCount={}, "
					+ "useMismatchCount={}, useCancelMismatchCount={}",
				wallet.getId(),
				wallet.getAvailableBalance(),
				usableRemainingAmount,
				wallet.getNextExpireDate(),
				expectedNextExpireDate,
				lotMismatchCount,
				useMismatchCount,
				useCancelMismatchCount
			);
		}
		return consistent;
	}

	private record ExpireScope(LocalDate executionDate, List<Long> walletIds) {
	}
}
