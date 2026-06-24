package com.soohan530.freepoint.point.application.result;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record ExpireWalletResult(
	Long walletId,
	long userId,
	long expiredLotCount,
	long expiredAmount,
	long availableBalance,
	LocalDate nextExpireDate,
	LocalDateTime transactionAt
) {
}
