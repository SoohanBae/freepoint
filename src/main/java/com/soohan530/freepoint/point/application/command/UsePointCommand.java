package com.soohan530.freepoint.point.application.command;

public record UsePointCommand(
	String requestId,
	long userId,
	String orderId,
	long amount,
	String internalMemo
) {
}
