package com.soohan530.freepoint.point.application.result;

import java.time.LocalDate;

public record CreateWalletResult(
	Long walletId,
	long userId,
	long availableBalance,
	LocalDate nextExpireDate,
	boolean created
) {
}
