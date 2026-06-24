package com.soohan530.freepoint.point.application.result;

import com.soohan530.freepoint.point.domain.type.EarnType;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record EarnPointResult(
	Long id,
	Long lotId,
	long userId,
	long amount,
	EarnType earnType,
	long availableBalance,
	LocalDate expireDate,
	LocalDateTime transactionAt
) {
}
