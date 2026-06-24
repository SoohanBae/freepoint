package com.soohan530.freepoint.point.application.result;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record CancelUseResult(
	Long cancelOperationId,
	Long originalUseOperationId,
	long cancelAmount,
	long restoredAmount,
	long cumulativeCancelledAmount,
	long remainingCancelableAmount,
	long availableBalance,
	LocalDateTime transactionAt,
	List<RestorationResult> restorations
) {

	public record RestorationResult(
		Long originalEarnOperationId,
		String restoreType,
		long restoredAmount,
		Long expireOperationId,
		Long newEarnOperationId,
		LocalDate newExpireDate
	) {
	}
}
