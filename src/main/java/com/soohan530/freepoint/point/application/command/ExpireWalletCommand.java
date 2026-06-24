package com.soohan530.freepoint.point.application.command;

import java.time.LocalDate;

public record ExpireWalletCommand(
	Long walletId,
	LocalDate currentDate
) {
}
