package com.soohan530.freepoint.point.application.command;

import java.time.LocalDate;

public record ManualEarnCommand(
	String requestId,
	long userId,
	long amount,
	LocalDate expireDate,
	String internalMemo
) {
}
