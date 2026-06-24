package com.soohan530.freepoint.point.application.result;

import java.time.LocalDateTime;

public record CancelEarnResult(
	Long cancelOperationId,
	Long originalEarnOperationId,
	long cancelAmount,
	long cumulativeCancelledAmount,
	long remainingCancelableAmount,
	long availableBalance,
	LocalDateTime transactionAt
) {
}
