package com.soohan530.freepoint.point.application.result;

import java.time.LocalDate;

public record BalanceResult(
	long userId,
	long availableBalance,
	LocalDate nextExpireDate,
	long expiringAmountIn30Days
) {
}
