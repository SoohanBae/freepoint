package com.soohan530.freepoint.point.application.service;

import com.soohan530.freepoint.point.domain.model.PointWallet;
import com.soohan530.freepoint.point.domain.model.PointLotEntry;
import com.soohan530.freepoint.point.domain.model.PointOperation;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotEntryRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointLotRepository;
import com.soohan530.freepoint.point.infrastructure.repository.PointOperationRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;

@Service
public class ExpirationService {

	private final PointLotRepository pointLotRepository;
	private final PointOperationRepository pointOperationRepository;
	private final PointLotEntryRepository pointLotEntryRepository;

	public ExpirationService(
		PointLotRepository pointLotRepository,
		PointOperationRepository pointOperationRepository,
		PointLotEntryRepository pointLotEntryRepository
	) {
		this.pointLotRepository = pointLotRepository;
		this.pointOperationRepository = pointOperationRepository;
		this.pointLotEntryRepository = pointLotEntryRepository;
	}

	public ExpirationResult expireWalletIfDue(PointWallet wallet, LocalDate currentDate, LocalDateTime transactionAt) {
		if (wallet.getNextExpireDate() == null || wallet.getNextExpireDate().isAfter(currentDate)) {
			return new ExpirationResult(0, 0, wallet.getAvailableBalance());
		}

		var dueLots = pointLotRepository.findDueLotsForUpdate(wallet.getId(), currentDate);
		var expiredLotCount = 0;
		var totalExpiredAmount = 0L;
		for (var lot : dueLots) {
			var expiredAmount = lot.getRemainingAmount();
			if (expiredAmount <= 0) {
				continue;
			}
			var balanceAfter = wallet.getAvailableBalance() - expiredAmount;
			var operation = pointOperationRepository.saveAndFlush(PointOperation.expire(
				wallet.getId(),
				expiredAmount,
				balanceAfter,
				"포인트 만료",
				null,
				null,
				transactionAt
			));
			lot.expireRemaining();
			pointLotEntryRepository.save(PointLotEntry.expire(
				lot.getId(),
				operation.getId(),
				expiredAmount,
				lot.getRemainingAmount(),
				transactionAt
			));
			wallet.decrease(expiredAmount);
			expiredLotCount++;
			totalExpiredAmount += expiredAmount;
		}
		wallet.refreshNextExpireDate(
			pointLotRepository.findNextUsableExpireDate(wallet.getId(), currentDate).orElse(null)
		);
		return new ExpirationResult(expiredLotCount, totalExpiredAmount, wallet.getAvailableBalance());
	}

	public record ExpirationResult(long expiredLotCount, long expiredAmount, long availableBalance) {
	}
}
