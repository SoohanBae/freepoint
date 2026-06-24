package com.soohan530.freepoint.point.application.result;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record UsePointResult(
	Long id,
	String orderId,
	long usedAmount,
	long cancelableAmount,
	List<AllocationResult> allocations,
	long availableBalance,
	LocalDateTime transactionAt
) {

	public record AllocationResult(
		Long lotEntryId,
		Long operationId,
		Long earnOperationId,
		long usedAmount,
		LocalDate expireDate,
		boolean manual
	) {
	}
}
