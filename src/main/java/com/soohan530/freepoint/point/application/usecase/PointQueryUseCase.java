package com.soohan530.freepoint.point.application.usecase;

import com.soohan530.freepoint.point.application.result.BalanceResult;
import com.soohan530.freepoint.point.application.service.ExpirationService;
import com.soohan530.freepoint.point.application.service.PointQueryService;
import com.soohan530.freepoint.point.application.service.PointWalletTransaction;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;

@Service
public class PointQueryUseCase {

	private final PointQueryService pointQueryService;
	private final PointWalletTransaction pointWalletTransaction;
	private final ExpirationService expirationService;
	private final Clock clock;

	public PointQueryUseCase(
		PointQueryService pointQueryService,
		PointWalletTransaction pointWalletTransaction,
		ExpirationService expirationService,
		Clock clock
	) {
		this.pointQueryService = pointQueryService;
		this.pointWalletTransaction = pointWalletTransaction;
		this.expirationService = expirationService;
		this.clock = clock;
	}

	public BalanceResult getBalance(long userId) {
		var transactionAt = LocalDateTime.now(clock);
		var currentDate = transactionAt.toLocalDate();
		settleDueExpirationIfNeeded(userId, currentDate, transactionAt);
		return pointQueryService.getBalance(userId, currentDate);
	}

	private void settleDueExpirationIfNeeded(long userId, LocalDate currentDate, LocalDateTime transactionAt) {
		if (!pointQueryService.isExpirationSettlementNeeded(userId, currentDate)) {
			return;
		}
		pointWalletTransaction.executeByUserId(userId, wallet -> {
			expirationService.expireWalletIfDue(wallet, currentDate, transactionAt);
			return null;
		});
	}
}
