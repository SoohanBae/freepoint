package com.soohan530.freepoint.point.application.command;

import com.soohan530.freepoint.point.domain.type.EarnType;
import java.time.LocalDate;

public record EarnPointCommand(
	String requestId,
	long userId,
	long amount,
	LocalDate expireDate,
	EarnType earnType,
	String internalMemo
) {
}
