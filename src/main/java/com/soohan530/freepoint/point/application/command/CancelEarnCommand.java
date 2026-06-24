package com.soohan530.freepoint.point.application.command;

public record CancelEarnCommand(
	String requestId,
	long userId,
	long earnOperationId,
	long amount,
	String internalMemo
) {
}
